import java.util.concurrent.TimeUnit;

public class KaliBackend implements Backend {

    private final String host;
    private final String vmx;
    private final String vmrun = Env.get("VMWARE_VMRUN_PATH") != null ? Env.get("VMWARE_VMRUN_PATH") : "/Applications/VMware Fusion.app/Contents/Library/vmrun";
    /** user@ip after DHCP; may differ from KALI_HOST if the guest got a new address. */
    private volatile String liveTarget;

    public KaliBackend() {
        String h = Env.get("KALI_HOST");
        this.host = (h == null || h.isBlank()) ? "" : h.strip();
        String v = Env.get("KALI_VMX");
        this.vmx = (v == null || v.isBlank()) ? "" : v.strip();
        this.liveTarget = this.host;
    }

    public String name() { return "kali"; }

    /** user@ip to SSH to after {@link #ensureUp()} (falls back to KALI_HOST). */
    public String sshTarget() {
        return (liveTarget != null && !liveTarget.isBlank()) ? liveTarget : host;
    }

    /** Fire {@code vmrun start … nogui} without waiting for SSH. HUD uses this so the chip isn't stuck. */
    public void wakeHeadless() {
        if (host.isEmpty() || vmx.isEmpty()) return;
        if (reachable(configuredIp(), 300)) return;
        try {
            new ProcessBuilder(vmrun, "-T", "fusion", "start", vmx, "nogui")
                    .redirectErrorStream(true).start();
        } catch (Exception ignored) {}
    }

    /**
     * Start the VM headless if needed, then wait briefly for KALI_HOST:22.
     * Returns null when reachable; otherwise a short error (no multi-minute poll).
     */
    public String ensureUp() {
        if (host.isEmpty())
            return "KALI_HOST not set in the vyom launcher";
        if (reachable(configuredIp(), 400)) { liveTarget = host; return null; }
        if (vmx.isEmpty())
            return "Kali is not running and KALI_VMX not set - start Kali manually, or add KALI_VMX to the launcher";
        System.out.println("  (waking Kali headless...)");
        try {
            new ProcessBuilder(vmrun, "-T", "fusion", "start", vmx, "nogui")
                    .redirectErrorStream(true).start().waitFor(8, TimeUnit.SECONDS);
        } catch (Exception e) {
            return "could not start Kali: " + e.getMessage();
        }
        for (int i = 0; i < 10; i++) {          // ~4s — HUD ssh is the real wait, not this loop
            if (reachable(configuredIp(), 300)) { liveTarget = host; return null; }
            try { Thread.sleep(300); } catch (InterruptedException ignored) { break; }
        }
        liveTarget = host;
        return "Kali SSH not up yet — click KALI again in a few seconds";
    }

    public ToolResult run(String command) {
        String err = ensureUp();
        if (err != null) return ToolResult.fail(err);

        if (Abort.stopped()) return Abort.stoppedResult();
        try {
            Process p = new ProcessBuilder(
                    "ssh", "-o", "ConnectTimeout=10",
                    sshTarget(), command)
                    .redirectErrorStream(true).start();
            String out = Abort.drain(p, 120);
            if (Abort.stopped()) return Abort.stoppedResult();
            if (p.isAlive()) { p.destroyForcibly(); return ToolResult.fail("kali command timed out after 120s"); }
            int code = p.exitValue();
            out = out == null ? "" : out.strip();
            return code == 0 ? ToolResult.ok(out.isEmpty() ? "(done, no output)" : out)
                             : ToolResult.fail("exit " + code + ": " + out);
        } catch (Exception e) {
            return ToolResult.fail("kali ssh error: " + e.getMessage());
        }
    }

    private String configuredIp() {
        return host.contains("@") ? host.substring(host.indexOf('@') + 1) : host;
    }

    private boolean reachable(String ip, int timeoutMs) {
        if (ip == null || ip.isBlank()) return false;
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress(ip, 22), timeoutMs);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
    public boolean isReady() {
        return reachable(configuredIp(), 400);
    }
}
