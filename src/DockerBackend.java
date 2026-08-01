import java.util.concurrent.TimeUnit;

public class DockerBackend implements Backend {

    private final String container;

    public DockerBackend(String container) { this.container = container; }

    public String name() { return "docker:" + container; }

    public ToolResult run(String command) {
        try {
            Process p = new ProcessBuilder("docker", "exec", container, "sh", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            String out = new String(p.getInputStream().readAllBytes()).strip();
            if (!p.waitFor(60, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return ToolResult.fail("timed out after 60s");
            }
            int code = p.exitValue();
            return code == 0 ? ToolResult.ok(out) : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("docker error (is the container running?): " + e.getMessage());
        }
    }
}
