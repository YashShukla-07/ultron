import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;

/**
 * OllamaManager - starts the local ollama server when Vyom opens, and stops it
 * when Vyom closes (only if Vyom was the one that started it - it won't kill an
 * ollama you already had running).
 *
 * Vyom's ask tool needs ollama at 127.0.0.1:11434 (override with VYOM_OLLAMA_URL — see {@link #base()}).
 * This makes starting it automatic so you never start it by hand.
 */
public class OllamaManager {

    /**
     * Base URL of the local Ollama server. Override with VYOM_OLLAMA_URL to point the local tier at a
     * remote host, a different port, or an Ollama-API-compatible replacement, with no code change.
     * Trailing slash trimmed. Shared by every Ollama call site (Ai, AiRouter, Prahari, Embeddings).
     */
    public static String base() {
        String u = Env.get("VYOM_OLLAMA_URL");
        if (u == null || u.isBlank()) return "http://127.0.0.1:11434";
        u = u.trim();
        return u.endsWith("/") ? u.substring(0, u.length() - 1) : u;
    }

    private final HttpClient http = Http.AI;   // shared AI-path client (see core/Http.AI)

    private volatile Process started; // non-null only if WE started ollama
    private final Object stopLock = new Object();   // serialises shutdown() vs the exit hook (stop exactly once)
    private final java.util.concurrent.atomic.AtomicBoolean hookRegistered = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile Thread exitHook;                 // the registered JVM shutdown hook (null until WE start a process)

    /**
     * Crash-safe engine cleanup is ON unless VYOM_ENGINE_SHUTDOWN_HOOK is 0/false/off/no. Shared with
     * {@link Powertrain} so one flag reverts both owners to "clean-quit cleanup only".
     */
    static boolean exitHookEnabled() {
        String v = Env.get("VYOM_ENGINE_SHUTDOWN_HOOK");
        if (v == null || v.isBlank()) return true;
        v = v.trim().toLowerCase();
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no"));
    }

    /** true if the ollama server is currently answering. */
    public boolean isUp() {
        try {
            HttpRequest r = HttpRequest.newBuilder()
                    .uri(URI.create(base() + "/api/tags")).timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
            return res.statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    /**
     * Ensure ollama is running. If it's already up, do nothing. If not, launch
     * `ollama serve` in the background and wait until it answers (up to ~20s).
     * Returns true if ollama is up by the end.
     */
    public boolean ensureUp() {
        if (isUp()) return true;   // already running (maybe user started it) - leave it alone
        String bin = resolveOllama();
        if (bin == null) return false;   // ollama not installed anywhere we know
        try {
            ProcessBuilder pb = new ProcessBuilder(bin, "serve");
            pb.environment().put("OLLAMA_KEEP_ALIVE", "5m");   // free the model's RAM after 5 min idle (was -1 = pinned forever)
            // Cap how many models Ollama holds resident AT ONCE, so heavy tiers can't stack and swamp a 16 GB Mac
            // (3B + 7B + 30B ≈ 20 GB -> swap/thrash). With Rapid-MLX carrying the fast tier, Ollama here only ever
            // needs the tiny embed model plus ONE heavy (the 30B) on demand; loading a new heavy evicts the
            // previous one by LRU instead of adding to the pile. Env-tunable (VYOM_OLLAMA_MAX_LOADED, default 2).
            // NOTE: only applies when Vyom STARTS ollama; if ollama is already running, set this in its own env.
            String maxLoaded = Env.get("VYOM_OLLAMA_MAX_LOADED");
            pb.environment().put("OLLAMA_MAX_LOADED_MODELS",
                    (maxLoaded != null && !maxLoaded.isBlank()) ? maxLoaded.trim() : "2");
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
            pb.redirectError(ProcessBuilder.Redirect.DISCARD);
            adopt(pb.start());
        } catch (Exception e) {
            return false;
        }
        // wait for it to come up
        for (int i = 0; i < 40; i++) {
            if (isUp()) return true;
            try { Thread.sleep(500); } catch (InterruptedException ignored) { return isUp(); }
        }
        return isUp();
    }

    /** Record a process WE started and, the first time, register the crash-safe exit hook. */
    void adopt(Process p) {
        started = p;
        if (p != null) registerExitHook();
    }

    /**
     * Register ONE JVM shutdown hook per manager (lazily, the first time WE start ollama) that runs the same
     * {@link #shutdown()}. The clean-quit handler in VyomUI already calls shutdown(); this covers the abnormal
     * exits it misses (uncaught exception / System.exit / external SIGTERM), which would otherwise orphan a
     * Vyom-started `ollama serve` and its resident model. An externally-started ollama is never adopted, so the
     * hook is never registered for it — and shutdown() is a no-op while {@code started == null} anyway.
     * NOTE: Runtime.halt(0) (Chromium's quit path) skips shutdown hooks — fine, because on a clean quit the
     * explicit cleanup has already run BEFORE the halt; the hook only matters when halt is never reached.
     * SIGKILL (kill -9) runs nothing at all; that case stays out of reach.
     */
    private void registerExitHook() {
        if (!exitHookEnabled() || !hookRegistered.compareAndSet(false, true)) return;
        Thread t = new Thread(this::shutdown, "vyom-ollama-exit");
        try { Runtime.getRuntime().addShutdownHook(t); exitHook = t; }
        catch (IllegalStateException alreadyExiting) { /* JVM is already shutting down: nothing to add */ }
    }

    /** test seam: the registered exit hook, or null if none was registered. */
    Thread exitHook() { return exitHook; }

    /** Stop ollama ONLY if we started it. Call on app exit. Idempotent: the clean quit and the exit hook may
     *  both call it — the first takes the process under the lock, any later call finds null and returns. */
    public void shutdown() {
        synchronized (stopLock) {
            Process p = started;
            if (p == null) return;
            started = null;
            p.destroy();   // SIGTERM: ollama serve normally exits promptly
            // …but this runs on the quit path BEFORE the JVM halt, so a serve that ignores SIGTERM must
            // not hang the whole app on exit — force-kill it if it hasn't gone in a few seconds.
            try { if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly(); }
            catch (InterruptedException ignored) { Thread.currentThread().interrupt(); p.destroyForcibly(); }
        }
    }

    /** did we start ollama ourselves? */
    public boolean startedByUs() { return started != null; }

    /**
     * Locate the ollama binary. A Finder-launched .app has a minimal PATH that
     * excludes Homebrew, so we check PATH first, then the usual install locations.
     * Returns an absolute path (or bare "ollama" if found on PATH), or null.
     */
    private static String resolveOllama() {
        String override = Env.get("OLLAMA_BIN");
        if (override != null && !override.isBlank()) return override;
        try {   // self-contained copy bundled in the app (Contents/app/ollama)
            java.io.File jar = new java.io.File(
                    OllamaManager.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            java.io.File b = new java.io.File(jar.getParentFile(), "ollama");
            if (b.canExecute()) return b.getPath();
        } catch (Exception ignored) {}
        try {
            Process p = new ProcessBuilder("which", "ollama").redirectErrorStream(true).start();
            if (p.waitFor() == 0) return "ollama";   // on PATH (terminal launch)
        } catch (Exception ignored) {}
        for (String cand : new String[]{"/opt/homebrew/bin/ollama", "/usr/local/bin/ollama"}) {
            if (Files.isExecutable(Paths.get(cand))) return cand;
        }
        return null;
    }
}
