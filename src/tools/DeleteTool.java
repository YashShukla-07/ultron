import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public class DeleteTool implements Tool {

    private final FileAccess access;
    public DeleteTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.delete"; }
    public String description() { return "Delete a file in an allowed folder."; }
    public List<String> argNames() { return List.of("path"); }
    public Risk risk() { return Risk.DANGEROUS; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object path = args.get("path");
        if (path == null) return ToolResult.fail("missing arg: path");

        Path target = access.resolve(path.toString());
        if (target == null) return ToolResult.fail("path not in an allowed folder: " + path);
        if (!Files.exists(target)) return ToolResult.fail("no such file: " + path);
        if (Files.isDirectory(target)) return ToolResult.fail("refusing to delete a folder: " + path);

        try {
            Files.delete(target);
            return ToolResult.ok("deleted " + target);
        } catch (Exception e) {
            return ToolResult.fail("delete failed: " + e.getMessage());
        }
    }
}
