import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;

/**
 * py.run - a real Python code interpreter. Vyom could shell out to python3 by hand, but had no first-class
 * "compute this / parse this data / do the maths" sandbox - the capability every frontier agent leans on for
 * data work. This writes the code to a temp .py under the workspace and runs it with the system python3,
 * capturing stdout+stderr.
 *   code=<python source>   (required)
 *   stdin=<text>           (optional - fed to the script's standard input)
 *   timeout=<seconds>      (optional, default 30, max 120)
 * DANGEROUS: it executes arbitrary code (same class as shell.run/console.run), so every use is gated. The
 * temp file is created inside the workspace via FileAccess and removed afterwards.
 */
public class PyRunTool implements Tool {

    public String name() { return "py.run"; }
    public String description() {
        return "Run Python 3 code and return its output (a code interpreter for maths, data parsing, quick "
             + "scripts). Args: code (the Python source, required), optional stdin (text fed to the script), "
             + "optional timeout seconds (default 30). Uses the system python3.";
    }
    public List<String> argNames() { return List.of("code", "stdin", "timeout"); }
    public List<String> requiredArgs() { return List.of("code"); }
    public Risk risk() { return Risk.DANGEROUS; }
    public String planHint() {
        return "choose me to COMPUTE or transform data (arithmetic, CSV/JSON parsing, a quick algorithm) — not shell.run and not a web search";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object codeV = args.get("code");
        if (codeV == null || String.valueOf(codeV).isBlank())
            return ToolResult.fail("py.run needs 'code' (the Python source to run)");
        String code = String.valueOf(codeV);
        if (!Proc.has("python3")) return ToolResult.fail("python3 not found on this machine");

        int timeout = 30;
        String t = Proc.str(args, "timeout");
        if (t != null) try { timeout = Math.max(1, Math.min(120, Integer.parseInt(t.strip()))); }
                        catch (NumberFormatException ignore) {}

        File script;
        try {
            // Keep the temp file inside the sandbox so it lands under an allowed folder, like the other file tools.
            File dir = new File(AppDirs.workspace());
            dir.mkdirs();
            script = File.createTempFile("vyom-py-", ".py", dir);
            Files.write(script.toPath(), code.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return ToolResult.fail("couldn't stage the Python script: " + e.getMessage());
        }

        try {
            String stdin = Proc.str(args, "stdin");
            List<String> argv = List.of("python3", script.getAbsolutePath());
            ToolResult r = (stdin == null) ? Proc.run(argv, timeout) : Proc.runWithInput(argv, stdin, timeout);
            String out = r.output() == null ? "" : r.output().strip();
            if (r.ok()) return ToolResult.ok(out.isEmpty() ? "(ran; no output)" : out);
            // Proc.run reports non-zero exit as a failure with the combined output in error - pass it through.
            return r;
        } finally {
            try { script.delete(); } catch (Exception ignore) {}
        }
    }
}
