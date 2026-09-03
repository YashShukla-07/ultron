import java.util.concurrent.TimeUnit;

/** Voice barge-in: kill in-flight processes instead of waiting for them to finish. */
final class Abort {

    private Abort() {}

    static boolean stopped() { return SpeakStream.cancelled(); }

    static ToolResult stoppedResult() { return ToolResult.fail("stopped"); }

    /**
     * Read process output, polling cancel. Destroys the process if the user barged in
     * or the timeout elapses. {@code null} output with stopped() true means aborted.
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
            reader.join(800);
        }
        return out.toString();
    }
}
