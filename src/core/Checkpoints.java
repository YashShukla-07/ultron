import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Checkpoints - an automatic, per-action safety net for file mutations (docs/JARVIS-ROADMAP.md,
 * "Frontier gaps closed" - checkpoint / rewind). Just before a WRITE step overwrites, edits, deletes, or moves a file, the
 * WorkflowEngine asks this to snapshot the target's CURRENT bytes; the `checkpoint` tool then lists
 * those snapshots and restores any one of them. This is the agent-level equivalent of an undo stack:
 * BackupTool is a manual whole-directory archive a user asks for; this fires on its own around every
 * risky file step, so a wrong edit is one `checkpoint restore <id>` away from being undone.
 *
 * Design notes that keep it safe and cheap:
 *  - best-effort and never throws on the hot path (a snapshot failure must never fail the real step);
 *  - a file that does not exist yet (a fresh fs.write) is recorded as a `create`, so restoring it just
 *    deletes the file Vyom made - a true undo of "you created this";
 *  - very large files are recorded as `skip-large` (no copy) so the store can't balloon;
 *  - the index is bounded (KEEP most-recent entries); older entries and their .bak blobs are pruned;
 *  - restore resolves the original path through {@link FileAccess}, so it can only ever write back
 *    inside an allowed root - a checkpoint can't be used to escape the sandbox.
 */
public final class Checkpoints {

    /** the file-mutating tools we snapshot before. Read-only tools never touch this path. */
    static final java.util.Set<String> MUTATORS = java.util.Set.of("fs.write", "fs.edit", "fs.delete", "fs.move");

    private static final long MAX_SNAP_BYTES = 50L * 1024 * 1024;   // don't copy blobs bigger than this
    private static final int  KEEP = 300;                            // bound the store
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final AtomicInteger SEQ = new AtomicInteger();

    private final FileAccess access;
    private final Path dir;
    private final Object lock = new Object();

    public Checkpoints(FileAccess access) { this(access, Path.of(AppDirs.workspace(), "checkpoints")); }

    /** test seam: point the snapshot store at an explicit directory (mirrors Smriti/Knowledge/Atma). */
    Checkpoints(FileAccess access, Path dir) { this.access = access; this.dir = dir; }

    private Path dir() { return dir; }
    private Path index() { return dir().resolve("index.log"); }

    /** which file path(s) a mutating step is about to touch (its CURRENT content is what we save). */
    private static List<String> targets(String tool, Map<String, Object> args) {
        List<String> out = new ArrayList<>();
        switch (tool) {
            case "fs.write", "fs.edit", "fs.delete" -> { String p = Proc.str(args, "path"); if (p != null) out.add(p); }
            case "fs.move" -> { String f = Proc.str(args, "from"); if (f != null) out.add(f); }
            default -> {}
        }
        return out;
    }

