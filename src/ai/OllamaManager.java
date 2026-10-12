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

    private volatile Process started; // non-null only if WE started ollama (this JVM)
    // An ollama an EARLIER Vyom started and then lost track of (hard kill / crash): re-adopted only when
    // OwnedProcesses proves it is that exact process (pid + start time + executable). Null otherwise.
    private volatile ProcessHandle orphan;
    static final String LEDGER_NAME = "ollama";
    private final Object stopLock = new Object();   // serialises shutdown() vs the exit hook (stop exactly once)

    /**
     * Registers with {@link Lifecycle} — the ONE owner that decides when ollama stops (clean quit, crash-safe exit
     * hook, the Servers menu). This class keeps only the HOW: ensureUp / isUp / shutdown / startedByUs. The server
     * stays up in BOTH modes (embeddings serve online too); only the models inside it follow the mode
     * ({@link OllamaModels}). An externally-started ollama is never ours, so it is never stopped.
     */
    public OllamaManager() {
        final OllamaManager self = this;
        Lifecycle.resource("ollama", Lifecycle.Kind.SERVER,
                "always up in both modes (embeddings serve online); stopped at quit only if I started it")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.isUp(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.startedByUs(); } })
            .start(new Runnable() { public void run() { self.ensureUp(); } })
            .stop(new Runnable() { public void run() { self.shutdown(); } })
            .detail(new java.util.function.Supplier<String>() { public String get() {
                return self.startedByUs() ? "OLLAMA_KEEP_ALIVE=5m, max 2 models resident" + (kvQ8Enabled() ? ", KV cache q8_0" : "")
                                          : "server env not set by me"; } })
            .register();
        OllamaModels.register();
    }

    /**
     * Crash-safe engine cleanup is ON unless VYOM_ENGINE_SHUTDOWN_HOOK is 0/false/off/no (now owned by
     * {@link Lifecycle}'s single exit hook; kept here for existing callers).
     */
    static boolean exitHookEnabled() { return Lifecycle.engineHookEnabled(); }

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
        String bin = resolveOllama();
        if (isUp()) {
            reclaimOrphan();                                   // OUR orphan from a hard-killed Vyom → ours again
            if (startedByUs() || !takeOverExternal(bin)) return true;
            // an Ollama Vyom didn't start was stopped (VYOM_OWN_OLLAMA) → start a fresh one Vyom owns, below
        }
        if (bin == null) return false;   // ollama not installed anywhere we know
        try {
            ProcessBuilder pb = new ProcessBuilder(bin, "serve");
            serverEnv(pb.environment());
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

    /**
     * The environment for an ollama server VYOM starts (never applied to one that is already running — the user's
     * own server keeps its own env). Pure apart from reading the VYOM_* dials, so it is unit-testable.
     */
    static void serverEnv(java.util.Map<String, String> env) {
        env.put("OLLAMA_KEEP_ALIVE", "5m");   // free the model's RAM after 5 min idle (was -1 = pinned forever)
        // Cap how many models Ollama holds resident AT ONCE, so heavy tiers can't stack and swamp a 16 GB Mac
        // (3B + 7B + 30B ≈ 20 GB -> swap/thrash). With Rapid-MLX carrying the fast tier, Ollama here only ever
        // needs the tiny embed model plus ONE heavy (the 30B) on demand; loading a new heavy evicts the
        // previous one by LRU instead of adding to the pile. Env-tunable (VYOM_OLLAMA_MAX_LOADED, default 2).
        String maxLoaded = Env.get("VYOM_OLLAMA_MAX_LOADED");
        env.put("OLLAMA_MAX_LOADED_MODELS", (maxLoaded != null && !maxLoaded.isBlank()) ? maxLoaded.trim() : "2");
        // VYOM_OLLAMA_KV_Q8 (default ON): an 8-bit KV cache (+ flash attention, which q8_0 KV requires and Ollama
        // 0.32 already auto-enables). Measured on a private instance (docs/latency-baseline.md "Offline RAM diet"):
        // the 30B's 8192-token KV 768 → 408 MiB, resident 14.27 → 13.92 GB (less of it spilling to the CPU), decode
        // equal-or-better; 3B KV 288 → 153 MiB; temperature-0 answers identical or equivalent. 0/off/false/no ⇒ the
        // old env exactly.
        if (kvQ8Enabled()) {
            env.put("OLLAMA_FLASH_ATTENTION", "1");
            env.put("OLLAMA_KV_CACHE_TYPE", "q8_0");
        }
    }

    /** VYOM_OLLAMA_KV_Q8: default ON; {@code 0/off/false/no} ⇒ off. Only affects an ollama Vyom itself starts. */
    static boolean kvQ8Enabled() {
        String v = Env.get("VYOM_OLLAMA_KV_Q8");
        if (v == null || v.isBlank()) return true;
        v = v.trim().toLowerCase();
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no"));
    }

    /**
     * The user's order (2026-10-12): Vyom OWNS its Ollama. An Ollama that is already answering on Vyom's LOCAL port
     * but that Vyom didn't start (e.g. a days-old server that degraded ~5x) is stopped here so a fresh one starts
     * with Vyom's settings, is managed by Lifecycle, and is stopped at quit / force-quit. Only when ALL hold:
     * VYOM_OWN_OLLAMA (default ON), the URL is this machine's default port, the ollama binary exists to restart it,
     * and the process listening there really IS ollama. Returns true only if it stopped one and the port is free.
     */
    boolean takeOverExternal(String bin) {
        if (!VyomGuardian.ownOllama() || bin == null || !localDefault()) return false;
        java.util.List<ProcessHandle> servers = new java.util.ArrayList<>();
        for (long pid : listeningPids(VyomGuardian.ollamaPort())) {
            ProcessHandle.of(pid).ifPresent(h -> {
                if (h.info().command().orElse("").contains("ollama")) servers.add(h);
            });
        }
        if (servers.isEmpty()) return false;                   // something else answers there (a test fake…) — leave it
        for (ProcessHandle h : servers) VyomGuardian.stop(h);  // its model runners exit with it
        for (int i = 0; i < 20 && isUp(); i++) {
            try { Thread.sleep(250); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
        }
        boolean free = !isUp();
        System.out.println("OLLAMA took over: stopped an Ollama Vyom didn't start (pid "
                + servers.get(0).pid() + ") — starting a fresh one Vyom owns" + (free ? "" : " [port still busy]"));
        return free;
    }

    /** Is Ollama configured at this machine's default address (not a remote/custom server)? */
    static boolean localDefault() {
        try {
            java.net.URI u = java.net.URI.create(base());
            String h = u.getHost();
            return ("127.0.0.1".equals(h) || "localhost".equals(h)) && (u.getPort() == 11434 || u.getPort() == -1);
        } catch (Exception e) { return false; }
    }

    /** PIDs listening on a local TCP port (lsof). Empty on any failure. */
    static java.util.List<Long> listeningPids(int port) {
        java.util.List<Long> out = new java.util.ArrayList<>();
        try {
            Process p = new ProcessBuilder("lsof", "-nP", "-iTCP:" + port, "-sTCP:LISTEN", "-t").redirectErrorStream(true).start();
            String o = new String(p.getInputStream().readAllBytes());
            p.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            for (String l : o.split("\\s+")) { try { if (!l.isBlank()) out.add(Long.parseLong(l.trim())); } catch (NumberFormatException ignored) {} }
        } catch (Exception ignored) {}
        return out;
    }

    /** Record a process WE started — in memory AND in the persistent OwnedProcesses record, so a hard kill of this
     *  JVM can't turn it into a permanent "not mine" server. Crash-safe cleanup = Lifecycle's single exit hook. */
    void adopt(Process p) {
        started = p;
        if (p != null) { try { OwnedProcesses.record(LEDGER_NAME, p.toHandle()); } catch (Throwable ignored) {} }
    }

    /** An ollama is already answering: if it is provably the one an earlier Vyom started (OwnedProcesses: same pid,
     *  start time and executable), take ownership back so it is managed and stopped at quit like any of ours. A server
     *  the user started has no record, so it is never adopted. Returns true if one was reclaimed. */
    boolean reclaimOrphan() {
        if (started != null || orphan != null) return false;
        java.util.Optional<ProcessHandle> h = OwnedProcesses.recover(LEDGER_NAME);
        if (h.isEmpty()) return false;
        orphan = h.get();
        System.out.println("OLLAMA reclaimed pid " + orphan.pid() + " — started by an earlier Vyom that was hard-killed;"
                + " it is managed (and stopped at quit) again");
        return true;
    }

    /** Stop ollama ONLY if we started it. Call on app exit. Idempotent: the clean quit and the exit hook may
     *  both call it — the first takes the process under the lock, any later call finds null and returns. */
    public void shutdown() {
        synchronized (stopLock) {
            ProcessHandle o = orphan;
            if (o != null) {                       // a reclaimed orphan: same bounded SIGTERM → SIGKILL
                orphan = null;
                o.destroy();
                try { o.onExit().get(3, java.util.concurrent.TimeUnit.SECONDS); }
                catch (Exception notYet) { o.destroyForcibly(); }
                OwnedProcesses.forget(LEDGER_NAME);
            }
            Process p = started;
            if (p == null) return;
            started = null;
            p.destroy();   // SIGTERM: ollama serve normally exits promptly
            // …but this runs on the quit path BEFORE the JVM halt, so a serve that ignores SIGTERM must
            // not hang the whole app on exit — force-kill it if it hasn't gone in a few seconds.
            try { if (!p.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) p.destroyForcibly(); }
            catch (InterruptedException ignored) { Thread.currentThread().interrupt(); p.destroyForcibly(); }
            OwnedProcesses.forget(LEDGER_NAME);
        }
    }

    /** did we start ollama ourselves (this run, or a reclaimed orphan of an earlier run)? */
    public boolean startedByUs() { ProcessHandle o = orphan; return started != null || (o != null && o.isAlive()); }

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
