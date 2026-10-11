import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Golden Eye — the Golden Gods Eye cockpit (Desktop/golden_gods_eye).
 *
 * <p>Auto lifecycle:
 * <ul>
 *   <li>{@link #ensureUp()} — starts {@code npm run dev} if nothing is serving, then
 *       BLOCKS polling a set of common dev-server ports until one accepts a connection
 *       (Vite defaults to 5173, but the project may be pinned to 4000/3000/etc; whichever
 *       binds first is used). Returns true on success. Blocks up to {@link #BOOT_TIMEOUT_MS}.</li>
 *   <li>{@link #url()} — the URL that {@link #ensureUp()} actually resolved to
 *       (http://127.0.0.1:&lt;detected-port&gt;). Never call before {@link #ensureUp()}.</li>
 *   <li>{@link #shutdown()} — kills the dev server IFF we started it (pre-existing user
 *       processes are left alone). Wired as a JVM shutdown hook too so nothing leaks on
 *       an abrupt Vyom exit.</li>
 * </ul>
 */
public final class GoldenEye {

    /** Nominal URL used by FastRouter etc. Real URL after startup is via {@link #url()}. */
    public static final String URL = "http://127.0.0.1:5173";

    /**
     * Candidate ports Vite / Next / whatever might bind to. First one to accept a
     * connection wins. 5173 first because that's Vite's default and matches what the
     * user's golden_gods_eye actually serves out of the box.
     */
    private static final int[] CANDIDATE_PORTS = { 5173, 4000, 4173, 3000, 5174, 8080 };

    /** How long ensureUp() will wait for a dev server to accept connections. */
    private static final long BOOT_TIMEOUT_MS = 20_000;

    /** Log file for npm run dev output - was DISCARDed before, hiding all failures. */
    public static final Path LOG = Paths.get(System.getProperty("java.io.tmpdir"), "vyom-golden-eye.log");

    private static final Object SPAWN_LOCK = new Object();

    /** The npm process WE spawned. Null if we didn't start it (already up, or spawn failed). */
    private static volatile Process devProc;

    /** Port the currently-serving dev server bound to; -1 until ensureUp() succeeds. */
    private static volatile int activePort = -1;

    static {
        // Lifecycle (the one owner of WHEN) kills our npm at quit and on an abrupt exit (Cmd-Q, kill, crash), and
        // drives the Servers menu's start/stop. Someone else's dev server is never ours, so it is never touched.
        Lifecycle.resource("golden-eye", Lifecycle.Kind.PROCESS, "npm dev server: started on demand, stopped at exit if I started it")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return isRunning(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return startedByUs(); } })   // alive, not just non-null
            .start(new Runnable() { public void run() { ensureUp(); } })
            .stop(new Runnable() { public void run() { shutdown(); } })
            .register();
    }

    private GoldenEye() {}

    /** True if the URL looks like it points to a Golden Eye dev server on any known port. */
    public static boolean isUrl(String url) {
        if (url == null) return false;
        String u = url.toLowerCase();
        for (int p : CANDIDATE_PORTS) {
            if (u.contains("127.0.0.1:" + p) || u.contains("localhost:" + p)) return true;
        }
        return false;
    }

    /** The URL ensureUp() resolved to. Only valid AFTER ensureUp() returns true. */
    public static String url() {
        int p = activePort;
        return p > 0 ? "http://127.0.0.1:" + p : URL;
    }

    /** Quick non-blocking-ish check (a few short TCP probes): is a dev server serving now? */
    public static boolean isRunning() { return anyPortUp() > 0; }

    /** Did WE start the current dev server (vs. the user having it up already)? */
    public static boolean startedByUs() { Process p = devProc; return p != null && p.isAlive(); }

    /**
     * Ensure the cockpit is serving. Blocks the calling thread until any candidate port
     * responds or the timeout hits. Returns true on success. Do NOT call from FX/AWT.
     */
    public static boolean ensureUp() {
        int p = anyPortUp();
        if (p > 0) { activePort = p; return true; }

        Path dir = root();
        if (dir == null || !Files.isDirectory(dir)) return false;

        // Serialise spawns: two near-simultaneous calls must not launch two npms.
        synchronized (SPAWN_LOCK) {
            if (anyPortUp() < 0 && (devProc == null || !devProc.isAlive())) {
                try {
                    ProcessBuilder pb = new ProcessBuilder(npmBin(), "run", "dev")
                            .directory(dir.toFile())
                            .redirectErrorStream(true)
                            .redirectOutput(LOG.toFile());
                    // When Vyom.app is launched via Finder/`open`, macOS gives it a minimal
                    // PATH without Homebrew, so npm's own `#!/usr/bin/env node` shebang fails
                    // with "env: node: No such file or directory". Prepend the brew/local bin
                    // dirs so node (and any tool the dev script needs) is findable.
                    java.util.Map<String, String> env = pb.environment();
                    String path = env.getOrDefault("PATH", "");
                    env.put("PATH", "/opt/homebrew/bin:/usr/local/bin:/opt/homebrew/sbin"
                            + (path.isEmpty() ? "" : ":" + path));
                    devProc = pb.start();
                } catch (Exception ignored) {
                    devProc = null;
                    return false;
                }
            }
        }

        // Poll every 250ms until ANY candidate port responds or timeout.
        long deadline = System.currentTimeMillis() + BOOT_TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            int up = anyPortUp();
            if (up > 0) { activePort = up; return true; }
            try { Thread.sleep(250); }
            catch (InterruptedException ie) { Thread.currentThread().interrupt(); return false; }
        }
        int up = anyPortUp();
        if (up > 0) { activePort = up; return true; }
        return false;
    }

    /**
     * Kill the dev server IFF we started it. No-op if someone else's dev server is up
     * (we only touch a process we spawned). Kills descendants too - npm intercepts SIGTERM
     * and doesn't always propagate to its vite/next child.
     */
    public static void shutdown() {
        Process p;
        synchronized (SPAWN_LOCK) {
            p = devProc;
            devProc = null;
            activePort = -1;
        }
        if (p == null) return;
        try { p.descendants().forEach(ph -> { try { ph.destroy(); } catch (Exception ignored) {} }); }
        catch (Exception ignored) {}
        try { p.destroy(); } catch (Exception ignored) {}
        try {
            if (!p.waitFor(1500, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                try { p.descendants().forEach(ph -> { try { ph.destroyForcibly(); } catch (Exception ignored) {} }); }
                catch (Exception ignored) {}
                try { p.destroyForcibly(); } catch (Exception ignored) {}
            }
        } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
    }

    /** First candidate port that accepts a TCP connect, or -1 if none. */
    private static int anyPortUp() {
        for (int p : CANDIDATE_PORTS) if (portUp(p)) return p;
        return -1;
    }

    private static String npmBin() {
        for (String p : new String[]{ "/opt/homebrew/bin/npm", "/usr/local/bin/npm" })
            if (Files.isExecutable(Path.of(p))) return p;
        return "npm";
    }

    private static Path root() {
        String e = Env.get("VYOM_GOLDEN_DIR");
        if (e != null && !e.isBlank()) return Paths.get(e.strip());
        return Paths.get(System.getProperty("user.home"), "ALPHAP", "ultron", "runtime", "golden_gods_eye");
    }

    private static boolean portUp(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), 200);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
