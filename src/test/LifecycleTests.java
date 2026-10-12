import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Lifecycle — the ONE owner of every resource's WHEN. Pins: idle release (busy-safe, own window), shutdown order + only
 * what is ours, a replaced registration never orphans the old owner, named duties, the edge-triggered mode policy
 * (idempotent, reversible), the Powertrain heavy-engine online/offline policy (ours only, never external), the
 * OllamaModels online release (ours only, embeddings kept) and the read-only readout.
 * No lambdas (TestRunner invokes no-arg synthetic methods); every helper takes a parameter.
 */
public class LifecycleTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static java.util.function.BooleanSupplier bool(final boolean v) {
        return new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return v; } };
    }
    static java.util.function.BooleanSupplier flag(final java.util.concurrent.atomic.AtomicBoolean b) {
        return new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return b.get(); } };
    }
    static Runnable count(final AtomicInteger n) { return new Runnable() { public void run() { n.incrementAndGet(); } }; }
    static Runnable record(final List<String> log, final String name) {
        return new Runnable() { public void run() { log.add(name); } };
    }
    static java.util.function.LongSupplier at(final AtomicLong t) {
        return new java.util.function.LongSupplier() { public long getAsLong() { return t.get(); } };
    }
    static boolean waitFor(java.util.function.BooleanSupplier cond, long ms) {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            if (cond.getAsBoolean()) return true;
            try { Thread.sleep(20); } catch (InterruptedException e) { return false; }
        }
        return cond.getAsBoolean();
    }

    /** Point every Ollama call at a dead private port so a test can never touch the SHARED ollama's models. */
    static String isolateOllama(String deadUrl) {
        String prev = System.getProperty("VYOM_OLLAMA_URL");
        System.setProperty("VYOM_OLLAMA_URL", deadUrl);
        return prev;
    }
    static void restoreOllama(String prev) {
        if (prev == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", prev);
    }

    /** A fake engine process that counts stops. */
    static class FakeProc extends Process {
        final AtomicInteger destroys = new AtomicInteger();
        volatile boolean alive = true;
        @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
        @Override public InputStream getInputStream() { return InputStream.nullInputStream(); }
        @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        @Override public int waitFor() { return 0; }
        @Override public boolean waitFor(long t, TimeUnit u) { return !alive; }
        @Override public int exitValue() { if (alive) throw new IllegalThreadStateException(); return 143; }
        @Override public boolean isAlive() { return alive; }
        @Override public void destroy() { destroys.incrementAndGet(); alive = false; }
        @Override public Process destroyForcibly() { destroys.incrementAndGet(); alive = false; return this; }
    }

    // ---------------------------------------------------------------- idle release

    public static void idle_tick_releases_only_idle_not_busy_resources() {
        Lifecycle.resetForTest();
        AtomicInteger reapedIdle = new AtomicInteger(), reapedBusy = new AtomicInteger(), reapedFresh = new AtomicInteger(),
                      reapedDown = new AtomicInteger();
        AtomicLong old = new AtomicLong(System.currentTimeMillis() - 10_000), fresh = new AtomicLong(System.currentTimeMillis());
        Lifecycle.resource("t.idle", Lifecycle.Kind.VOICE, "p").up(bool(true)).idle(1_000, at(old), null, count(reapedIdle)).register();
        Lifecycle.resource("t.busy", Lifecycle.Kind.VOICE, "p").up(bool(true)).idle(1_000, at(old), bool(true), count(reapedBusy)).register();
        Lifecycle.resource("t.fresh", Lifecycle.Kind.VOICE, "p").up(bool(true)).idle(60_000, at(fresh), null, count(reapedFresh)).register();
        Lifecycle.resource("t.down", Lifecycle.Kind.VOICE, "p").up(bool(false)).idle(1_000, at(old), null, count(reapedDown)).register();
        List<String> released = Lifecycle.tick();
        check("lifecycle idle: a resource idle past its window is released", reapedIdle.get() == 1 && released.contains("t.idle"));
        check("lifecycle idle: never released while busy (e.g. audio playing)", reapedBusy.get() == 0);
        check("lifecycle idle: not released inside its own window", reapedFresh.get() == 0);
        check("lifecycle idle: a resource that is already down is left alone", reapedDown.get() == 0);
        check("lifecycle idle: registering an idle resource starts the ONE reap tick", Lifecycle.scheduled("idle-reap"));
        Lifecycle.resetForTest();
    }

    // ---------------------------------------------------------------- exit

    public static void shutdown_runs_in_kind_order_and_only_ours() {
        Lifecycle.resetForTest();
        List<String> order = Collections.synchronizedList(new ArrayList<>());
        Lifecycle.resource("t.proc", Lifecycle.Kind.PROCESS, "p").ours(bool(true)).stop(record(order, "PROCESS")).register();
        Lifecycle.resource("t.engine", Lifecycle.Kind.ENGINE, "p").ours(bool(true)).stop(record(order, "ENGINE")).register();
        Lifecycle.atExit("t.flush", Lifecycle.Kind.DATA, record(order, "DATA"));
        Lifecycle.resource("t.mind", Lifecycle.Kind.MIND, "p").ours(bool(true)).stop(record(order, "MIND")).register();
        Lifecycle.resource("t.external", Lifecycle.Kind.SERVER, "p").up(bool(true)).ours(bool(false))
            .stop(record(order, "EXTERNAL")).register();
        Lifecycle.shutdownAll();
        check("lifecycle exit: stops in order mind → data → engines → processes (" + order + ")",
                order.equals(List.of("MIND", "DATA", "ENGINE", "PROCESS")));
        check("lifecycle exit: something NOT started by us is never stopped", !order.contains("EXTERNAL"));
        check("lifecycle exit: Lifecycle.stop refuses an external resource", !Lifecycle.stop("t.external"));
        Lifecycle.resetForTest();
    }

    public static void replaced_registration_never_orphans_the_first_owner() {
        Lifecycle.resetForTest();
        AtomicInteger first = new AtomicInteger(), second = new AtomicInteger();
        Lifecycle.resource("t.same", Lifecycle.Kind.ENGINE, "p").ours(bool(true)).stop(count(first)).register();
        Lifecycle.resource("t.same", Lifecycle.Kind.ENGINE, "p").ours(bool(true)).stop(count(second)).register();
        Lifecycle.shutdownAll();
        check("lifecycle exit: a second registration under the same name keeps the first (still-owned) one stoppable",
                first.get() == 1 && second.get() == 1);
        Lifecycle.resetForTest();
    }

    // ---------------------------------------------------------------- duties

    public static void duties_run_replace_and_cancel_by_name() throws Exception {
        Lifecycle.resetForTest();
        final AtomicInteger a = new AtomicInteger(), b = new AtomicInteger();
        Lifecycle.every("t.duty", 0, 20, count(a));
        check("lifecycle duty: a named duty runs on its cadence", waitFor(new java.util.function.BooleanSupplier() {
            public boolean getAsBoolean() { return a.get() >= 3; } }, 3000));
        Lifecycle.every("t.duty", 0, 20, count(b));           // same name -> replaces, never doubles
        int aNow = a.get();
        Thread.sleep(150);
        check("lifecycle duty: re-registering a name replaces the old duty", a.get() <= aNow + 1 && b.get() >= 2);
        Lifecycle.cancel("t.duty");
        int bNow = b.get();
        Thread.sleep(150);
        check("lifecycle duty: cancel stops it", b.get() <= bNow + 1 && !Lifecycle.scheduled("t.duty"));
        final AtomicInteger boom = new AtomicInteger();
        Lifecycle.every("t.throws", 0, 20, new Runnable() { public void run() { boom.incrementAndGet(); throw new IllegalStateException("x"); } });
        check("lifecycle duty: a throwing duty keeps running (fault noted, never killed)",
                waitFor(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return boom.get() >= 3; } }, 3000));
        Lifecycle.resetForTest();
        check("lifecycle duty: shutdown/reset cancels every duty", !Lifecycle.scheduled("t.throws"));
    }

    // ---------------------------------------------------------------- mode policy

    public static void mode_policy_is_edge_triggered_and_idempotent() {
        Lifecycle.resetForTest();
        AtomicInteger cloud = new AtomicInteger(), local = new AtomicInteger();
        Lifecycle.resource("t.brain", Lifecycle.Kind.ENGINE, "p").onCloudPrimary(count(cloud)).onLocalPrimary(count(local)).register();
        Lifecycle.observeMode(false);
        check("lifecycle mode: an offline boot applies nothing (today's eager pre-warm owns it)", cloud.get() == 0 && local.get() == 0);
        Lifecycle.observeMode(true);
        check("lifecycle mode: offline→online runs the online policy once", cloud.get() == 1);
        Lifecycle.observeMode(true); Lifecycle.observeMode(true);
        check("lifecycle mode: staying online is a no-op (idempotent)", cloud.get() == 1);
        Lifecycle.observeMode(false);
        check("lifecycle mode: online→offline runs the offline policy once", local.get() == 1 && cloud.get() == 1);

        Lifecycle.resetForTest();
        AtomicInteger boot = new AtomicInteger();
        Lifecycle.resource("t.brain2", Lifecycle.Kind.ENGINE, "p").onCloudPrimary(count(boot)).register();
        Lifecycle.observeMode(true);
        check("lifecycle mode: an ONLINE boot applies the online policy on the first observation", boot.get() == 1);
        Lifecycle.resetForTest();
    }

    public static void mode_policy_flag_off_restores_old_behaviour() {
        Lifecycle.resetForTest();
        System.setProperty("VYOM_LIFECYCLE_EVICT", "0");
        try {
            AtomicInteger cloud = new AtomicInteger(), local = new AtomicInteger();
            Lifecycle.resource("t.brain", Lifecycle.Kind.ENGINE, "p").onCloudPrimary(count(cloud)).onLocalPrimary(count(local)).register();
            Lifecycle.observeMode(false); Lifecycle.observeMode(true); Lifecycle.observeMode(false);
            check("lifecycle mode: VYOM_LIFECYCLE_EVICT=0 -> no mode policy ever runs", cloud.get() == 0 && local.get() == 0);
            check("lifecycle mode: the readout says the policies are OFF", Lifecycle.report().contains("VYOM_LIFECYCLE_EVICT=0"));
        } finally { System.clearProperty("VYOM_LIFECYCLE_EVICT"); Lifecycle.resetForTest(); }
        check("lifecycle mode: policies default ON", Lifecycle.evictEnabled());
    }

    // ---------------------------------------------------------------- mode-flip hysteresis (watchMode only)

    /** A scripted mode signal: sample i returns script[i] (the last value repeats once the script is used up). */
    static java.util.function.BooleanSupplier scripted(final boolean[] script, final AtomicInteger i) {
        return new java.util.function.BooleanSupplier() { public boolean getAsBoolean() {
            int n = i.getAndIncrement();
            return script[Math.min(n, script.length - 1)];
        } };
    }

    /** Run the real watchMode duty over {@code script}; returns {online-policy runs, offline-policy runs, sample index of
     *  the first offline-policy run (-1 if none)}. */
    static int[] runWatch(boolean[] script) {
        Lifecycle.resetForTest();
        final AtomicInteger online = new AtomicInteger(), offline = new AtomicInteger(), firstOffAt = new AtomicInteger(-1);
        final AtomicInteger sample = new AtomicInteger();
        Lifecycle.resource("t.heavy", Lifecycle.Kind.ENGINE, "p")
            .onCloudPrimary(count(online))
            .onLocalPrimary(new Runnable() { public void run() {
                offline.incrementAndGet(); firstOffAt.compareAndSet(-1, sample.get() - 1); } })
            .register();
        Lifecycle.watchMode(scripted(script, sample), 10);
        final int need = script.length + 2;
        waitFor(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return sample.get() >= need; } }, 5000);
        Lifecycle.cancel("mode-watch");
        int[] r = { online.get(), offline.get(), firstOffAt.get() };
        Lifecycle.resetForTest();
        return r;
    }

    static final boolean[] FLAKY = { true, true, false, true, true, false, true, true, false, true, true };

    public static void watch_mode_ignores_single_sample_blips() {
        int[] r = runWatch(FLAKY);
        check("debounce: a flaky net (3 single-sample offline blips) never relaunches the heavy engine (offline runs="
                + r[1] + ", online runs=" + r[0] + ")", r[1] == 0 && r[0] == 1);
    }

    public static void watch_mode_acts_on_a_real_flip_after_two_observations() {
        int[] r = runWatch(new boolean[] { true, true, false, false, false, false });
        check("debounce: a real online→offline flip acts exactly once, on its 2nd consecutive sighting (sample "
                + r[2] + ")", r[1] == 1 && r[2] == 3 && r[0] == 1);
        int[] boot = runWatch(new boolean[] { true, true, true });
        check("debounce: the first (boot) observation is still immediate", boot[0] == 1 && boot[1] == 0);
    }

    public static void watch_mode_debounce_flag_off_acts_every_sample() {
        System.setProperty("VYOM_LIFECYCLE_DEBOUNCE", "0");
        try {
            int[] r = runWatch(FLAKY);
            check("debounce: VYOM_LIFECYCLE_DEBOUNCE=0 restores per-sample flips (offline runs=" + r[1] + ")",
                    r[1] == 3 && r[0] == 4);
            check("debounce: the readout says the debounce is OFF", Lifecycle.report().contains("VYOM_LIFECYCLE_DEBOUNCE=0"));
        } finally { System.clearProperty("VYOM_LIFECYCLE_DEBOUNCE"); }
    }

    public static void observe_mode_stays_immediate() {
        Lifecycle.resetForTest();
        AtomicInteger local = new AtomicInteger();
        Lifecycle.resource("t.imm", Lifecycle.Kind.ENGINE, "p").onLocalPrimary(count(local)).register();
        Lifecycle.observeMode(true); Lifecycle.observeMode(false);
        check("debounce: observeMode itself is NOT debounced (one call = one flip)", local.get() == 1);
        Lifecycle.resetForTest();
    }

    // ---------------------------------------------------------------- Powertrain heavy engine (FIX 2)

    public static void heavy_engine_we_launched_is_released_when_online() throws Exception {
        Lifecycle.resetForTest();
        String prevOllama = isolateOllama("http://127.0.0.1:9");
        Powertrain pt = new Powertrain(new OllamaManager());
        // a real launcher with a child (the colibri.sh -> engine shape), adopted as OUR heavy engine
        Process launcher = new ProcessBuilder("sh", "-c", "sleep 300 & wait").start();
        List<ProcessHandle> kids = new ArrayList<>();
        for (int i = 0; i < 50 && kids.isEmpty(); i++) { kids = launcher.descendants().toList(); Thread.sleep(50); }
        pt.adoptHeavy(launcher);
        // an engine somebody ELSE started on the side — never ours, must survive
        Process external = new ProcessBuilder("sleep", "300").start();
        try {
            Lifecycle.observeMode(false);
            check("heavy policy: offline — our heavy engine keeps running", launcher.isAlive() && pt.ownsHeavy());
            Lifecycle.observeMode(true);
            boolean dead = launcher.waitFor(5, TimeUnit.SECONDS);
            boolean kidsDead = true;
            for (ProcessHandle k : kids) { k.onExit().get(3, TimeUnit.SECONDS); kidsDead &= !k.isAlive(); }
            check("heavy policy: offline→online stops the heavy engine WE launched (and its child)", dead && kidsDead && !kids.isEmpty());
            check("heavy policy: it is parked (comes back offline), no longer owned", pt.heavyParked() && !pt.ownsHeavy());
            check("heavy policy: an externally-started engine is untouched by the flip", external.isAlive());
            Lifecycle.observeMode(true);
            check("heavy policy: a repeated online observation is a no-op", external.isAlive() && !pt.ownsHeavy());
        } finally {
            external.destroyForcibly(); launcher.destroyForcibly();
            for (ProcessHandle k : kids) k.destroyForcibly();
            pt.shutdownAll(); Lifecycle.resetForTest(); restoreOllama(prevOllama);
        }
    }

    public static void heavy_stop_on_online_is_exactly_once() {
        Lifecycle.resetForTest();
        String prevOllama = isolateOllama("http://127.0.0.1:9");
        Powertrain pt = new Powertrain(new OllamaManager());
        FakeProc heavy = new FakeProc();
        pt.adoptHeavy(heavy);
        Lifecycle.observeMode(false); Lifecycle.observeMode(true); Lifecycle.observeMode(true);
        pt.shutdownAll();
        Lifecycle.shutdownAll();
        check("heavy policy: online flip + quit + exit = stopped exactly once (destroys=" + heavy.destroys.get() + ")",
                heavy.destroys.get() == 1);
        Lifecycle.resetForTest(); restoreOllama(prevOllama);
    }

    public static void heavy_engine_returns_when_offline_again() {
        Lifecycle.resetForTest();
        String prevOllama = isolateOllama("http://127.0.0.1:9");
        System.setProperty("VYOM_STREAM_HEAVY", "1");
        System.setProperty("VYOM_HEAVY_ENGINE_CMD", "sleep 300");
        System.setProperty("VYOM_COLIBRI_HEAVY_URL", "http://127.0.0.1:9");   // discard port: never answers
        final Powertrain pt = new Powertrain(new OllamaManager());
        try {
            pt.runningForTest(true);
            pt.adoptHeavy(new FakeProc());
            Lifecycle.observeMode(false); Lifecycle.observeMode(true);
            check("heavy policy: parked while online", pt.heavyParked() && !pt.ownsHeavy());
            Lifecycle.observeMode(false);
            boolean back = waitFor(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return pt.ownsHeavy(); } }, 5000);
            check("heavy policy: online→offline relaunches the parked heavy engine", back && !pt.heavyParked());
        } finally {
            pt.shutdownAll();
            System.clearProperty("VYOM_STREAM_HEAVY"); System.clearProperty("VYOM_HEAVY_ENGINE_CMD");
            System.clearProperty("VYOM_COLIBRI_HEAVY_URL");
            Lifecycle.resetForTest(); restoreOllama(prevOllama);
        }
        check("heavy policy: cleanup — the relaunched engine was stopped", !pt.ownsHeavy());
    }

    /** A heavy health probe for the race: the FIRST call (the watchdog's) signals it is in flight, blocks until the
     *  online flip has run, then reports DOWN; the next call (ensureHeavy's "already up?") is DOWN too; later calls
     *  (waitUp) report UP so an unfixed relaunch returns promptly instead of waiting 60s. */
    static java.util.function.BooleanSupplier blockingHeavyProbe(final java.util.concurrent.CountDownLatch inFlight,
                                                                  final java.util.concurrent.CountDownLatch flipped,
                                                                  final AtomicInteger calls) {
        return new java.util.function.BooleanSupplier() { public boolean getAsBoolean() {
            int n = calls.incrementAndGet();
            if (n == 1) {
                inFlight.countDown();
                try { flipped.await(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                return false;
            }
            return n > 2;
        } };
    }

    public static void heavy_watchdog_never_relaunches_after_an_online_flip_mid_probe() throws Exception {
        Lifecycle.resetForTest();
        String prevOllama = isolateOllama("http://127.0.0.1:9");
        java.util.function.BooleanSupplier prevProbe = Powertrain.cloudPrimaryProbe();
        System.setProperty("VYOM_STREAM_HEAVY", "1");
        System.setProperty("VYOM_HEAVY_ENGINE_CMD", "sleep 300");
        final java.util.concurrent.atomic.AtomicBoolean cloud = new java.util.concurrent.atomic.AtomicBoolean(false);
        Powertrain.setCloudPrimaryProbe(flag(cloud));
        final Powertrain pt = new Powertrain(new OllamaManager());
        java.util.concurrent.CountDownLatch inFlight = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch flipped = new java.util.concurrent.CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        FakeProc ours = new FakeProc();
        try {
            pt.runningForTest(true);
            pt.adoptHeavy(ours);
            pt.heavyHealthForTest(blockingHeavyProbe(inFlight, flipped, calls));
            Lifecycle.observeMode(false);
            // the watchdog duty thread: reads heavyProc != null, then its probe blocks mid-flight
            Thread wd = new Thread(new Runnable() { public void run() { pt.watchdogPass(); } }, "test-watchdog");
            wd.start();
            boolean probing = inFlight.await(5, TimeUnit.SECONDS);
            // the mode-watch thread meanwhile: the cloud becomes the brain → online policy parks OUR heavy engine
            cloud.set(true);
            Lifecycle.observeMode(true);
            flipped.countDown();
            wd.join(15_000);
            check("heavy race: the watchdog probe was in flight when the online flip ran", probing && ours.destroys.get() == 1);
            check("heavy race: the watchdog does NOT relaunch :8001 while online (owns=" + pt.ownsHeavy() + ")",
                    !pt.ownsHeavy() && !wd.isAlive());
            check("heavy race: the engine stays parked, so it returns when offline", pt.heavyParked());
        } finally {
            pt.heavyHealthForTest(null);
            pt.shutdownAll();
            Powertrain.setCloudPrimaryProbe(prevProbe);
            System.clearProperty("VYOM_STREAM_HEAVY"); System.clearProperty("VYOM_HEAVY_ENGINE_CMD");
            Lifecycle.resetForTest(); restoreOllama(prevOllama);
        }
    }

    public static void heavy_engine_untouched_when_flag_off() {
        Lifecycle.resetForTest();
        String prevOllama = isolateOllama("http://127.0.0.1:9");
        System.setProperty("VYOM_LIFECYCLE_EVICT", "0");
        Powertrain pt = new Powertrain(new OllamaManager());
        FakeProc heavy = new FakeProc();
        try {
            pt.adoptHeavy(heavy);
            Lifecycle.observeMode(false); Lifecycle.observeMode(true);
            check("heavy policy: VYOM_LIFECYCLE_EVICT=0 -> heavy keeps running online (old behaviour)",
                    heavy.destroys.get() == 0 && pt.ownsHeavy());
        } finally { System.clearProperty("VYOM_LIFECYCLE_EVICT"); pt.shutdownAll(); Lifecycle.resetForTest(); restoreOllama(prevOllama); }
    }

    // ---------------------------------------------------------------- OllamaModels (FIX 2, models)

    /** A fake Ollama: /api/ps lists three models; /api/generate records each body. */
    static com.sun.net.httpserver.HttpServer fakeOllama(final List<String> generates) throws Exception {
        return fakeOllama(generates, new String[] { "t-mine:3b", "t-embed-text:latest", "t-theirs:7b" });
    }

    /** A fake Ollama whose /api/ps lists exactly {@code resident} (names as Ollama reports them). */
    static com.sun.net.httpserver.HttpServer fakeOllama(final List<String> generates, final String[] resident) throws Exception {
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final String exp = java.time.OffsetDateTime.now().plusMinutes(5).toString();
        srv.createContext("/api/ps", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                StringBuilder js = new StringBuilder("{\"models\":[");
                for (int i = 0; i < resident.length; i++) {
                    if (i > 0) js.append(',');
                    js.append("{\"name\":\"").append(resident[i]).append("\",\"expires_at\":\"").append(exp)
                      .append("\",\"size_vram\":").append(1000000000L * (i + 1)).append('}');
                }
                byte[] b = js.append("]}").toString().getBytes();
                ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
            }
        });
        srv.createContext("/api/generate", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                generates.add(new String(ex.getRequestBody().readAllBytes()));
                byte[] b = "{}".getBytes();
                ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
            }
        });
        srv.start();
        return srv;
    }

    public static void online_flip_unloads_only_our_non_embedding_models() throws Exception {
        Lifecycle.resetForTest();
        OllamaModels.forgetForTest();
        List<String> gens = Collections.synchronizedList(new ArrayList<>());
        com.sun.net.httpserver.HttpServer srv = fakeOllama(gens);
        String prev = System.getProperty("VYOM_OLLAMA_URL");
        System.setProperty("VYOM_OLLAMA_URL", "http://127.0.0.1:" + srv.getAddress().getPort());
        try {
            FastRouter.keepAlive("t-mine:3b", false);              // the chokepoint every local call passes through
            OllamaModels.noteOurs("t-embed-text:latest");
            new OllamaManager();                                    // registers ollama + ollama-models
            check("models: a model asked for via FastRouter.keepAlive is recorded as ours", OllamaModels.isOurs("t-mine:3b"));
            Lifecycle.observeMode(false); Lifecycle.observeMode(true);
            String all = String.join("\n", gens);
            check("models: offline→online unloads OUR chat model with keep_alive 0 (" + gens.size() + " calls)",
                    all.contains("\"t-mine:3b\"") && all.contains("\"keep_alive\":0"));
            check("models: embeddings stay resident (semantic memory works online)", !all.contains("t-embed-text"));
            check("models: a model somebody else loaded is never touched", !all.contains("t-theirs"));
            String r = Lifecycle.report();
            check("models: the readout shows each model, whose it is and its keep_alive left",
                    r.contains("t-mine:3b (mine") && r.contains("t-theirs:7b (not mine") && r.contains("left"));
        } finally {
            if (prev == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", prev);
            srv.stop(0); OllamaModels.forgetForTest(); Lifecycle.resetForTest();
        }
    }

    public static void untagged_model_names_match_ollamas_latest_tag() throws Exception {
        Lifecycle.resetForTest();
        OllamaModels.forgetForTest();
        List<String> gens = Collections.synchronizedList(new ArrayList<>());
        // Ollama reports an untagged pull as "<name>:latest"; a tagged one stays as asked.
        com.sun.net.httpserver.HttpServer srv = fakeOllama(gens, new String[] { "t-plain:latest", "t-tagged:3b", "t-other:latest" });
        String prev = System.getProperty("VYOM_OLLAMA_URL");
        System.setProperty("VYOM_OLLAMA_URL", "http://127.0.0.1:" + srv.getAddress().getPort());
        try {
            OllamaModels.noteOurs("t-plain");            // requested untagged, as Ai/FastRouter may name it
            OllamaModels.noteOurs("t-tagged:3b");
            check("models: an untagged request matches Ollama's \"<name>:latest\"", OllamaModels.isOurs("t-plain:latest"));
            check("models: and the untagged name still matches itself", OllamaModels.isOurs("t-plain"));
            check("models: a different tag is NOT ours (t-tagged:7b)", !OllamaModels.isOurs("t-tagged:7b"));
            new OllamaManager();
            Lifecycle.observeMode(false); Lifecycle.observeMode(true);
            String all = String.join("\n", gens);
            check("models: offline→online releases the untagged-requested model (" + gens.size() + " calls)",
                    all.contains("\"t-plain:latest\"") && all.contains("\"t-tagged:3b\""));
            check("models: a :latest model somebody else loaded is still never touched", !all.contains("t-other"));
        } finally {
            if (prev == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", prev);
            srv.stop(0); OllamaModels.forgetForTest(); Lifecycle.resetForTest();
        }
    }

    // ---------------------------------------------------------------- voice.stt idle window

    public static void ear_idle_ms_zero_really_disables_idle_release() {
        check("ear idle: VYOM_EAR_IDLE_MS=0 -> 0 (disabled), not the 120s default", VaaniDaemon.idleMs("0") == 0);
        check("ear idle: unset -> 120s default", VaaniDaemon.idleMs(null) == 120_000 && VaaniDaemon.idleMs(" ") == 120_000);
        check("ear idle: an explicit window is kept", VaaniDaemon.idleMs("5000") == 5000);
        check("ear idle: negative / garbage -> the default", VaaniDaemon.idleMs("-3") == 120_000 && VaaniDaemon.idleMs("x") == 120_000);
        // and Lifecycle never reaps a resource whose window is 0, however long it has been idle
        Lifecycle.resetForTest();
        AtomicInteger reaps = new AtomicInteger();
        Lifecycle.resource("t.ear0", Lifecycle.Kind.VOICE, "p").up(bool(true)).ours(bool(true))
                .idle(VaaniDaemon.idleMs("0"), at(new AtomicLong(0)), null, count(reaps)).register();
        List<String> released = Lifecycle.tick();
        check("ear idle: a 0 window is never idle-released by the tick", released.isEmpty() && reaps.get() == 0);
        Lifecycle.resetForTest();
    }

    // ---------------------------------------------------------------- control of lazily-registered owners

    /** Child JVM: a FRESH session where nothing has loaded GoldenEye yet (so it has not registered). Uses stop(), which
     *  is harmless here (nothing of ours runs), then reports whether the name resolved. */
    public static final class LazyControlChild {
        public static void main(String[] args) {
            boolean before = Lifecycle.get("golden-eye") != null;
            Lifecycle.stop("golden-eye");                 // what Servers ▸ Stop/Restart Golden Eye calls first
            boolean after = Lifecycle.get("golden-eye") != null;
            System.out.println("LAZY before=" + before + " after=" + after);
        }
    }

    /** Run {@link LazyControlChild} in a fresh JVM and return its LAZY line (null on failure). */
    static String runLazyChild(String cls) {
        try {
            ProcessBuilder pb = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                    System.getProperty("java.class.path"), cls);
            pb.redirectErrorStream(true);
            TestRunner.childEnv(pb);
            Process p = pb.start();
            String out = new String(p.getInputStream().readAllBytes());
            p.waitFor(30, TimeUnit.SECONDS);
            for (String line : out.split("\n")) if (line.startsWith("LAZY ")) return line.trim();
            return null;
        } catch (Exception e) { return null; }
    }

    public static void menu_control_reaches_owners_that_register_lazily() {
        String r = runLazyChild("LifecycleTests$LazyControlChild");
        check("lifecycle control: in a fresh session golden-eye is not registered yet (" + r + ")",
                r != null && r.contains("before=false"));
        check("lifecycle control: Start/Stop/Restart by name still reaches it — the lazy owner registers on demand (" + r + ")",
                r != null && r.contains("after=true"));
    }

    // ---------------------------------------------------------------- readout (FIX 3)

    public static void report_lists_every_resource_read_only() {
        Lifecycle.resetForTest();
        AtomicInteger stops = new AtomicInteger();
        Lifecycle.resource("t.parent", Lifecycle.Kind.SERVER, "always up").up(bool(true)).ours(bool(true)).stop(count(stops)).register();
        Lifecycle.resource("t.child", Lifecycle.Kind.MODEL, "online: released").up(bool(false)).under("t.parent").register();
        Lifecycle.resource("t.ext", Lifecycle.Kind.PROCESS, "p").up(bool(true)).ours(bool(false)).register();
        String r = Lifecycle.report();
        check("readout: shows name, UP, started-by-me and policy", r.contains("t.parent  UP · started by me · policy: always up"));
        check("readout: a child is listed under its parent", r.contains("    └ t.child  down"));
        check("readout: an external resource is labelled as not started by me", r.contains("t.ext  UP · not started by me"));
        check("readout: says whether the mode policies are on", r.contains("mode policies ON"));
        check("readout: shows the machine's memory pressure + power", r.contains("machine: memory pressure "));
        check("readout: is read-only (stopped nothing)", stops.get() == 0);
        Lifecycle.resetForTest();
    }
}
