import java.io.File;
import java.nio.file.Paths;

public class LocalBackend implements Backend {

    private final File workdir =
            Paths.get(AppDirs.workspace()).toFile();

    public String name() { return "local"; }

    public ToolResult run(String command) {
        if (Abort.stopped()) return Abort.stoppedResult();
        try {
            workdir.mkdirs();
            Process p = new ProcessBuilder("sh", "-c", command)
                    .directory(workdir)
                    .redirectErrorStream(true)
                    .start();
            int timeout = 30;
            try { if (Env.get("VYOM_PROC_TIMEOUT") != null) timeout = Integer.parseInt(Env.get("VYOM_PROC_TIMEOUT")); } catch (Exception ignored) {}
            String out = Abort.drain(p, timeout);
            if (Abort.stopped()) return Abort.stoppedResult();
            if (p.isAlive()) { p.destroyForcibly(); return ToolResult.fail("timed out after " + timeout + "s"); }
            int code = p.exitValue();
            out = out == null ? "" : out.strip();
            return code == 0 ? ToolResult.ok(out) : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("error: " + e.getMessage());
        }
    }
}
