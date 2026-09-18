import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** Create a directory inside Vyom's existing file-access boundary. */
public class MkdirTool implements Tool {

    private final FileAccess access;

    public MkdirTool(FileAccess access) { this.access = access; }

    public String name() { return "fs.mkdir"; }
    public String description() { return "Create a folder, including any missing parent folders, inside an allowed location."; }
    public List<String> argNames() { return List.of("path"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() { return "create a directory/folder (including parents); use fs.write to create a file"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String raw = Proc.str(args, "path");
        if (raw == null) return ToolResult.fail("missing arg: path");
        try {
            Path target = access.resolve(raw);
            if (target == null) return ToolResult.fail("path not in an allowed folder: " + raw);
            if (Files.exists(target) && !Files.isDirectory(target))
                return ToolResult.fail("a file already exists at: " + target);
            boolean existed = Files.isDirectory(target);
            Files.createDirectories(target);
            return ToolResult.ok((existed ? "folder already exists: " : "created folder: ") + target);
        } catch (Exception e) {
            return ToolResult.fail("could not create folder: " + e.getMessage());
        }
    }
}
