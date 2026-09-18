import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class ListTool implements Tool {

    private final FileAccess access;

    public ListTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.list"; }
    public String description() { return "List files in an allowed folder. Use . for the default folder."; }
    public List<String> argNames() { return List.of("path"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object path = args.get("path");
        if (path == null) return ToolResult.fail("missing arg: path");

        Path target = access.resolve(path.toString());
        if (target == null) return ToolResult.fail("path not in an allowed folder: " + path);
        if (!Files.isDirectory(target)) return ToolResult.fail("not a folder: " + path);

        try (Stream<Path> entries = Files.list(target)) {
            String names = entries
                    .map(p -> p.getFileName() + (Files.isDirectory(p) ? "/" : ""))
                    .sorted()
                    .collect(Collectors.joining(", "));
            return ToolResult.ok(names.isEmpty() ? "(empty)" : names);
        } catch (Exception e) {
            return ToolResult.fail("io error: " + e.getMessage());
        }
    }
}
