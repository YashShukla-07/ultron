import java.util.concurrent.TimeUnit;

public class PhoneBackend implements Backend {

    private final String host;   // e.g. u0_a142@100.91.134.127
    private final String port;   // Termux SSH port, default 8022

    public PhoneBackend() {
        String h = System.getenv("PHONE_HOST");
        this.host = (h == null || h.isBlank()) ? "" : h.strip();
        String p = System.getenv("PHONE_PORT");
        this.port = (p == null || p.isBlank()) ? "8022" : p.strip();
    }

    public String name() { return "phone"; }

    public ToolResult run(String command) {
        if (host.isEmpty())
            return ToolResult.fail("PHONE_HOST not set in the vyom launcher");

        if (!reachable())
            return ToolResult.fail("phone not reachable - make sure Termux is open, sshd is running (type 'sshd'), and Tailscale is on");

        try {
            Process p = new ProcessBuilder(
                    "ssh", "-p", port,
                    "-o", "StrictHostKeyChecking=no",
                    "-o", "ConnectTimeout=10",
                    host, command)
                    .redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes()).strip();
            if (!p.waitFor(120, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return ToolResult.fail("phone command timed out after 120s");
            }
            int code = p.exitValue();
            return code == 0 ? ToolResult.ok(out.isEmpty() ? "(done, no output)" : out)
                             : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("phone ssh error: " + e.getMessage());
        }
    }

    private boolean reachable() {
        String h = host.contains("@") ? host.substring(host.indexOf('@') + 1) : host;
        int pnum;
        try { pnum = Integer.parseInt(port); } catch (Exception e) { pnum = 8022; }
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress(h, pnum), 2000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
