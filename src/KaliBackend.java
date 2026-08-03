import java.util.concurrent.TimeUnit;

public class KaliBackend implements Backend {

    private final String host;

    public KaliBackend() {
        String h = System.getenv("KALI_HOST");
        this.host = (h == null || h.isBlank()) ? "" : h.strip();
    }

    public String name() { return "kali"; }

    public ToolResult run(String command) {
        if (host.isEmpty())
            return ToolResult.fail("KALI_HOST not set - add it to the vyom launcher (e.g. export KALI_HOST=\"yash@192.168.195.131\")");
        try {
            Process p = new ProcessBuilder(
                    "ssh",
                    "-o", "StrictHostKeyChecking=no",
                    "-o", "ConnectTimeout=10",
                    host,
                    command)
                    .redirectErrorStream(true)
                    .start();
            String out = new String(p.getInputStream().readAllBytes()).strip();
            if (!p.waitFor(120, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return ToolResult.fail("kali command timed out after 120s");
            }
            int code = p.exitValue();
            return code == 0 ? ToolResult.ok(out.isEmpty() ? "(done, no output)" : out)
                             : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("kali ssh error: " + e.getMessage());
        }
    }
}
