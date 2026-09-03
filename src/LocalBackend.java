import java.io.File;
import java.nio.file.Paths;

public class LocalBackend implements Backend {

    private final File workdir =
            Paths.get(System.getProperty("user.home"), "vyom-workspace").toFile();

    public String name() { return "local"; }

    public ToolResult run(String command) {
        if (Abort.stopped()) return Abort.stoppedResult();
        try {
            workdir.mkdirs();
            Process p = new ProcessBuilder("sh", "-c", command)
                    .directory(workdir)
                    .redirectErrorStream(true)
                    .start();
            String out = Abort.drain(p, 30);
            if (Abort.stopped()) return Abort.stoppedResult();
            if (p.isAlive()) { p.destroyForcibly(); return ToolResult.fail("timed out after 30s"); }
            int code = p.exitValue();
            out = out == null ? "" : out.strip();
            return code == 0 ? ToolResult.ok(out) : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("error: " + e.getMessage());
        }
    }
}