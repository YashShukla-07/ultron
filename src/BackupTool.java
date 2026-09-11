import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * backup - snapshot and restore a directory as a timestamped .tar.gz, closing the "no backup/restore
 * mechanism" gap. By default it protects Vyom's own workspace (memory, lessons, habits, schedule), but
 * any accessible directory can be snapshotted. Snapshots live under <workspace>/backups. WRITE:
 * 'restore' extracts over existing files and 'create' writes an archive, so it is gated.
 */
public class BackupTool implements Tool {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final FileAccess access;
    public BackupTool(FileAccess access) { this.access = access; }

    public String name() { return "backup"; }

    public String description() {
        return "Snapshot or restore a directory as a .tar.gz. Args: op = "
             + "create (optional source dir, default the Vyom workspace) -> writes a timestamped archive; "
             + "list -> show existing snapshots; "
             + "restore (file = an archive from list, optional target dir to extract into, default its source). "
             + "Snapshots are stored under <workspace>/backups.";
    }

    public List<String> argNames() { return List.of("op", "source", "file", "target"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }

    private Path backupDir() { return Path.of(AppDirs.workspace(), "backups"); }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        if (!Proc.has("tar")) return ToolResult.fail("tar not available");
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (create|list|restore)");

        try { Files.createDirectories(backupDir()); } catch (Exception ignored) {}

        switch (op.toLowerCase()) {
            case "create" -> {
                String src = Proc.str(args, "source");
                Path source = src != null ? access.resolve(src) : Path.of(AppDirs.workspace());
                if (source == null || !Files.isDirectory(source)) return ToolResult.fail("source not a directory");
                String label = source.getFileName() == null ? "root" : source.getFileName().toString();
                Path archive = backupDir().resolve(label + "-" + STAMP.format(LocalDateTime.now()) + ".tar.gz");
                // -C parent, archive the single child dir so restore recreates it cleanly
                Path parent = source.getParent() == null ? source : source.getParent();
                ToolResult r = Proc.run(List.of("tar", "-czf", archive.toString(),
                        "-C", parent.toString(), source.getFileName().toString()), null, 300);
                return r.ok() ? ToolResult.ok("backup -> " + archive) : r;
            }
            case "list" -> {
                File[] files = backupDir().toFile().listFiles((d, n) -> n.endsWith(".tar.gz"));
                if (files == null || files.length == 0) return ToolResult.ok("no backups yet");
                java.util.Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
                StringBuilder sb = new StringBuilder();
                for (File f : files)
                    sb.append(f.getName()).append("  ").append(f.length() / 1024).append(" KiB\n");
                return ToolResult.ok(sb.toString().strip());
            }
            case "restore" -> {
                String file = Proc.str(args, "file");
                if (file == null) return ToolResult.fail("restore needs 'file' (from list)");
                Path archive = file.contains("/") ? Path.of(file) : backupDir().resolve(file);
                if (!Files.isRegularFile(archive)) return ToolResult.fail("archive not found: " + file);
                String target = Proc.str(args, "target");
                Path into = target != null ? access.resolve(target) : Path.of(AppDirs.workspace()).getParent();
                if (into == null) return ToolResult.fail("cannot resolve target");
                try { Files.createDirectories(into); } catch (Exception ignored) {}
                ToolResult r = Proc.run(List.of("tar", "-xzf", archive.toString(), "-C", into.toString()), null, 300);
                return r.ok() ? ToolResult.ok("restored " + archive.getFileName() + " -> " + into) : r;
            }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
    }
}
