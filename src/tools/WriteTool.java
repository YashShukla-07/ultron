import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

public class WriteTool implements Tool {

    private final FileAccess access;

    public WriteTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.write"; }
    public String description() { return "Write text to a file in an allowed folder."; }
    public List<String> argNames() { return List.of("path", "content"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        Object path = args.get("path");
        Object content = args.get("content");
        if (path == null) return ToolResult.fail("missing arg: path");
        if (content == null) return ToolResult.fail("missing arg: content");
        if (Abort.stopped()) return Abort.stoppedResult();

        Path target = access.resolve(path.toString());
        if (target == null) return ToolResult.fail("path not in an allowed folder: " + path);

        try {
            Files.createDirectories(target.getParent());
            Files.writeString(target, content.toString());
            return ToolResult.ok("wrote " + target);
        } catch (IOException e) {
            return ToolResult.fail("io error: " + e.getMessage());
        }
    }
}