    /**
     * Snapshot the current state of whatever {@code tool} is about to change. Called by the engine AFTER the
     * Gate approves and BEFORE the tool runs. Best-effort: any failure is swallowed so the real step proceeds.
     */
    public void snapshotBefore(String tool, Map<String, Object> args) {
        if (!MUTATORS.contains(tool) || args == null) return;
        try {
            synchronized (lock) {
                Files.createDirectories(dir());
                for (String raw : targets(tool, args)) {
                    Path p = access.resolve(raw);
                    if (p == null) continue;
                    if (Files.isRegularFile(p)) {
                        if (Files.size(p) > MAX_SNAP_BYTES) { append(entry(tool, "skip-large", p.toString(), "-")); continue; }
                        String id = newId();
                        Path snap = dir().resolve("snap-" + id + ".bak");
                        Files.copy(p, snap, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        append(id + "|" + System.currentTimeMillis() + "|" + tool + "|modify|"
                                + enc(p.toString()) + "|" + snap.getFileName());
                    } else if (tool.equals("fs.write") && !Files.exists(p)) {
                        // a brand-new file: undo = delete what Vyom is about to create.
                        append(entry(tool, "create", p.toString(), "-"));
                    }
                }
                prune();
            }
        } catch (Exception ignored) { /* a snapshot is a courtesy, never a blocker */ }
    }

    private String entry(String tool, String kind, String path, String snap) {
        return newId() + "|" + System.currentTimeMillis() + "|" + tool + "|" + kind + "|" + enc(path) + "|" + snap;
    }

    private static String newId() {
        return System.currentTimeMillis() + "-" + SEQ.incrementAndGet();
    }

    private void append(String line) throws IOException {
        Files.writeString(index(), line + "\n",
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    }

    private List<String[]> read() {
        List<String[]> rows = new ArrayList<>();
        try {
            if (!Files.exists(index())) return rows;
            for (String line : Files.readAllLines(index())) {
                if (line.isBlank()) continue;
                String[] f = line.split("\\|", 6);
                if (f.length == 6) rows.add(f);
            }
        } catch (Exception ignored) {}
        return rows;
    }

    /** keep only the KEEP most-recent entries; delete .bak blobs no live entry references. */
    private void prune() {
        try {
            List<String[]> rows = read();
            if (rows.size() <= KEEP) return;
            List<String[]> keep = rows.subList(rows.size() - KEEP, rows.size());
            java.util.Set<String> live = new java.util.HashSet<>();
            StringBuilder sb = new StringBuilder();
            for (String[] r : keep) { sb.append(String.join("|", r)).append("\n"); live.add(r[5]); }
            AppDirs.writeAtomic(index(), sb.toString());
            java.io.File[] baks = dir().toFile().listFiles((d, n) -> n.startsWith("snap-") && n.endsWith(".bak"));
            if (baks != null) for (java.io.File b : baks) if (!live.contains(b.getName())) b.delete();
        } catch (Exception ignored) {}
    }

    /** Human list of the most recent snapshots, newest first. */
    public String list(int n) {
        List<String[]> rows = read();
        if (rows.isEmpty()) return "no checkpoints yet";
        StringBuilder sb = new StringBuilder();
        for (int i = rows.size() - 1, shown = 0; i >= 0 && shown < n; i--, shown++) {
            String[] r = rows.get(i);
            sb.append(r[0]).append("  ").append(WHEN.format(Instant.ofEpochMilli(Long.parseLong(r[1]))))
              .append("  ").append(r[2]).append("  ").append(r[3]).append("  ").append(dec(r[4])).append("\n");
        }
        return sb.toString().strip();
    }

    private String[] find(String id) {
        for (String[] r : read()) if (r[0].equals(id)) return r;
        return null;
    }

    /** Roll one snapshot back: restore prior bytes (modify), or delete the file Vyom created (create). */
    public ToolResult restore(String id) {
        String[] r = find(id);
        if (r == null) return ToolResult.fail("no checkpoint with id " + id + " (use op=list)");
        String kind = r[3];
        Path orig = access.resolve(dec(r[4]));
        if (orig == null) return ToolResult.fail("that checkpoint's file is outside the allowed folders");
        try {
            switch (kind) {
                case "modify" -> {
                    Path snap = dir().resolve(r[5]);
                    if (!Files.isRegularFile(snap)) return ToolResult.fail("snapshot blob is gone (it may have been pruned)");
                    Files.createDirectories(orig.getParent());
                    Files.copy(snap, orig, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    return ToolResult.ok("restored " + orig + " to its state before " + r[2]);
                }
                case "create" -> {
                    if (Files.exists(orig)) { Files.delete(orig); return ToolResult.ok("undid the creation of " + orig + " (deleted)"); }
                    return ToolResult.ok(orig + " no longer exists - nothing to undo");
                }
                default -> { return ToolResult.fail("this checkpoint has no restorable content (" + kind + ")"); }
            }
        } catch (Exception e) {
            return ToolResult.fail("restore failed: " + e.getMessage());
        }
    }

    /** Show what a snapshot would change back: a unified diff between the current file and the saved copy. */
    public ToolResult diff(String id) {
        String[] r = find(id);
        if (r == null) return ToolResult.fail("no checkpoint with id " + id + " (use op=list)");
        Path orig = access.resolve(dec(r[4]));
        if (r[3].equals("create")) return ToolResult.ok(dec(r[4]) + " was newly created - it had no prior version");
        if (!r[3].equals("modify")) return ToolResult.fail("nothing to diff for this checkpoint (" + r[3] + ")");
        Path snap = dir().resolve(r[5]);
        if (!Files.isRegularFile(snap)) return ToolResult.fail("snapshot blob is gone (it may have been pruned)");
        if (orig == null || !Files.exists(orig)) return ToolResult.ok("the file no longer exists; restore would recreate the saved copy");
        if (!Proc.has("diff")) return ToolResult.fail("diff not available on this system");
        // diff exits 1 when files differ - that's the normal case here, not an error, so read the output either way.
        ToolResult d = Proc.run(List.of("diff", "-u", snap.toString(), orig.toString()), null, 30);
        String out = d.ok() ? "no differences" : (d.error() == null ? "" : d.error());
        return ToolResult.ok(out.isBlank() ? "no differences" : out);
    }

    // origPath is the only free-form field; URL-encode it so a '|' or newline in a path can't corrupt the row.
    private static String enc(String s) { return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8); }
    private static String dec(String s) { return java.net.URLDecoder.decode(s, java.nio.charset.StandardCharsets.UTF_8); }
}
