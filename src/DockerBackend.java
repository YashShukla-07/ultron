public class DockerBackend implements Backend {

    private final String container;

    public DockerBackend(String container) { this.container = container; }

    public String name() { return "docker:" + container; }

    public ToolResult run(String command) {
        if (Abort.stopped()) return Abort.stoppedResult();
        try {
            Process p = new ProcessBuilder("docker", "exec", container, "sh", "-c", command)
                    .redirectErrorStream(true)
                    .start();
            String out = Abort.drain(p, 60);
            if (Abort.stopped()) return Abort.stoppedResult();
            if (p.isAlive()) { p.destroyForcibly(); return ToolResult.fail("timed out after 60s"); }
            int code = p.exitValue();
            out = out == null ? "" : out.strip();
            return code == 0 ? ToolResult.ok(out) : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("docker error (is the container running?): " + e.getMessage());
        }
    }
}
