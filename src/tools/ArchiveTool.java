import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * archive - general zip / unzip. backup already snapshots the workspace as a .tar.gz, but there was no way
 * to zip an arbitrary file or folder the user points at, or to unpack a .zip they downloaded.
 *   op=zip    input=<file or dir> [output=<name>.zip]   -> compress (default: input + ".zip")
 *   op=unzip  input=<archive>.zip [output=<dir>]        -> extract (default: a sibling folder)
 *   op=list   input=<archive>.zip                       -> list an archive's contents without extracting
 * WRITE: creates files (gated). Both paths are FileAccess-resolved so it stays inside allowed folders.
 */
public class ArchiveTool implements Tool {

    private final FileAccess access;
    public ArchiveTool(FileAccess access) { this.access = access; }

    public String name() { return "archive"; }
    public String description() {
        return "Zip or unzip files. Args: op (zip|unzip|list), input (a file/folder to zip, or a .zip to "
             + "unzip/list), optional output (the .zip name for zip, or the target folder for unzip). "
             + "Defaults: zip -> input+'.zip'; unzip -> a sibling folder.";
    }
    public List<String> argNames() { return List.of("op", "input", "output"); }
    public List<String> requiredArgs() { return List.of("op", "input"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        String input = Proc.str(args, "input");
        if (op == null) return ToolResult.fail("need 'op' (zip|unzip|list)");
        if (input == null) return ToolResult.fail("need 'input'");

        java.nio.file.Path inP = access.resolve(input);
        if (inP == null) return ToolResult.fail("input path isn't inside an allowed folder");
        File in = inP.toFile();
        if (!in.exists()) return ToolResult.fail("no such path: " + in);
        String output = Proc.str(args, "output");

        switch (op.toLowerCase()) {
            case "zip" -> {
                if (!Proc.has("zip")) return ToolResult.fail("zip not available");
                String outName = output != null ? output : in.getAbsolutePath() + ".zip";
                java.nio.file.Path outP = access.resolve(outName);
                if (outP == null) return ToolResult.fail("output path isn't inside an allowed folder");
                // zip -r <out> <name>, run from the input's parent so the archive holds relative paths.
                List<String> argv = new ArrayList<>(List.of("zip", "-r", "-q", outP.toString(), in.getName()));
                ToolResult r = Proc.run(argv, in.getParentFile(), 300);
                return r.ok() ? ToolResult.ok("zipped -> " + outP) : r;
            }
            case "unzip" -> {
                if (!Proc.has("unzip")) return ToolResult.fail("unzip not available");
                String dest = output != null ? output
                        : in.getAbsolutePath().replaceFirst("(?i)\\.zip$", "") + "-unzipped";
                java.nio.file.Path destP = access.resolve(dest);
                if (destP == null) return ToolResult.fail("output folder isn't inside an allowed folder");
                ToolResult r = Proc.run(List.of("unzip", "-o", "-q", in.getAbsolutePath(), "-d", destP.toString()), 300);
                return r.ok() ? ToolResult.ok("extracted -> " + destP) : r;
            }
            case "list" -> {
                if (!Proc.has("unzip")) return ToolResult.fail("unzip not available");
                return Proc.run(List.of("unzip", "-l", in.getAbsolutePath()), 60);
            }
            default -> { return ToolResult.fail("unknown op: " + op + " (use zip|unzip|list)"); }
        }
    }
}
