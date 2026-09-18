import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

public class FindTool implements Tool {

    private final FileAccess access;
    public FindTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.find"; }
    public String description() { return "Find files by name (typo-tolerant) inside allowed folders."; }
    public List<String> argNames() { return List.of("name"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object nameObj = args.get("name");
        if (nameObj == null) return ToolResult.fail("missing arg: name");
        String needle = nameObj.toString().toLowerCase().replace("*", "").replace("?", "").strip();
        if (needle.isEmpty()) return ToolResult.fail("empty search name");

        List<Path> allFiles = new ArrayList<>();
        for (Path root : access.roots()) {
            if (Abort.stopped()) return Abort.stoppedResult();
            if (!Files.isDirectory(root)) continue;
            try (Stream<Path> walk = Files.walk(root, 6)) {
                walk.filter(Files::isRegularFile).forEach(allFiles::add);
            } catch (Exception ignored) {}
        }

        List<String> exact = new ArrayList<>();
        for (Path p : allFiles) {
            if (Abort.stopped()) return Abort.stoppedResult();
            if (p.getFileName().toString().toLowerCase().contains(needle)) {
                exact.add(p.toString());
                if (exact.size() >= 50) break;
            }
        }
        if (!exact.isEmpty()) return ToolResult.ok(String.join("\n", exact));

        List<String> fuzzy = new ArrayList<>();
        for (Path p : allFiles) {
            String fname = p.getFileName().toString().toLowerCase();
            String stem = fname.contains(".") ? fname.substring(0, fname.lastIndexOf('.')) : fname;
            int allow = Math.max(2, needle.length() / 3);
            if (close(needle, stem, allow) || wordClose(needle, fname, allow)) {
                fuzzy.add(p.toString() + "  (close match)");
                if (fuzzy.size() >= 20) break;
            }
        }
        if (!fuzzy.isEmpty()) return ToolResult.ok(String.join("\n", fuzzy));

        return ToolResult.ok("no files matching '" + needle + "'");
    }

    private boolean wordClose(String needle, String fname, int allow) {
        for (String w : fname.split("[^a-z0-9]+"))
            if (!w.isEmpty() && close(needle, w, allow)) return true;
        return false;
    }

    private boolean close(String a, String b, int allow) {
        if (Math.abs(a.length() - b.length()) > allow) return false;
        return editDistance(a, b) <= allow;
    }

    private int editDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev; prev = cur; cur = t;
        }
        return prev[b.length()];
    }
}
