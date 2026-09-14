import java.util.concurrent.TimeUnit;

/** Voice barge-in: kill in-flight processes instead of waiting for them to finish. */
final class Abort {

    private Abort() {}

    static boolean stopped() { return Cancel.requested(); }

    /** The sentinel result the engine recognises as a clean stop. Kept as the literal "stopped" because
     *  WorkflowEngine/VyomEngine test {@code "stopped".equals(err)}; the WHY is carried by {@link Cancel#reason()}. */
    static ToolResult stoppedResult() { return ToolResult.fail("stopped"); }

    /**
     * Read process output while honouring cancellation. The process is torn down the INSTANT a stop is
     * requested - a {@link Cancel} interrupt hook destroys it immediately rather than waiting for the next
     * poll - and also on the timeout. The poll loop remains as a belt-and-braces fallback. {@code null}
     * output with stopped() true means aborted.
     */
    static String drain(Process p, int timeoutSec) throws Exception {
        StringBuilder out = new StringBuilder();
        Thread reader = new Thread(() -> {
            try {
                byte[] buf = new byte[4096];
                int n;
                while ((n = p.getInputStream().read(buf)) >= 0)
                    out.append(new String(buf, 0, n));
            } catch (Exception ignored) {}
        }, "vyom-abort-drain");
        reader.setDaemon(true);
        reader.start();
        long deadline = System.currentTimeMillis() + timeoutSec * 1000L;
        // Instant teardown: if a stop is requested while this process runs, kill it now (don't wait for
        // the 120ms poll). The handle is closed in finally so a finished process's hook never fires later.
        Cancel.Handle kill = Cancel.onCancel(p::destroyForcibly);
        try {
            while (p.isAlive()) {
                if (stopped()) {
                    p.destroyForcibly();
                    return null;
                }
                if (System.currentTimeMillis() > deadline) {
                    p.destroyForcibly();
                    reader.join(500);
                    return out.toString();
                }
                p.waitFor(120, TimeUnit.MILLISECONDS);
            }
        } finally {
            kill.close();
            reader.join(800);
        }
        return out.toString();
    }
}
