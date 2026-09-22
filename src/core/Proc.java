import java.io.File;
import java.util.List;

/**
 * Proc - run an external process with an explicit argv (no shell, so no injection), an optional
 * working directory, and a timeout, honouring voice barge-in via {@link Abort}. Shared by the
 * system-integration tools (git, docker, mac, tls, backup, ...) so none of them re-implement the
 * drain/timeout/cancel dance that {@link LocalBackend} and {@link Abort} already got right.
 */
final class Proc {

    private Proc() {}

    /** Run argv in {@code dir} (null = inherit), capturing merged stdout+stderr, killing after timeoutSec. */
    static ToolResult run(List<String> argv, File dir, int timeoutSec) {
        if (Abort.stopped()) return Abort.stoppedResult();
        try {
            ProcessBuilder pb = new ProcessBuilder(argv).redirectErrorStream(true);
            if (dir != null) { dir.mkdirs(); pb.directory(dir); }
            Process p = pb.start();
            String out = Abort.drain(p, timeoutSec);
            if (Abort.stopped()) return Abort.stoppedResult();
            if (p.isAlive()) { p.destroyForcibly(); return ToolResult.fail("timed out after " + timeoutSec + "s"); }
            int code = p.exitValue();
            out = out == null ? "" : out.strip();
            return code == 0 ? ToolResult.ok(out)
                             : ToolResult.fail("exit " + code + (out.isEmpty() ? "" : ": " + out));
        } catch (Exception e) {
            return ToolResult.fail(argv.isEmpty() ? "error: " + e.getMessage()
                                                  : "cannot run " + argv.get(0) + ": " + e.getMessage());
        }
    }

    static ToolResult run(List<String> argv, int timeoutSec) { return run(argv, null, timeoutSec); }

    /**
     * Like {@link #run(List, int)} but feeds {@code stdin} to the child's standard input. The write runs on a
     * daemon thread so a child that reads a lot of input can't deadlock against our own draining of stdout.
     */
    static ToolResult runWithInput(List<String> argv, String stdin, int timeoutSec) {
        if (Abort.stopped()) return Abort.stoppedResult();
        try {
            Process p = new ProcessBuilder(argv).redirectErrorStream(true).start();
            Thread feeder = new Thread(() -> {
                try (java.io.OutputStream os = p.getOutputStream()) {
                    if (stdin != null) os.write(stdin.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                } catch (Exception ignore) {}
            });
            feeder.setDaemon(true);
            feeder.start();
            String out = Abort.drain(p, timeoutSec);
            if (Abort.stopped()) return Abort.stoppedResult();
            if (p.isAlive()) { p.destroyForcibly(); return ToolResult.fail("timed out after " + timeoutSec + "s"); }
            int code = p.exitValue();
            out = out == null ? "" : out.strip();
            return code == 0 ? ToolResult.ok(out)
                             : ToolResult.fail("exit " + code + (out.isEmpty() ? "" : ": " + out));
        } catch (Exception e) {
            return ToolResult.fail(argv.isEmpty() ? "error: " + e.getMessage()
                                                  : "cannot run " + argv.get(0) + ": " + e.getMessage());
        }
    }

    /** Is an executable on PATH? Used to give an honest "install X" message instead of a stack trace. */
    static boolean has(String exe) {
        try {
            Process p = new ProcessBuilder("sh", "-c", "command -v " + exe).redirectErrorStream(true).start();
            p.waitFor();
            return p.exitValue() == 0;
        } catch (Exception e) { return false; }
    }

    /** Pull a String arg, trimmed; null/blank -> null. */
    static String str(java.util.Map<String,Object> args, String key) {
        Object v = args.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).strip();
        return s.isEmpty() ? null : s;
    }
}
