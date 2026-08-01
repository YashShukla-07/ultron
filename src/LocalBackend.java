import java.io.File;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;

public class LocalBackend implements Backend {

    private final File workdir =
            Paths.get(System.getProperty("user.home"), "vyom-workspace").toFile();

    public String name() { return "local"; }

    public ToolResult run(String command) {
        try {
            workdir.mkdirs();
            Process p = new ProcessBuilder("sh", "-c", command)
                    .directory(workdir)
                    .redirectErrorStream(true)
                    .start();
            String out = new String(p.getInputStream().readAllBytes()).strip();
            if (!p.waitFor(30, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return ToolResult.fail("timed out after 30s");
            }
            int code = p.exitValue();
            return code == 0 ? ToolResult.ok(out) : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("error: " + e.getMessage());
        }
    }
}