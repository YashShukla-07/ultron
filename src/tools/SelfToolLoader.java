import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * SelfToolLoader - persistence for Vyom's self-authored tools ({@link SelfTool}), kept in a DEDICATED file
 * (self_tools.txt), separate from human-authored plugins.txt, so runtime-created capabilities are clearly
 * delineated and auditable. Every line is re-validated through {@link SelfTool#parse} on load, so a tampered
 * or hand-edited file can never introduce a tool that wouldn't pass {@code tool.create}'s safety checks.
 */
public final class SelfToolLoader {

    private SelfToolLoader() {}

    public static Path file() { return Paths.get(AppDirs.workspace(), "self_tools.txt"); }

    /** Load + re-validate every stored self-tool; a line that no longer passes the safety checks is dropped. */
    public static List<SelfTool> load(Backends backends) {
        List<SelfTool> out = new ArrayList<>();
        Path f = file();
        if (!Files.exists(f)) return out;
        try {
            for (String line : Files.readAllLines(f)) {
                if (line.isBlank() || line.strip().startsWith("#")) continue;
                SelfTool t = SelfTool.parse(line, backends);
                if (t != null) out.add(t);
                else System.out.println("  self-tool skipped (failed re-validation): " + line.strip());
            }
        } catch (Exception e) {
            System.out.println("  self-tool load failed: " + e.getMessage());
        }
        return out;
    }

    /** The names currently stored (for collision checks / listing). */
    public static List<String> names() {
        List<String> ns = new ArrayList<>();
        Path f = file();
        if (!Files.exists(f)) return ns;
        try {
            for (String line : Files.readAllLines(f)) {
                String s = line.strip();
                if (s.isEmpty() || s.startsWith("#")) continue;
                int bar = s.indexOf('|');
                ns.add(bar > 0 ? s.substring(0, bar).strip() : s);
            }
        } catch (Exception ignored) {}
        return ns;
    }

    /** Append a validated self-tool line atomically. */
    public static void append(SelfTool t) throws java.io.IOException {
        Path f = file();
        StringBuilder sb = new StringBuilder();
        if (Files.exists(f)) sb.append(Files.readString(f));
        if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
        sb.append(t.toLine()).append('\n');
        AppDirs.writeAtomic(f, sb.toString());
    }

    /** Remove a self-tool line by name atomically. Returns true if a line was removed. */
    public static boolean remove(String name) throws java.io.IOException {
        Path f = file();
        if (!Files.exists(f)) return false;
        List<String> kept = new ArrayList<>();
        boolean removed = false;
        for (String line : Files.readAllLines(f)) {
            String s = line.strip();
            int bar = s.indexOf('|');
            String n = bar > 0 ? s.substring(0, bar).strip() : s;
            if (n.equals(name)) { removed = true; continue; }
            kept.add(line);
        }
        if (removed) AppDirs.writeAtomic(f, String.join("\n", kept) + (kept.isEmpty() ? "" : "\n"));
        return removed;
    }
}
