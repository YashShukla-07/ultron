import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;

public class MoveTool implements Tool {

    private final FileAccess access;
    public MoveTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.move"; }
    public String description() { return "Move or rename a file. Both paths must be in allowed folders."; }
    public List<String> argNames() { return List.of("from", "to"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object from = args.get("from"), to = args.get("to");
        if (from == null) return ToolResult.fail("missing arg: from");
        if (to == null) return ToolResult.fail("missing arg: to");

        Path src = access.resolve(from.toString());
        Path dst = access.resolve(to.toString());
        if (src == null) return ToolResult.fail("source not in an allowed folder: " + from);
        if (dst == null) return ToolResult.fail("destination not in an allowed folder: " + to);
        if (!Files.exists(src)) return ToolResult.fail("no such file: " + from);

        try {
            Files.createDirectories(dst.getParent());
            Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
            return ToolResult.ok("moved " + src + " -> " + dst);
        } catch (Exception e) {
            return ToolResult.fail("move failed: " + e.getMessage());
        }
    }
}
