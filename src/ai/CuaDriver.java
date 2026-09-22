import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * CuaDriver - Vyom's bridge to the cua desktop-automation engine (https://github.com/trycua/cua), driven through
 * its real command-line surface (`cua-driver list-tools` / `describe` / `call`, verified against v0.28.2).
 *
 * cua is the HANDS: it inspects native macOS apps and clicks/types/scrolls on them in the BACKGROUND (without
 * stealing the pointer or focus). Vyom is the BRAIN - a vision model looks at what cua returns and decides the
 * next action. Two deliberate design choices:
 *   1. RUNTIME DISCOVERY, NOT KEYWORDS. Action verbs are read live from the driver (`list-tools`) - never
 *      hardcoded - so Vyom adapts to whatever this driver build exposes and the model reasons over the real
 *      capabilities, instead of matching fixed trigger words.
 *   2. FULLY OPTIONAL + SAFE. Every method degrades to a clear "not installed / not permitted" string when the
 *      binary is absent, the daemon is down, or macOS permissions are still pending - so the app is unaffected
 *      and nothing acts without the user having granted access.
 *
 * Invocation model (from the installed driver): `list-tools`/`describe` work standalone; `call <tool>` talks to a
 * running daemon that the user starts via `cua-driver permissions grant` (which attributes macOS Accessibility +
 * Screen-Recording grants to the CuaDriver.app identity - a daemon we'd start from the JVM would sit behind a
 * pending permission gate, so we deliberately do NOT auto-start it). Until the user grants, `call` returns a
 * PERMISSION-pending marker, which we surface as guidance rather than an error.
 */
public class CuaDriver {

    /** Shown wherever the driver is missing - one place, so every caller says the same thing. */
    public static final String INSTALL_HINT =
        "cua-driver isn't installed. Install it once with:\n"
      + "  curl -fsSL https://cua.ai/driver/install.sh | bash\n"
      + "(set CUA_DRIVER_BIN if it lands on an unusual path.)";

    /** Shown when the driver is installed but macOS access hasn't been granted / the daemon isn't up. */
    public static final String GRANT_HINT =
        "cua-driver is installed but not permitted yet. Grant macOS access once (this also starts its daemon):\n"
      + "  cua-driver permissions grant\n"
      + "then it can actually look at and operate apps. (Accessibility + Screen Recording, attributed to CuaDriver.)";

    private static volatile String cachedBin;              // resolved path ("" = looked, none found)
    private static volatile long lastProbe;
    private static volatile boolean lastAvailable;
    private static final long PROBE_TTL_MS = 30_000;

    // ---- task-scoped daemon lifecycle: the driver starts WITH a desktop task and is reaped once it goes idle,
    //      so nothing lingers in the background. We only ever stop a daemon WE started (never one the user set up
    //      via `permissions grant` / autostart). Launched through LaunchServices (`open -g -a CuaDriver`) so its
    //      macOS grants attribute to the CuaDriver app identity, not the JVM. ------------------------------------
    private static final String SOCKET = System.getProperty("user.home") + "/Library/Caches/cua-driver/cua-driver.sock";
    private static final long IDLE_REAP_MS = 90_000;       // stop our daemon this long after the last desktop action
    private static volatile long lastUse;
    private static volatile boolean weStarted;             // did VYOM launch the daemon? only then may we reap it
    private static volatile boolean reaperOn;

    private static boolean socketUp() { return new File(SOCKET).exists(); }

    /** Ensure the driver daemon is running for a desktop task. If it's already up (user-owned), reuse it; else
     *  launch CuaDriver in the background under its own identity and wait briefly for the socket. Idempotent. */
    public static synchronized boolean ensureUp(int waitSec) {
        if (!available()) return false;
        if (socketUp()) { startReaper(); return true; }
        try {
            new ProcessBuilder("open", "-g", "-a", "CuaDriver", "--args", "serve", "--socket", SOCKET)
                .redirectErrorStream(true).start();
        } catch (Exception e) { Fault.note("cua.ensureUp", e); return false; }
        long deadline = System.currentTimeMillis() + Math.max(1, waitSec) * 1000L;
        while (System.currentTimeMillis() < deadline) {
            if (socketUp()) { weStarted = true; startReaper(); return true; }
            try { Thread.sleep(200); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
        }
        return socketUp();
    }

    private static void noteUse() { lastUse = System.currentTimeMillis(); }

    private static synchronized void startReaper() {
        if (reaperOn) return;
        reaperOn = true;
        Thread t = new Thread(() -> {
            while (true) {
                try { Thread.sleep(15_000); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); return; }
                if (weStarted && socketUp() && System.currentTimeMillis() - lastUse > IDLE_REAP_MS) {
                    stopDaemon();
                    weStarted = false;   // back to dormant until the next desktop task starts it again
                }
            }
        }, "cua-idle-reaper");
        t.setDaemon(true);
        t.start();
    }

    /** Stop the daemon (only meaningful for one we started). Called by the reaper and on Vyom shutdown. */
    public static void shutdown() { if (weStarted) stopDaemon(); }

    private static void stopDaemon() {
        try { cli(List.of("stop"), 5); } catch (Exception ignored) {}
    }

    /** Resolve the executable: explicit env override, then the login-shell PATH, then the usual install dirs. */
    private static String binary() {
        String c = cachedBin;
        if (c != null) return c.isEmpty() ? null : c;
        String found = resolveBinary();
        cachedBin = found == null ? "" : found;
        return found;
    }

