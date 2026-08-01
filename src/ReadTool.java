import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public class ReadTool implements Tool {

    private final FileAccess access;

    public ReadTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.read"; }
    public String description() { return "Read a text file from an allowed folder."; }
    public List<String> argNames() { return List.of("path"); }
    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object path = args.get("path");
        if (path == null) return ToolResult.fail("missing arg: path");

        Path target = access.resolve(path.toString());
        if (target == null) return ToolResult.fail("path not in an allowed folder: " + path);
        if (!Files.exists(target)) return ToolResult.fail("no such file: " + path);

        try {
            return ToolResult.ok(Files.readString(target).strip());
        } catch (Exception e) {
            return ToolResult.fail("io error: " + e.getMessage());
        }
    }
}