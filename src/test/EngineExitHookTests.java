import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Crash-safe engine shutdown, now owned by {@link Lifecycle}'s ONE exit hook: a Vyom-STARTED local engine (ollama
 * serve, fast :8000, heavy :8001) is stopped on JVM exit even when VyomUI's clean-quit handler never ran (crash /
 * uncaught exception / external SIGTERM), while an externally-started engine is never touched and a double shutdown
 * (clean quit + hook) is a safe no-op. The managers no longer register hooks of their own.
 *
 * <p>Deterministic unit pins on {@link OllamaManager} + {@link Powertrain} through the center, then an END-TO-END proof
 * in a child JVM (real Runtime hooks, real SIGTERM, real uncaught exception) that the adopted process dies with the JVM —
 * and that it survives when the hook is disabled or the process was never ours. No lambdas here (TestRunner invokes
 * no-arg synthetic methods), and every helper takes a parameter for the same reason.
 */
public class EngineExitHookTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** A fake engine process that counts how many times it was asked to stop. */
    static class CountingProcess extends Process {
        final AtomicInteger destroys = new AtomicInteger();
        volatile boolean alive = true;
        @Override public OutputStream getOutputStream() { return OutputStream.nullOutputStream(); }
        @Override public InputStream getInputStream() { return InputStream.nullInputStream(); }
        @Override public InputStream getErrorStream() { return InputStream.nullInputStream(); }
        @Override public int waitFor() { return 0; }
        @Override public boolean waitFor(long t, TimeUnit u) {   // a live process really blocks for the timeout
            if (alive) { try { Thread.sleep(u.toMillis(t)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }
            return !alive;
        }
        @Override public int exitValue() { if (alive) throw new IllegalThreadStateException(); return 143; }
        @Override public boolean isAlive() { return alive; }
        @Override public void destroy() { destroys.incrementAndGet(); alive = false; }
        @Override public Process destroyForcibly() { destroys.incrementAndGet(); alive = false; return this; }
    }

    private static Process sleeper(int secs) {
        try { return new ProcessBuilder("sleep", String.valueOf(secs)).start(); }
        catch (Exception e) { throw new RuntimeException(e); }
    }

    // ---------------------------------------------------------------- (a) ONE hook for the whole app

    public static void lifecycle_owns_the_single_exit_hook() {
        OllamaManager m = new OllamaManager();
        Powertrain pt = new Powertrain(m);
        Thread hook = Lifecycle.exitHook();
        check("exit-hook: registering ollama + engines installs Lifecycle's hook", hook != null);
        boolean wasRegistered = Runtime.getRuntime().removeShutdownHook(hook);
        boolean twice = Runtime.getRuntime().removeShutdownHook(hook);
        Runtime.getRuntime().addShutdownHook(hook);    // put it back — it guards the rest of the run
        check("exit-hook: the hook is really registered with the JVM Runtime, exactly once", wasRegistered && !twice);
        new OllamaManager(); new Powertrain(new OllamaManager());
        check("exit-hook: more managers re-use the SAME single hook (never one per manager)", Lifecycle.exitHook() == hook);

        OllamaManager latest = new OllamaManager();   // the name "ollama" now points at the newest manager
        Process p1 = sleeper(60);
        latest.adopt(p1);
        check("exit-hook: a Vyom-started ollama is ours to Lifecycle", latest.startedByUs());
        Lifecycle.stop("ollama");
        check("exit-hook: Lifecycle.stop(\"ollama\") stopped the real process we started", waitDead(p1));
        pt.shutdownAll();
    }

    // ---------------------------------------------------------------- (b) idempotent shutdown

    public static void ollama_shutdown_is_idempotent() {
        OllamaManager m = new OllamaManager();
        CountingProcess fake = new CountingProcess();
        m.adopt(fake);
        Runnable hookStop = Lifecycle.get("ollama").stop;   // exactly what the exit hook runs for ollama
        boolean threw = false;
        try {
            m.shutdown();      // the clean-quit path
            m.shutdown();      // a second explicit call
            hookStop.run();    // then the JVM exit hook fires too
        } catch (Throwable t) { threw = true; }
        check("exit-hook: clean quit + hook = stopped EXACTLY once (destroys=" + fake.destroys.get() + ")",
                fake.destroys.get() == 1);
        check("exit-hook: double/triple shutdown throws nothing", !threw);
        check("exit-hook: after shutdown we no longer claim ownership", !m.startedByUs());
        check("exit-hook: Lifecycle refuses to stop what is no longer ours", !Lifecycle.stop("ollama"));
    }

    public static void ollama_concurrent_quit_and_hook_stop_once() throws Exception {
        final OllamaManager m = new OllamaManager();
        CountingProcess fake = new CountingProcess();
        m.adopt(fake);
        Runnable r = new Runnable() { public void run() { m.shutdown(); } };
        Thread a = new Thread(r), b = new Thread(r), c = new Thread(Lifecycle.get("ollama").stop);
        a.start(); b.start(); c.start();
        a.join(5000); b.join(5000); c.join(5000);
        check("exit-hook: racing quit/hook threads stop the engine exactly once, no deadlock (destroys="
                + fake.destroys.get() + ")", fake.destroys.get() == 1 && !a.isAlive() && !b.isAlive() && !c.isAlive());
    }

    public static void ollama_shutdown_is_bounded_when_engine_ignores_sigterm() {
        OllamaManager m = new OllamaManager();
        // a process that ignores SIGTERM: destroy() is a no-op, only destroyForcibly() ends it
        CountingProcess stubborn = new CountingProcess() {
            @Override public void destroy() { destroys.incrementAndGet(); }
        };
        m.adopt(stubborn);
        long t0 = System.nanoTime();
        m.shutdown();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        check("exit-hook: a SIGTERM-ignoring engine is force-killed, shutdown bounded (" + ms + "ms)",
                !stubborn.isAlive() && ms >= 2900 && ms < 4000);
    }

    // ---------------------------------------------------------------- (c) externally-started ollama: never touched

    public static void ollama_external_server_is_never_adopted_or_touched() throws Exception {
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.createContext("/api/tags", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                byte[] b = "{\"models\":[]}".getBytes();
                ex.sendResponseHeaders(200, b.length);
                ex.getResponseBody().write(b);
                ex.close();
            }
        });
        srv.start();
        String prev = System.getProperty("VYOM_OLLAMA_URL");
        System.setProperty("VYOM_OLLAMA_URL", "http://127.0.0.1:" + srv.getAddress().getPort());
        try {
            OllamaManager m = new OllamaManager();
            boolean up = m.ensureUp();
            check("exit-hook: an already-running (external) ollama is reported up", up);
            check("exit-hook: an external ollama is NOT adopted (started==null)", !m.startedByUs());
            check("exit-hook: Lifecycle will not stop an external ollama", !Lifecycle.stop("ollama"));
            boolean threw = false;
            try { m.shutdown(); m.shutdown(); } catch (Throwable t) { threw = true; }
            check("exit-hook: shutdown with started==null is a silent no-op", !threw);
            check("exit-hook: the external ollama is still serving after shutdown()", m.isUp());
        } finally {
            if (prev == null) System.clearProperty("VYOM_OLLAMA_URL"); else System.setProperty("VYOM_OLLAMA_URL", prev);
            srv.stop(0);
        }
    }

    // ---------------------------------------------------------------- reversible flag

    public static void flag_off_hook_skips_engines_but_clean_quit_still_works() {
        Lifecycle.resetForTest();
        System.setProperty("VYOM_ENGINE_SHUTDOWN_HOOK", "0");
        try {
            OllamaManager m = new OllamaManager();
            CountingProcess fake = new CountingProcess();
            m.adopt(fake);
            Powertrain pt = new Powertrain(new OllamaManager());
            CountingProcess f2 = new CountingProcess();
            pt.adoptFast(f2);
            final java.util.concurrent.atomic.AtomicInteger voice = new java.util.concurrent.atomic.AtomicInteger();
            Lifecycle.atExit("test-voice", Lifecycle.Kind.VOICE, new Runnable() { public void run() { voice.incrementAndGet(); } });

            Lifecycle.shutdownAll(true);                 // what the JVM hook runs
            check("exit-hook: VYOM_ENGINE_SHUTDOWN_HOOK=0 -> the hook leaves ollama alone", fake.destroys.get() == 0);
            check("exit-hook: VYOM_ENGINE_SHUTDOWN_HOOK=0 -> the hook leaves the fast engine alone", f2.destroys.get() == 0);
            check("exit-hook: VYOM_ENGINE_SHUTDOWN_HOOK=0 -> non-engine cleanup (voice) still runs in the hook", voice.get() == 1);

            Lifecycle.shutdownAll();                     // the clean quit
            check("exit-hook: flag off -> the clean quit still stops ollama", fake.destroys.get() == 1);
            check("exit-hook: flag off -> the clean quit still stops the fast engine", f2.destroys.get() == 1);
        } finally {
            System.clearProperty("VYOM_ENGINE_SHUTDOWN_HOOK");
            Lifecycle.resetForTest();
        }
        check("exit-hook: flag defaults ON", OllamaManager.exitHookEnabled());
    }

    // ---------------------------------------------------------------- Powertrain (fast / heavy)

    public static void powertrain_stops_each_engine_exactly_once() {
        Powertrain pt = new Powertrain(new OllamaManager());
        pt.adoptFast(null);                          // launch() failed / nothing configured -> nothing of ours
        check("exit-hook: Powertrain with nothing launched owns nothing", !pt.ownsFast() && !pt.ownsHeavy());
        check("exit-hook: Lifecycle won't 'stop' engines it doesn't own", !Lifecycle.stop("engines"));

        CountingProcess fast = new CountingProcess(), heavy = new CountingProcess();
        pt.adoptFast(fast);
        pt.adoptHeavy(heavy);
        Runnable hookStop = Lifecycle.get("engines").stop;
        boolean threw = false;
        try { pt.shutdownAll(); pt.shutdownAll(); hookStop.run(); } catch (Throwable t) { threw = true; }
        check("exit-hook: shutdownAll + hook stop fast exactly once (destroys=" + fast.destroys.get() + ")",
                fast.destroys.get() == 1);
        check("exit-hook: shutdownAll + hook stop heavy exactly once (destroys=" + heavy.destroys.get() + ")",
                heavy.destroys.get() == 1);
        check("exit-hook: Powertrain double shutdown throws nothing, owns nothing after",
                !threw && !pt.ownsFast() && !pt.ownsHeavy());
    }

    // ---------------------------------------------------------------- process TREE (colibri.sh -> coli -> engine)

    /** Start {@code sh -c script} and wait until it has at least {@code n} descendants; returns them (pids). */
    private static java.util.List<ProcessHandle> treeOf(Process p, int n) {
        java.util.List<ProcessHandle> d = new java.util.ArrayList<>();
        for (int i = 0; i < 50; i++) {
            d = new java.util.ArrayList<>(p.descendants().toList());
            if (d.size() >= n) break;
            try { Thread.sleep(100); } catch (InterruptedException e) { break; }
        }
        return d;
    }

    private static boolean allDead(java.util.List<ProcessHandle> hs) {
        for (int i = 0; i < 30; i++) {
            boolean any = false;
            for (ProcessHandle h : hs) if (h.isAlive()) any = true;
            if (!any) return true;
            try { Thread.sleep(100); } catch (InterruptedException e) { return false; }
        }
        return false;
    }

    private static void killAll(java.util.List<ProcessHandle> hs) { for (ProcessHandle h : hs) h.destroyForcibly(); }

    public static void tree_root_only_stop_would_orphan_children() throws Exception {
        // control: proves the tree tests are meaningful — the OLD root-only SIGTERM leaves the child engine running
        Process p = new ProcessBuilder("sh", "-c", "sleep 300 & wait").start();
        java.util.List<ProcessHandle> kids = treeOf(p, 1);
        p.destroy(); p.waitFor(3, TimeUnit.SECONDS);
        Thread.sleep(300);
        boolean orphaned = !kids.isEmpty() && kids.get(0).isAlive();
        check("exit-hook tree (control): a root-only SIGTERM orphans the child engine", orphaned);
        killAll(kids);
    }

    public static void tree_shutdown_stops_children_and_grandchildren() throws Exception {
        Powertrain pt = new Powertrain(new OllamaManager());
        // launcher -> {child sleep, child sh -> grandchild sleep}: the colibri.sh -> coli -> engine shape
        Process launcher = new ProcessBuilder("sh", "-c", "sleep 300 & sh -c 'sleep 300 & wait' & wait").start();
        java.util.List<ProcessHandle> tree = treeOf(launcher, 3);
        pt.adoptHeavy(launcher);
        check("exit-hook tree: the launched engine has a real child+grandchild tree (" + tree.size() + " descendants)", tree.size() >= 3);
        long t0 = System.nanoTime();
        pt.shutdownAll();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        boolean dead = allDead(tree) && !launcher.isAlive();
        check("exit-hook tree: shutdownAll stops the launcher AND every child/grandchild (" + ms + "ms)", dead);
        if (!dead) killAll(tree);
    }

    public static void tree_sigterm_ignoring_tree_is_force_killed_within_the_bound() throws Exception {
        // trap "" TERM is inherited by the children, so the whole tree ignores SIGTERM: only the SIGKILL sweep ends it
        Process launcher = new ProcessBuilder("sh", "-c", "trap '' TERM; sleep 300 & sleep 300 & wait").start();
        java.util.List<ProcessHandle> tree = treeOf(launcher, 2);
        long t0 = System.nanoTime();
        Powertrain.stopTree(launcher, 3000);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        boolean dead = allDead(tree) && !launcher.isAlive();
        check("exit-hook tree: a SIGTERM-ignoring tree is SIGKILLed after ONE shared 3s deadline (" + ms + "ms, "
                + tree.size() + " kids)", dead && tree.size() >= 2 && ms >= 2900 && ms < 4000);
        if (!dead) killAll(tree);
    }

    // ---------------------------------------------------------------- END-TO-END in a child JVM

    /** Child JVM: start a `sleep 300` "engine", print its pid, then exit the way {@code args[0]} says. */
    public static final class Child {
        public static void main(String[] args) throws Exception {
            String mode = args[0];
            if (mode.equals("powertrain-tree")) {            // a launcher whose CHILD is the real engine (colibri.sh shape)
                Process launcher = new ProcessBuilder("sh", "-c", "sleep 300 & wait").start();
                new Powertrain(new OllamaManager()).adoptHeavy(launcher);
                long kid = -1;
                for (int i = 0; i < 50 && kid < 0; i++) {
                    java.util.Optional<ProcessHandle> c = launcher.descendants().findFirst();
                    if (c.isPresent()) kid = c.get().pid(); else Thread.sleep(100);
                }
                System.out.println("PID " + kid);
                System.out.flush();
                Thread.sleep(120_000);
                return;
            }
            Process engine = new ProcessBuilder("sleep", "300").start();
            if (mode.startsWith("ollama")) new OllamaManager().adopt(engine);       // WE started it
            else if (mode.startsWith("powertrain")) new Powertrain(new OllamaManager()).adoptFast(engine);
            else new Powertrain(new OllamaManager());   // "external": the managers + hook exist, but the engine is not ours
            System.out.println("PID " + engine.pid());
            System.out.flush();
            if (mode.endsWith("-crash")) throw new IllegalStateException("simulated crash (uncaught)");
            Thread.sleep(120_000);                      // wait to be SIGTERMed
        }
    }

    /** Run a child in {@code mode}, end it (SIGTERM, or let it crash), return whether its engine survived. */
    private static Boolean engineSurvives(String mode, String hookFlag) {
        Process child = null;
        long pid = -1;
        try {
            String java = System.getProperty("java.home") + "/bin/java";
            ProcessBuilder pb = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                    "EngineExitHookTests$Child", mode);
            pb.environment().put("VYOM_ENGINE_SHUTDOWN_HOOK", hookFlag);
            String led = System.getProperty("VYOM_OWNED_LEDGER");   // keep the child's record out of the real workspace
            if (led != null) pb.environment().put("VYOM_OWNED_LEDGER", led + ".child");
            pb.redirectErrorStream(true);
            child = pb.start();
            BufferedReader out = new BufferedReader(new InputStreamReader(child.getInputStream()));
            String line;
            while ((line = out.readLine()) != null) { if (line.startsWith("PID ")) { pid = Long.parseLong(line.substring(4).trim()); break; } }
            if (pid < 0) return null;
            if (!mode.endsWith("-crash")) child.destroy();           // SIGTERM the JVM (not -9)
            if (!child.waitFor(15, TimeUnit.SECONDS)) { child.destroyForcibly(); return null; }
            java.util.Optional<ProcessHandle> h = ProcessHandle.of(pid);
            for (int i = 0; i < 40 && h.isPresent() && h.get().isAlive(); i++) Thread.sleep(100);
            return h.isPresent() && h.get().isAlive();
        } catch (Exception e) {
            return null;
        } finally {
            if (child != null && child.isAlive()) child.destroyForcibly();
            if (pid > 0) { java.util.Optional<ProcessHandle> h = ProcessHandle.of(pid); if (h.isPresent()) h.get().destroyForcibly(); }
        }
    }

    public static void e2e_sigterm_and_crash_stop_only_our_engine() {
        Boolean a = engineSurvives("ollama", "1");
        check("exit-hook E2E: SIGTERM to the JVM stops the Vyom-started ollama (survived=" + a + ")", Boolean.FALSE.equals(a));
        Boolean b = engineSurvives("ollama-crash", "1");
        check("exit-hook E2E: an uncaught-exception crash stops the Vyom-started ollama (survived=" + b + ")", Boolean.FALSE.equals(b));
        Boolean c = engineSurvives("powertrain", "1");
        check("exit-hook E2E: SIGTERM to the JVM stops the Vyom-launched fast engine (survived=" + c + ")", Boolean.FALSE.equals(c));
        Boolean t = engineSurvives("powertrain-tree", "1");
        check("exit-hook E2E: SIGTERM to the JVM also stops the launched engine's CHILD (survived=" + t + ")", Boolean.FALSE.equals(t));
        Boolean d = engineSurvives("external", "1");
        check("exit-hook E2E: an engine Vyom did NOT start survives the JVM's SIGTERM (survived=" + d + ")", Boolean.TRUE.equals(d));
        Boolean e = engineSurvives("ollama", "0");
        check("exit-hook E2E: VYOM_ENGINE_SHUTDOWN_HOOK=0 restores the old behaviour (orphan survives, survived=" + e + ")",
                Boolean.TRUE.equals(e));
    }

    private static boolean waitDead(Process p) {
        try { return p.waitFor(5, TimeUnit.SECONDS); } catch (InterruptedException e) { return false; }
    }
}
