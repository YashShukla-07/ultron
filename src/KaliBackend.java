import java.util.concurrent.TimeUnit;

public class KaliBackend implements Backend {

    private final String host;
    private final String vmx;
    private final String vmrun = "/Applications/VMware Fusion.app/Contents/Library/vmrun";

    public KaliBackend() {
        String h = System.getenv("KALI_HOST");
        this.host = (h == null || h.isBlank()) ? "" : h.strip();
        String v = System.getenv("KALI_VMX");
        this.vmx = (v == null || v.isBlank()) ? "" : v.strip();
    }

    public String name() { return "kali"; }

    public ToolResult run(String command) {
        if (host.isEmpty())
            return ToolResult.fail("KALI_HOST not set in the vyom launcher");

        if (!reachable()) {
            if (vmx.isEmpty())
                return ToolResult.fail("Kali is not running and KALI_VMX not set - start Kali manually, or add KALI_VMX to the launcher");
            System.out.println("  (waking Kali headless, one moment...)");
            try {
                new ProcessBuilder(vmrun, "start", vmx, "nogui")
                        .redirectErrorStream(true).start().waitFor(20, TimeUnit.SECONDS);
            } catch (Exception e) {
                return ToolResult.fail("could not start Kali: " + e.getMessage());
            }
            boolean up = false;
            for (int i = 0; i < 30; i++) {
                if (reachable()) { up = true; break; }
                try { Thread.sleep(2000); } catch (InterruptedException ignored) {}
            }
            if (!up) return ToolResult.fail("Kali started but didn't become reachable in time - try again in a moment");
        }

        try {
            Process p = new ProcessBuilder(
                    "ssh", "-o", "StrictHostKeyChecking=no", "-o", "ConnectTimeout=10",
                    host, command)
                    .redirectErrorStream(true).start();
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

    private boolean reachable() {
        String h = host.contains("@") ? host.substring(host.indexOf('@') + 1) : host;
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress(h, 22), 2000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