    private static String resolveBinary() {
        String env = Env.get("CUA_DRIVER_BIN");
        if (env != null && !env.isBlank() && new File(env.trim()).canExecute()) return env.trim();
        try {
            Process p = new ProcessBuilder("sh", "-lc", "command -v cua-driver").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).strip();
            p.waitFor(3, TimeUnit.SECONDS);
            if (!out.isBlank() && new File(out).canExecute()) return out;
        } catch (Exception ignored) {}
        for (String dir : List.of(System.getProperty("user.home") + "/.local/bin",
                "/opt/homebrew/bin", "/usr/local/bin", System.getProperty("user.home") + "/.cua/bin")) {
            File f = new File(dir, "cua-driver");
            if (f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

    /** Is the driver installed and runnable right now? Cached briefly so the hot path never re-scans. */
    public static boolean available() {
        long now = System.currentTimeMillis();
        if (now - lastProbe < PROBE_TTL_MS) return lastAvailable;
        lastProbe = now;
        ToolResult r = cli(List.of("--version"), 4);
        lastAvailable = r != null && r.ok();
        return lastAvailable;
    }

    /** The action verbs this driver build exposes right now (name + one-line purpose), read live via list-tools.
     *  Standalone - needs neither the daemon nor macOS grants. Empty when the driver is missing. */
    public static List<Cap> discover() {
        List<Cap> caps = new ArrayList<>();
        if (!available()) return caps;
        ToolResult r = cli(List.of("list-tools"), 8);
        if (r == null || !r.ok()) return caps;
        for (String line : r.output().split("\\r?\\n")) {
            int i = line.indexOf(": ");
            if (i > 0 && line.charAt(0) != ' ') caps.add(new Cap(line.substring(0, i).strip(), line.substring(i + 2).strip()));
        }
        return caps;
    }

    /** Human-readable macOS permission + daemon status (from `permissions status`). "" when unavailable. */
    public static String permissionStatus() {
        if (!available()) return "";
        ToolResult r = cli(List.of("permissions", "status"), 8);
        return r == null ? "" : r.output().strip();
    }

    /**
     * Invoke ONE discovered tool by its exact name (never a verb we invent), with optional JSON arguments. Returns
     * the driver's raw stdout, or null when the driver is absent. The caller inspects the text: a running daemon
     * returns the tool's JSON result; otherwise the driver prints a clear "daemon not running" or
     * "permissions_pending" line, which callers turn into {@link #GRANT_HINT} rather than a hard failure.
     */
    public static String call(String tool, String argsJson, int timeoutSec) {
        if (tool == null || tool.isBlank() || !available()) return null;
        ensureUp(6);       // start the daemon WITH the task (idle-reaped afterward); no-op if already up
        noteUse();         // reset the idle timer so a multi-step task keeps it warm
        List<String> argv = new ArrayList<>(List.of("call", tool));
        if (argsJson != null && !argsJson.isBlank() && !argsJson.strip().equals("{}")) { argv.add("--json"); argv.add(argsJson); }
        ToolResult r = cli(argv, timeoutSec);
        return r == null ? null : r.output();
    }

    /** True when the driver's reply means "not permitted / daemon not up yet" (so callers show GRANT_HINT). */
    public static boolean notPermitted(String reply) {
        if (reply == null) return true;
        String l = reply.toLowerCase();
        return l.contains("permissions_pending") || l.contains("permission") && l.contains("pending")
            || l.contains("daemon is not running") || l.contains("not running on");
    }

    /**
     * Run a cua-driver subcommand with a bounded timeout, stderr folded in, and — crucially — stdin redirected
     * from /dev/null. `cua-driver call` reads its arguments from stdin when stdin is NOT a TTY (which it never is
     * under the JVM), so without an immediate EOF it blocks forever and every call times out. /dev/null gives it
     * that EOF. Output is drained on a daemon thread so a large reply can't dead-lock the pipe buffer.
     */
    private static ToolResult cli(List<String> sub, int timeoutSec) {
        String bin = binary();
        if (bin == null) return null;
        List<String> argv = new ArrayList<>();
        argv.add(bin);
        argv.addAll(sub);
        try {
            ProcessBuilder pb = new ProcessBuilder(argv).redirectErrorStream(true);
            pb.redirectInput(ProcessBuilder.Redirect.from(new File("/dev/null")));   // EOF on stdin: `call` won't block
            Process p = pb.start();
            StringBuilder out = new StringBuilder();
            Thread reader = new Thread(() -> {
                try { out.append(new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)); }
                catch (Exception ignored) {}
            }, "cua-cli-reader");
            reader.setDaemon(true);
            reader.start();
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) { p.destroyForcibly(); return ToolResult.fail("timed out after " + timeoutSec + "s"); }
            reader.join(1000);
            String o = out.toString().strip();
            return p.exitValue() == 0 ? ToolResult.ok(o) : ToolResult.fail("exit " + p.exitValue() + (o.isEmpty() ? "" : ": " + o));
        } catch (Exception e) { Fault.note("cua.cli", e); return null; }
    }

    /** A discovered capability: the driver's own tool name + its self-described purpose (data for the model). */
    public static final class Cap {
        public final String name, description;
        Cap(String name, String description) { this.name = name; this.description = description == null ? "" : description; }
    }
}
