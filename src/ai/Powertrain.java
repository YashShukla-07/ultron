import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * Powertrain — the engine supervisor. The hot path in {@link Ai} is fast only when its local engines are
 * actually running; before this class, nothing STARTED the fast engine and nothing RESTARTED one that died.
 * A closed :8000 made {@link Colibri#up()} read false forever, so the whole fast tier + SIMPLE hedge were
 * skipped every turn and "hii" fell silently through to a cold Ollama. This is the missing fuel pump.
 *
 * Responsibilities (an F1 powertrain: supervised, measured, fails LOUDLY):
 *   1. Ensure Ollama is up (the guaranteed local brain) and keep the FAST tier warm so local answers are instant.
 *   2. Optionally LAUNCH + supervise a real fast engine on :8000 (an MLX/OpenAI-compatible server) when one is
 *      configured — auto-preferred by {@link Ai} the moment it answers, with the warm Ollama 3B as fallback.
 *   3. Optionally launch the HEAVY disk-streamer on :8001 (gated on {@link Ai#streamHeavy()}).
 *   4. A restart-on-death watchdog with bounded backoff, so a crashed engine comes back instead of silently
 *      degrading — and a permanently-broken one logs once and stops thrashing.
 *   5. {@link #doctor()} — a loud one-line readiness table at boot, so the engine's state is observable, not guessed.
 *
 * Config (all optional; a blank launch command means "don't launch, only supervise/report" so behaviour is
 * unchanged until you opt in):
 *   VYOM_FAST_ENGINE_CMD    command to serve the fast engine on :8000, e.g.
 *                           "python3 -m mlx_lm.server --model mlx-community/Qwen2.5-3B-Instruct-4bit --port 8000"
 *   VYOM_HEAVY_ENGINE_CMD   command to serve the heavy streamer on :8001 (default: the bundled ./colibri.sh)
 *   VYOM_FAST_OLLAMA_MODEL  which Ollama model is the fast tier to keep warm (default: first installed of
 *                           vyom-fast-trained:3b, vyom-fast:3b, qwen2.5:7b)
 *   VYOM_POWERTRAIN_WATCHDOG_MS   how often the watchdog re-checks the engines (default 10000)
 */
public class Powertrain {

    private final HttpClient http = Http.AI;          // shared AI-path client
    private final OllamaManager ollama;               // owned by the caller (VyomUI); we only ensureUp/health-check it
    private final Colibri fast  = new Colibri();       // :8000 client (VYOM_COLIBRI_URL)
    private final Colibri heavy = new Colibri(Ai.heavyUrl()); // :8001 client (health probe only)

    private volatile Process fastProc;                 // non-null only if WE launched the :8000 engine
    private volatile Process heavyProc;                // non-null only if WE launched the :8001 engine
    private volatile boolean running = false;          // false after shutdownAll() so the watchdog stops
    private final Object stopLock = new Object();      // serialises shutdownAll() vs the exit hook (stop exactly once)
    // Lifecycle mode policy: the heavy engine is a LOCAL brain, so it is not kept running while the cloud answers.
    // True when we deliberately stopped (online flip) or deferred (online boot) OUR heavy engine — so going
    // offline again brings it back exactly as an offline boot would.
    private volatile boolean heavyWanted = false;
    private volatile java.util.function.BooleanSupplier heavyHealth;   // test seam: null = the real :8001 probe
    private int fastFails = 0, heavyFails = 0;         // watchdog restart counters (only the watchdog duty touches them;
                                                       // a park is signalled via heavyWanted, never by resetting these)

    // fast-tier activity signal (Ollama path): the warmer re-warms only while the fast tier was recently used,
    // so it never pins the 3B's RAM once the cloud is doing all the answering. Bumped by Ai.noteFastUse -> here.
    private static volatile long lastFastUseAt = 0;

    // Lean-online: whether the CLOUD is the primary brain right now (online + not pinned LOCAL). Set by VyomCore
    // (which owns the router). The boot pre-warm consults it so we pre-warm the local fast tier ONLY when it is the
    // primary brain (offline/local), and stay lazy when the cloud is answering (online) — saving ~3.8 GB.
    private static volatile java.util.function.BooleanSupplier cloudPrimaryProbe;
    /** VyomCore wires this to {@code () -> router.online() && router.cloudEnabled()}. */
    public static void setCloudPrimaryProbe(java.util.function.BooleanSupplier p) { cloudPrimaryProbe = p; }

    public Powertrain(OllamaManager ollama) {
        this.ollama = ollama;
        // Register with Lifecycle — the ONE owner of WHEN (quit, crash-safe exit hook, the Servers menu, mode flips).
        // This class keeps the HOW: launch / health-check / restart / stop of the engines it launched.
        final Powertrain self = this;
        Lifecycle.resource("engines", Lifecycle.Kind.ENGINE,
                "supervisor: launches + watchdogs the local engines; stops only what I launched")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.running; } })
            // the supervisor itself is always ours while it runs (its stop only ever touches engines WE launched)
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.running || self.ownsFast() || self.ownsHeavy(); } })
            .start(new Runnable() { public void run() { self.startAll(); } })
            .stop(new Runnable() { public void run() { self.shutdownAll(); } })
            .onCloudPrimary(new Runnable() { public void run() { self.onCloudPrimary(); } })
            .onLocalPrimary(new Runnable() { public void run() { self.onLocalPrimary(); } })
            .register();
        Lifecycle.resource("fast:8000", Lifecycle.Kind.ENGINE,
                "opt-in fast tier (VYOM_FAST_ENGINE_CMD); kept in both modes; kept warm while used in the last 10m")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.fast.up(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.ownsFast(); } })
            .under("engines").register();
        Lifecycle.resource("heavy:8001", Lifecycle.Kind.ENGINE,
                "offline-only (VYOM_STREAM_HEAVY): stopped when online if I launched it, relaunched when offline")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return Ai.streamHeavy() && self.heavyUp(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.ownsHeavy(); } })
            .detail(new java.util.function.Supplier<String>() { public String get() {
                return !Ai.streamHeavy() ? "off (VYOM_STREAM_HEAVY unset)"
                     : (self.heavyWanted && !self.ownsHeavy() ? "parked while online — returns offline" : ""); } })
            .under("engines").register();
        Lifecycle.resource("ollama-fast-warm", Lifecycle.Kind.MODEL,
                "keeps the local fast model warm ONLY while local is the brain and it was used in the last 10m")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return Lifecycle.scheduled("ollama-fast-warm"); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return Lifecycle.scheduled("ollama-fast-warm"); } })
            .detail(new java.util.function.Supplier<String>() { public String get() {
                return lastFastUseAt == 0 ? "fast tier not used yet" : "last local use " + Lifecycle.human(msSinceFastUse()) + " ago"; } })
            .under("ollama").register();
    }

    /** test seam: the wired probe (so a test can restore it). */
    static java.util.function.BooleanSupplier cloudPrimaryProbe() { return cloudPrimaryProbe; }

    /** Is the cloud the primary brain right now? (VyomCore's probe: online && not LOCAL-pinned; false if unwired.) */
    static boolean cloudPrimaryNow() {
        java.util.function.BooleanSupplier probe = cloudPrimaryProbe;
        try { return probe != null && probe.getAsBoolean(); } catch (Throwable ignore) { return false; }
    }

    /** Lifecycle online policy: the cloud is the brain now, so the local brains we run stop pinning RAM —
     *  OUR heavy engine is stopped (never an external one), and the fast warmer's activity clock is cleared so it
     *  stops re-pinging the local fast model. Reversible via VYOM_LIFECYCLE_EVICT=0 (Lifecycle never calls this). */
    void onCloudPrimary() {
        lastFastUseAt = 0;
        Process h;
        synchronized (stopLock) { h = heavyProc; heavyProc = null; }
        if (h != null) {
            heavyWanted = true;   // the watchdog sees this, skips any in-flight restart and resets its own counter
            stop(h, "heavy:8001 (cloud is the brain — parked until offline)");
        }
    }

    /** Lifecycle offline policy: local is the brain again — bring back the heavy engine we parked, exactly as an
     *  offline boot would have launched it. The fast tier is unchanged (lazy/eager warm as before). */
    void onLocalPrimary() {
        if (!running || !Ai.streamHeavy() || !heavyWanted || heavyProc != null) return;
        heavyWanted = false;
        final Powertrain self = this;
        Lifecycle.once("heavy-relaunch", 0, new Runnable() { public void run() { self.ensureHeavy(); } });
    }

    /** The :8001 health probe (the test seam replaces it; default = the Colibri probe, unchanged). */
    private boolean heavyUp() {
        java.util.function.BooleanSupplier h = heavyHealth;
        return h != null ? h.getAsBoolean() : heavy.up();
    }
    /** test seam: replace the :8001 health probe (null restores the real one). */
    void heavyHealthForTest(java.util.function.BooleanSupplier h) { heavyHealth = h; }

    /** test seam: is a parked heavy engine waiting to come back offline? */
    boolean heavyParked() { return heavyWanted; }
    /** test seam: mark the supervisor running without the full boot (bringUp launches real servers). */
    void runningForTest(boolean r) { running = r; }

    /** Mark real use of the Ollama fast tier, so its keep-warm stays active while you're using it (and only then). */
    public static void noteFastUse() { lastFastUseAt = System.currentTimeMillis(); }
    private static long msSinceFastUse() { return System.currentTimeMillis() - lastFastUseAt; }

    /** Pre-warm the local fast tier at boot ONLY when it's the primary brain — NO quality effect, only WHEN it loads.
     *  {@code VYOM_PREWARM_FAST} forces it on (1) or off (0); unset ⇒ mode-aware: eager when offline/local-primary (an
     *  instant first local answer), lazy when the cloud is primary (online) so we never pin ~3.8 GB for an unused
     *  fallback. In AUTO this tracks the live state: online at boot ⇒ lazy, offline ⇒ eager. */
    private static boolean shouldPrewarmFast() {
        String pw = Env.get("VYOM_PREWARM_FAST");
        if (pw != null && !pw.isBlank()) return !pw.trim().equals("0");
        return !cloudPrimaryNow();   // eager when NOT cloud-primary (offline/local); lazy when online
    }

    // ------------------------------------------------------------------ boot

    /** Start and supervise every local engine. Call ONCE from the GUI process at boot. Returns immediately —
     *  the bring-up (which may block for tens of seconds launching servers) runs on a background thread so it
     *  never freezes the caller's UI thread. Never throws. */
    public void startAll() {
        running = true;
        final Powertrain self = this;
        Lifecycle.once("engines-bringup", 0, new Runnable() { public void run() { self.bringUp(); } });
    }

    private void bringUp() {
        // 0. Leave nothing behind (the user's order): stop what an earlier session left running, then start the
        //    guardian that stops everything Vyom runs the moment the app dies — even on force quit / kill -9.
        VyomGuardian.bootSweep();
        VyomGuardian.start();
        // 1. Ollama first — the guaranteed local brain. ensureUp() reclaims our orphan, and (VYOM_OWN_OLLAMA) replaces
        //    an Ollama Vyom didn't start with a fresh one it owns.
        boolean oll = false;
        try { oll = ollama.ensureUp(); } catch (Exception e) { Fault.note("powertrain-ollama", e); }

        // 2. Fast engine on :8000 — launched when configured or when the fine-tuned Vyom MLX model is built;
        //    otherwise the warm Ollama 3B carries the fast tier.
        ensureFast();
        Colibri.startKeepWarm();                       // warms :8000 whenever it's up (harmless no-op when down)

        // 3. Keep the Ollama FAST tier warm so a local "hii" is instant — but ONLY when the :8000 engine is NOT the
        //    live fast tier. When :8000 is up it carries the fast tier (and is lighter, ~1.7 GB), so warming the
        //    Ollama 3B too would pin ~3.5 GB for a fallback that isn't being used. Ollama then stays a cold standby.
        if (oll && !fast.up()) startOllamaFastWarmer();

        // 4. Heavy disk-streamer on :8001 — only when the flag is on (else zero cost, unchanged behaviour).
        //    Online boot (cloud is the brain): park it instead — Lifecycle launches it on the first offline flip.
        if (Ai.streamHeavy()) {
            if (Lifecycle.evictEnabled() && cloudPrimaryNow()) {
                heavyWanted = true;
                System.out.println("POWERTRAIN heavy:8001 parked — cloud is the brain; it launches when you go offline");
            } else ensureHeavy();
            Colibri.startKeepWarmHeavy(Ai.heavyUrl());
        }

        // 5. Watchdog + the boot readiness readout, and the mode watch that applies Lifecycle's online/offline policy.
        startWatchdog();
        Lifecycle.watchMode(new java.util.function.BooleanSupplier() {
            public boolean getAsBoolean() { return cloudPrimaryNow(); } }, envMs("VYOM_POWERTRAIN_WATCHDOG_MS", 10_000));
        doctor();
    }

    /** Stop ONLY the engines we launched ourselves. Ollama is owned + stopped by the caller (VyomUI). Idempotent:
     *  the clean quit and the exit hook may both call it — each process is taken (and nulled) under the lock, so a
     *  second call finds nothing left to stop. */
    public void shutdownAll() {
        running = false;
        Lifecycle.cancel("engine-watchdog");
        Lifecycle.cancel("ollama-fast-prewarm");
        Lifecycle.cancel("ollama-fast-warm");
        Lifecycle.cancel("mode-watch");
        synchronized (stopLock) {
            Process f = fastProc;  fastProc  = null;
            Process h = heavyProc; heavyProc = null;
            stop(f, "fast:8000");
            stop(h, "heavy:8001");
        }
    }

    /** Record the :8000 engine WE launched (null = nothing launched). Crash-safe cleanup = Lifecycle's exit hook. */
    void adoptFast(Process p)  { fastProc = p; remember("fast:8000", p); }
    /** Record the :8001 engine WE launched (null = nothing launched). Crash-safe cleanup = Lifecycle's exit hook. */
    void adoptHeavy(Process p) { heavyProc = p; remember("heavy:8001", p); }

    /** Persist that WE launched {@code p} (OwnedProcesses), so a hard kill of this JVM can't orphan it for good. */
    private static void remember(String name, Process p) {
        if (p == null) return;
        try { OwnedProcesses.record(name, p.toHandle()); } catch (Throwable ignored) {}   // a fake Process has no handle
    }

    /** The engine on this port is already answering: if it is provably the one an earlier Vyom launched (same pid,
     *  start time and executable), take ownership back — wrapped so the existing stop / park / watchdog code manages
     *  it like any engine of ours. A user-started engine has no record and is never touched. */
    private static Process reclaim(String name) {
        java.util.Optional<ProcessHandle> h = OwnedProcesses.recover(name);
        if (h.isEmpty()) return null;
        System.out.println("POWERTRAIN reclaimed " + name + " pid " + h.get().pid()
                + " — launched by an earlier Vyom that was hard-killed; managed again");
        return new HandleProcess(h.get());
    }

    /** A Process view of a reclaimed ProcessHandle (we have no pipes to it; only lifecycle control is needed). */
    static final class HandleProcess extends Process {
        private final ProcessHandle h;
        HandleProcess(ProcessHandle h) { this.h = h; }
        @Override public java.io.OutputStream getOutputStream() { return java.io.OutputStream.nullOutputStream(); }
        @Override public java.io.InputStream getInputStream() { return java.io.InputStream.nullInputStream(); }
        @Override public java.io.InputStream getErrorStream() { return java.io.InputStream.nullInputStream(); }
        @Override public int waitFor() throws InterruptedException {
            try { h.onExit().get(); } catch (java.util.concurrent.ExecutionException e) { /* exited */ }
            return 0;
        }
        @Override public boolean waitFor(long t, TimeUnit u) throws InterruptedException {
            try { h.onExit().get(t, u); return true; }
            catch (java.util.concurrent.TimeoutException e) { return false; }
            catch (java.util.concurrent.ExecutionException e) { return true; }
        }
        @Override public int exitValue() { if (h.isAlive()) throw new IllegalThreadStateException(); return 0; }
        @Override public boolean isAlive() { return h.isAlive(); }
        @Override public void destroy() { h.destroy(); }
        @Override public Process destroyForcibly() { h.destroyForcibly(); return this; }
        @Override public long pid() { return h.pid(); }
        @Override public ProcessHandle toHandle() { return h; }
    }

    /** test seam: is a launched engine still owned? */
    boolean ownsFast()  { return fastProc  != null; }
    boolean ownsHeavy() { return heavyProc != null; }

    // ------------------------------------------------------------------ launch/health per engine

    /** Launch the :8000 fast engine if a command is available and it isn't already answering. */
    private void ensureFast() {
        if (fast.up()) {                                // already running: the user's (left alone) — or OUR orphan
            if (fastProc == null) { Process r = reclaim("fast:8000"); if (r != null) fastProc = r; }
            return;
        }
        String cmd = fastEngineCmd();
        if (cmd == null) return;                        // nothing to launch -> the warm Ollama 3B is the fast tier
        adoptFast(launch(cmd, "runtime/fast-engine.log", "fast:8000"));
        if (fastProc != null && waitUp(fast::up, 40, "fast:8000"))   // a first model load can take ~20-30s
            remember("fast:8000", fastProc);   // re-record once up: a launcher that exec'd into the server changed exe
    }

    /** The fast-engine launch command, OPT-IN via VYOM_FAST_ENGINE_CMD (e.g. an MLX server on :8000). Null when
     *  unset, so the fast tier is the reliable warm Ollama 3B with no extra process to babysit. MLX gave a ~300 ms
     *  edge but proved finicky to relaunch cleanly in the packaged app (a port race across quits), and the real
     *  latency+quality win came from not stuffing a greeting's prompt with situational context — so reliability wins
     *  here and MLX stays a deliberate opt-in for a box that wants it. */
    private String fastEngineCmd() {
        String cmd = Env.get("VYOM_FAST_ENGINE_CMD");
        return (cmd != null && !cmd.isBlank()) ? cmd.trim() : null;
    }

    /** Launch the :8001 heavy streamer if enabled and not already answering. Default command: the bundled colibri.sh. */
    private void ensureHeavy() {
        if (heavyUp()) {                                // already running: the user's (left alone) — or OUR orphan
            if (heavyProc == null) { Process r = reclaim("heavy:8001"); if (r != null) heavyProc = r; }
            return;
        }
        String cmd = Env.get("VYOM_HEAVY_ENGINE_CMD");
        if (cmd == null || cmd.isBlank()) cmd = "env COLI_PORT=8001 ./colibri.sh serve";
        adoptHeavy(launch(cmd, "runtime/heavy-engine.log", "heavy:8001"));
        if (heavyProc != null && waitUp(this::heavyUp, 60, "heavy:8001"))
            remember("heavy:8001", heavyProc);   // re-record once up (colibri.sh execs into the server)
    }

    /** Start a server process from a whitespace-split command, logging its output for post-mortem. Never throws. */
    private Process launch(String cmd, String logRelPath, String label) {
        try {
            java.util.List<String> argv = java.util.Arrays.asList(cmd.trim().split("\\s+"));
            ProcessBuilder pb = new ProcessBuilder(argv);
            pb.directory(new java.io.File(System.getProperty("user.dir")));   // project root, so ./colibri.sh resolves
            java.io.File log = new java.io.File(pb.directory(), logRelPath);
            java.io.File parent = log.getParentFile();
            if (parent != null) parent.mkdirs();
            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(log));
            pb.redirectError(ProcessBuilder.Redirect.appendTo(log));
            System.out.println("POWERTRAIN launching " + label + ": " + cmd + "  (log: " + logRelPath + ")");
            return pb.start();
        } catch (Exception e) {
            System.err.println("POWERTRAIN WARN could not launch " + label + " [" + cmd + "]: " + e.getMessage()
                    + " — this engine will be DOWN; answers degrade to the next tier.");
            Fault.note("powertrain-launch", e);
            return null;
        }
    }

    /** Poll a health check for up to {@code seconds}, returning true once it answers. */
    private boolean waitUp(java.util.function.BooleanSupplier up, int seconds, String label) {
        for (int i = 0; i < seconds * 2; i++) {
            if (up.getAsBoolean()) { System.out.println("POWERTRAIN " + label + " is UP"); return true; }
            sleep(500);
        }
        System.err.println("POWERTRAIN WARN " + label + " did not answer within " + seconds
                + "s — leaving it; the watchdog will keep retrying. Answers degrade to the next tier meanwhile.");
        return false;
    }

    // ------------------------------------------------------------------ Ollama fast-tier keep-warm

    /**
     * Keep the Ollama fast model resident so a local SIMPLE/NORMAL answer never pays a cold load. Pre-warms once at
     * boot, then re-warms on a cadence ONLY while the fast tier was recently used ({@link #msSinceFastUse()}), so it
     * releases the model's RAM on its own once the cloud is carrying every answer. Mirrors {@link Colibri}'s warmer.
     */
    private void startOllamaFastWarmer() {
        final Powertrain self = this;
        Lifecycle.once("ollama-fast-prewarm", 4000, new Runnable() { public void run() { self.fastWarmerBoot(); } });
    }

    /** The warmer's boot step (pre-warm if local is the brain), then its cadence as a Lifecycle duty. */
    private void fastWarmerBoot() {
        final String model = fastOllamaModel();
        if (model == null) return;                  // no fast model installed -> nothing to warm
        // LEAN-ONLINE (the RAM fix): do NOT eagerly pre-warm the local fast tier at boot. When the cloud is the
        // primary brain it answers everything and this 3B is only a FALLBACK — pre-warming pinned ~3.8 GB on the
        // GPU for ~10 min every launch (measured) even online. Instead warm LAZILY: keep it warm only while it is
        // ACTUALLY being used (Ai.noteFastUse, set on a real local turn), so an online session that never falls
        // back never loads it, and the first offline turn loads it naturally (then the warmer keeps it hot).
        // Mode-aware (see shouldPrewarmFast): eager when offline/local-primary, lazy when the cloud is primary.
        if (shouldPrewarmFast()) {
            lastFastUseAt = System.currentTimeMillis();   // treat launch as fresh activity for the first window
            warmOllama(model);
        }
        final long interval = 180_000, idle = 600_000;    // same defaults as Colibri's warmer
        final Powertrain self = this;
        Lifecycle.every("ollama-fast-warm", interval, interval, new Runnable() { public void run() {
            // Lifecycle mode policy: never re-pin the local fast model while the cloud is the brain.
            if (Lifecycle.evictEnabled() && cloudPrimaryNow()) return;
            if (self.running && self.ollama.isUp() && msSinceFastUse() < idle
                    && !holdWarm(OllamaModels.oneHeavyEnabled(), BackgroundGate.busy(), heavyResidentNames())) self.warmOllama(model);
        } });
    }

    /**
     * Should the fast-tier warmer HOLD this tick? (VYOM_OFFLINE_ONE_HEAVY, default ON.) Measured live (docs/latency-
     * baseline.md "Offline RAM diet"): on an offline COMPLEX turn the 3-minute warm tick re-loaded the 3B (~3.75 GB)
     * right after one-heavy had released it — once mid-turn while the 7B planned, and once queued behind the 30B
     * chair, where it would load next to (or evict) the heavy model. So it holds while a user turn is in flight (the
     * turn uses the model it needs; a re-pin only competes) and while a HEAVY local model is resident (its 30 s
     * keep_alive window). The next tick after that re-warms as before. Flag off ⇒ never holds (old behaviour). Pure.
     */
    static boolean holdWarm(boolean oneHeavy, boolean turnBusy, java.util.List<String> residentNames) {
        if (!oneHeavy) return false;
        if (turnBusy) return true;
        if (residentNames != null) for (String n : residentNames) if (FastRouter.isOfflineOnly(n)) return true;
        return false;
    }

    /** The resident model names, fetched only when the hold could depend on them (flag on, no turn in flight). */
    private static java.util.List<String> heavyResidentNames() {
        return (OllamaModels.oneHeavyEnabled() && !BackgroundGate.busy()) ? OllamaModels.residentNames() : java.util.List.of();
    }

    /** Pick the fast Ollama model: VYOM_FAST_OLLAMA_MODEL, else the first installed of the SIMPLE-tier roster. */
    private String fastOllamaModel() {
        String env = Env.get("VYOM_FAST_OLLAMA_MODEL");
        if (env != null && !env.isBlank()) return env.trim();
        java.util.Set<String> have = installedOllamaModels();
        for (String m : new String[]{"vyom-fast-trained:3b", "vyom-fast:3b", "qwen2.5:7b"}) {
            if (have.contains(m)) return m;
        }
        return have.isEmpty() ? null : have.iterator().next();   // nothing preferred but Ollama has something
    }

    /** Names of the models Ollama currently has installed (empty set on any failure). */
    private java.util.Set<String> installedOllamaModels() {
        java.util.Set<String> out = new java.util.HashSet<>();
        try {
            HttpRequest r = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/tags")).timeout(Duration.ofSeconds(3)).GET().build();
            HttpResponse<String> res = http.send(r, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 200) {
                com.google.gson.JsonArray models = com.google.gson.JsonParser.parseString(res.body())
                        .getAsJsonObject().getAsJsonArray("models");
                if (models != null) for (var el : models) {
                    var name = el.getAsJsonObject().get("name");
                    if (name != null && !name.isJsonNull()) out.add(name.getAsString());
                }
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** A tiny 1-token generate that keeps the fast model resident (keep_alive per FastRouter). Best-effort. */
    private void warmOllama(String model) {
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            // A1: with prompt caching on, the ping PRE-FILLS the answer prompt's stable persona+preamble block at the
            // SAME num_ctx the answer path uses — so it never reloads the runner (which wipes the KV cache) and the
            // first real turn ingests only its short volatile tail. A re-ping on a warm cache costs ~50 ms (prefix
            // hit). VYOM_PROMPT_CACHE=0: the old bare "hi" at the Modelfile's default window.
            boolean cache = PromptCache.enabled();
            body.addProperty("prompt", cache ? AskTool.stablePrefix(false) : "hi");
            body.addProperty("stream", false);
            body.addProperty("keep_alive", FastRouter.keepAlive(model, false));   // offline window: stay warm 5m
            com.google.gson.JsonObject opts = new com.google.gson.JsonObject();
            opts.addProperty("num_predict", 1);
            if (cache) { opts.addProperty("temperature", 0); opts.addProperty("num_ctx", FastRouter.numCtx("hi")); }
            body.add("options", opts);
            HttpRequest r = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(Duration.ofSeconds(120))   // a cold load + the ~2k-token prefix pre-fill on battery
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
                    .build();
            http.send(r, HttpResponse.BodyHandlers.discarding());
        } catch (Exception ignored) {}
    }

    // ------------------------------------------------------------------ watchdog

    /**
     * Re-check the engines we launched and restart any that stopped answering, with bounded backoff so a truly
     * broken engine logs and gives up instead of spin-restarting. Only supervises engines WE started (a
     * user-started or unconfigured engine is left entirely alone).
     */
    private void startWatchdog() {
        long interval = envMs("VYOM_POWERTRAIN_WATCHDOG_MS", 10_000);
        fastFails = 0; heavyFails = 0;
        final Powertrain self = this;
        Lifecycle.every("engine-watchdog", interval, interval, new Runnable() { public void run() { self.watchdogPass(); } });
    }

    /** One watchdog pass (a Lifecycle duty, every VYOM_POWERTRAIN_WATCHDOG_MS). */
    void watchdogPass() {
        final int MAX_FAILS = 5;                     // after this many consecutive restart attempts, stop trying
        if (!running) return;
        // Fast :8000 — only if we launched it (fastProc != null) and it has since died.
        if (fastProc != null && !fast.up() && fastFails < MAX_FAILS) {
            fastFails++;
            System.err.println("POWERTRAIN WARN fast:8000 not answering — restart attempt " + fastFails + "/" + MAX_FAILS);
            stop(fastProc, "fast:8000"); fastProc = null;
            sleep(backoffMs(fastFails));
            ensureFast();
            if (fast.up()) fastFails = 0;
        } else if (fastProc != null && fast.up()) {
            fastFails = 0;                        // healthy again -> reset the counter
        }
        // Heavy :8001 — same, gated on the flag. The online flip (Lifecycle's mode-watch, another thread) may park the
        // engine while this pass's probe is in flight: that DOWN is the flip's doing, not a crash, so never restart.
        if (heavyWanted) heavyFails = 0;          // parked: a fresh restart budget for when it returns offline
        if (Ai.streamHeavy() && heavyProc != null && !heavyUp() && heavyFails < MAX_FAILS) {
            if (heavyOffDuty()) return;           // parked (or about to be) while the probe ran — leave it parked
            heavyFails++;
            System.err.println("POWERTRAIN WARN heavy:8001 not answering — restart attempt " + heavyFails + "/" + MAX_FAILS);
            Process dead;
            synchronized (stopLock) { dead = heavyProc; heavyProc = null; }   // take it once (the flip may race us)
            stop(dead, "heavy:8001");
            sleep(backoffMs(heavyFails));
            if (heavyOffDuty()) return;           // the flip landed during the backoff
            ensureHeavy();
            if (heavyOffDuty()) { parkHeavy(); return; }   // the flip landed mid-launch: hand it to the parked state
            if (heavyUp()) heavyFails = 0;
        } else if (heavyProc != null && heavyUp()) {
            heavyFails = 0;
        }
    }

    /** The heavy engine must not be (re)started now: it is parked, or the cloud is the brain under the mode policy. */
    private boolean heavyOffDuty() { return heavyWanted || (Lifecycle.evictEnabled() && cloudPrimaryNow()); }

    /** Stop a heavy engine the watchdog just relaunched after the online flip already ran, and park it (as the flip
     *  would have) so it returns offline. */
    private void parkHeavy() {
        Process h;
        synchronized (stopLock) { h = heavyProc; heavyProc = null; }
        if (h != null) { heavyWanted = true; stop(h, "heavy:8001 (cloud is the brain — parked until offline)"); }
    }

    /** Exponential-ish backoff before a restart: 1s, 2s, 4s, 8s, capped at 30s. */
    private static long backoffMs(int fails) { return Math.min(30_000L, 1000L * (1L << Math.min(fails - 1, 5))); }

    // ------------------------------------------------------------------ doctor / readiness

    /** Log a one-line readiness table for every engine — the boot-time dyno readout. Safe to call any time. */
    public void doctor() {
        boolean o = false; try { o = ollama.isUp(); } catch (Exception ignored) {}
        String fastLine  = fast.up()  ? "UP"   : (fastProc  != null ? "DOWN (launched, not answering)"
                : (fastEngineCmd() == null ? "not launched (Ollama 3B is the fast tier)" : "DOWN"));
        String heavyLine = !Ai.streamHeavy() ? "off (VYOM_STREAM_HEAVY unset)"
                : (heavyUp() ? "UP" : (heavyProc != null ? "DOWN (launched, not answering)" : "DOWN"));
        String warm = fastOllamaModelSafe();
        System.out.println("POWERTRAIN doctor:"
                + "\n  ollama :11434   " + (o ? "UP" : "DOWN")
                + "\n  fast   :8000    " + fastLine
                + "\n  heavy  :8001    " + heavyLine
                + "\n  fast-warm model " + (warm == null ? "(none installed)" : warm));
    }

    private String fastOllamaModelSafe() { try { return fastOllamaModel(); } catch (Exception e) { return null; } }

    // ------------------------------------------------------------------ tiny helpers

    private void stop(Process p, String label) {
        if (p == null) return;
        stopTree(p, 3000);
        // stopped by us → no longer ours to reclaim (label starts with the ledger name: "fast:8000" / "heavy:8001 …")
        OwnedProcesses.forget(label.startsWith("fast") ? "fast:8000" : label.startsWith("heavy") ? "heavy:8001" : label);
        System.out.println("POWERTRAIN stopped " + label);
    }

    /**
     * Stop a launched engine AND everything it spawned, bounded by one shared {@code graceMs} deadline. Needed because
     * the launched process is rarely the one holding the model: {@code colibri.sh} execs into {@code coli serve}
     * (Python), which Popen's the C engine; a first run also has {@code make}/cc children. SIGTERM to the root alone
     * orphans that engine whenever Python dies before its own cleanup runs (a SIGTERM during model load, before its
     * handler is installed, or our SIGKILL landing mid-teardown) — and an orphan keeps its RAM and port (:8000/:8001),
     * which also breaks a watchdog restart. So: snapshot the tree FIRST (once the root dies its children re-parent to
     * launchd and are no longer its descendants), SIGTERM root + tree together, wait until the deadline, then
     * SIGKILL every survivor (re-scanning live members for anything spawned after the snapshot). Never throws.
     */
    static void stopTree(Process p, long graceMs) {
        if (p == null) return;
        java.util.LinkedHashSet<ProcessHandle> tree = new java.util.LinkedHashSet<>();
        try { p.descendants().forEach(tree::add); } catch (Exception ignored) {}
        try { p.destroy(); } catch (Exception ignored) {}
        for (ProcessHandle h : tree) { try { h.destroy(); } catch (Exception ignored) {} }
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(graceMs);
        try {
            p.waitFor(Math.max(0, graceMs), TimeUnit.MILLISECONDS);
            for (ProcessHandle h : tree) {
                long left = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
                if (left <= 0) break;
                try { h.onExit().get(left, TimeUnit.MILLISECONDS); } catch (java.util.concurrent.TimeoutException te) { break; }
            }
        } catch (InterruptedException ie) { Thread.currentThread().interrupt(); }
        catch (Exception ignored) {}
        // late spawns: anything a still-live member started after the snapshot
        java.util.List<ProcessHandle> late = new java.util.ArrayList<>();
        for (ProcessHandle h : tree) { try { if (h.isAlive()) h.descendants().forEach(late::add); } catch (Exception ignored) {} }
        try { if (p.isAlive()) p.descendants().forEach(late::add); } catch (Exception ignored) {}
        tree.addAll(late);
        try { if (p.isAlive()) p.destroyForcibly(); } catch (Exception ignored) {}
        for (ProcessHandle h : tree) { try { if (h.isAlive()) h.destroyForcibly(); } catch (Exception ignored) {} }
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static long envMs(String k, long def) {
        String v = Env.get(k); if (v == null || v.isBlank()) return def;
        try { return Long.parseLong(v.trim()); } catch (Exception e) { return def; }
    }
}
