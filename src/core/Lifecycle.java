import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Lifecycle — the ONE owner of every resource Vyom runs (the app's launchd). Before this, lifecycle was scattered:
 * eleven separate JVM shutdown hooks, five private reaper/warmer/watchdog threads, and a quit path in VyomUI that
 * called six cleanups by hand. Nothing could answer "what is running, who started it, and when does it go away?".
 *
 * <p>The split is the macOS one: <b>Lifecycle decides WHEN, each subsystem keeps its proven HOW.</b> A subsystem
 * registers a {@link Resource} carrying its own start / stop / isUp / startedByUs / idle-release code (unchanged),
 * and the center owns every timing decision:
 * <ul>
 *   <li><b>exit</b> — ONE JVM shutdown hook + the explicit {@link #shutdownAll()} the GUI calls before Chromium's
 *       {@code Runtime.halt(0)} (which skips every hook). Resources stop in {@link Kind} order: thinking stops, data is
 *       flushed, then engines / servers / voice / processes go. Only what WE started is ever stopped.</li>
 *   <li><b>idle</b> — one reap tick releases any resource idle past its own window (the old per-subsystem reapers'
 *       windows, unchanged), never while it reports busy; the subsystem re-checks under its own lock.</li>
 *   <li><b>duties</b> — keep-warm pings, the engine watchdog and heartbeats run as named {@link #every} duties on one
 *       scheduler instead of private sleep-loops (fixed delay, so a slow duty never overlaps itself).</li>
 *   <li><b>mode</b> — {@link #observeMode}: on offline→online (cloud-primary) every resource's online policy runs
 *       (stop OUR heavy engine, unload OUR local models — embeddings stay), on online→offline its offline policy.
 *       {@code VYOM_LIFECYCLE_EVICT=0} turns the mode policies off (pre-Lifecycle WHEN, byte-identical). The watcher
 *       debounces flips (2 consecutive observations; {@code VYOM_LIFECYCLE_DEBOUNCE=0} turns that off).</li>
 *   <li><b>readout</b> — {@link #report()} backs the "lifecycle" command: name, up, ours, policy, idle/keep-alive.</li>
 * </ul>
 * Deferred by design: reacting to real memory pressure ({@code kern.memorystatus_vm_pressure_level}) would plug into
 * {@link #tick()} — the one place idle decisions are made.
 */
public final class Lifecycle {
    private Lifecycle() {}

    /** Shutdown order = ordinal: thinking stops first, then data is flushed, then the heavy processes go. */
    public enum Kind { MIND, DATA, ENGINE, MODEL, SERVER, VOICE, PROCESS }

    /** One managed resource. The subsystem supplies HOW (all optional); Lifecycle decides WHEN. */
    public static final class Resource {
        final String name; final Kind kind; final String policy;
        BooleanSupplier up = FALSE, ours = FALSE, busy = FALSE;
        Supplier<String> detail;
        Runnable start, stop, reap, onCloud, onLocal;
        long idleMs;                  // <=0: never idle-released by the center
        LongSupplier lastUse;         // epoch ms of last REAL use (warming never counts)
        String parent;                // shown indented under its parent in the readout

        Resource(String name, Kind kind, String policy) { this.name = name; this.kind = kind; this.policy = policy; }

        public Resource up(BooleanSupplier s)         { up = s; return this; }
        /** true only while WE started the thing — an externally-started process is never stopped. */
        public Resource ours(BooleanSupplier s)       { ours = s; return this; }
        public Resource detail(Supplier<String> s)    { detail = s; return this; }
        public Resource start(Runnable r)             { start = r; return this; }
        public Resource stop(Runnable r)              { stop = r; return this; }
        /** Release after {@code ms} without real use; {@code reap} must re-check idleness under its own lock. */
        public Resource idle(long ms, LongSupplier last, BooleanSupplier isBusy, Runnable reap) {
            idleMs = ms; lastUse = last; busy = isBusy == null ? FALSE : isBusy; this.reap = reap; return this;
        }
        /** What to do when the CLOUD becomes the primary brain (offline→online). */
        public Resource onCloudPrimary(Runnable r)    { onCloud = r; return this; }
        /** What to do when LOCAL becomes the primary brain again (online→offline). */
        public Resource onLocalPrimary(Runnable r)    { onLocal = r; return this; }
        public Resource under(String parentName)      { parent = parentName; return this; }
        /** Register (or replace) this resource. Returns it. */
        public Resource register()                    { return Lifecycle.register(this); }
    }

    private static final BooleanSupplier FALSE = new BooleanSupplier() { public boolean getAsBoolean() { return false; } };
    private static final BooleanSupplier TRUE  = new BooleanSupplier() { public boolean getAsBoolean() { return true; } };

    private static final Map<String, Resource> REG = new LinkedHashMap<>();   // guarded by REG
    private static final AtomicInteger retired = new AtomicInteger();
    private static final Object stopLock = new Object();                      // serialises shutdownAll (quit vs hook)
    private static final AtomicBoolean hookInstalled = new AtomicBoolean();
    private static volatile Thread exitHook;

    // ---------------------------------------------------------------- registration

    /** Start describing a resource. Finish with {@link Resource#register()}. */
    public static Resource resource(String name, Kind kind, String policy) { return new Resource(name, kind, policy); }

    /** A plain exit task (flush a file, stop a headless mind): always ours, runs once per {@link #shutdownAll()}. */
    public static Resource atExit(String name, Kind kind, Runnable task) {
        return resource(name, kind, "runs at exit").up(TRUE).ours(TRUE).stop(task).register();
    }

    static Resource register(Resource r) {
        synchronized (REG) {
            Resource old = REG.get(r.name);
            // A second instance under the same name (tests, a recreated subsystem) must never orphan what the FIRST
            // one started: if the old one still owns something, keep it under a retired name so exit still stops it.
            if (old != null && old != r && safe(old.ours))
                REG.put(old.name + "#retired-" + retired.incrementAndGet(), old);
            REG.put(r.name, r);
        }
        installExitHook();
        if (r.idleMs > 0) ensureTick();
        return r;
    }

    /** Remove a resource from the registry (does NOT stop it). */
    public static void unregister(String name) { synchronized (REG) { REG.remove(name); } }

    static List<Resource> snapshot() { synchronized (REG) { return new ArrayList<>(REG.values()); } }
    static Resource get(String name) { synchronized (REG) { return REG.get(name); } }

    // ---------------------------------------------------------------- explicit control (menus, restart)

    /** Resolve a name for explicit control. Some owners register only when their class first loads (GoldenEye, Ocr,
     *  McpClient, Chromium, VaaniAec), so in a fresh session a menu's start/stop would otherwise find nothing and
     *  silently do nothing: an unknown name loads those owners (which only REGISTERS them) and is looked up again. */
    static Resource resolve(String name) {
        Resource r = get(name);
        if (r != null) return r;
        registerLazyOwners();
        return get(name);
    }

    /** Start a registered resource by name. Returns false if unknown or it has no start. Never throws. */
    public static boolean start(String name) {
        Resource r = resolve(name);
        if (r == null || r.start == null) return false;
        run("start " + name, r.start);
        return true;
    }

    /** Stop a registered resource by name — only if WE started it. Returns false if unknown/not ours. */
    public static boolean stop(String name) {
        Resource r = resolve(name);
        if (r == null || r.stop == null || !safe(r.ours)) return false;
        run("stop " + name, r.stop);
        return true;
    }

    /** Stop (if ours) then start. */
    public static boolean restart(String name) { stop(name); return start(name); }

    // ---------------------------------------------------------------- exit

    /** Stop everything WE started, in {@link Kind} order. Safe to call twice (quit + hook): each subsystem's stop is
     *  idempotent and the calls are serialised. Also cancels every duty. Never throws. */
    public static void shutdownAll() { shutdownAll(false); }

    static void shutdownAll(boolean fromHook) {
        synchronized (stopLock) {
            cancelAllDuties();
            boolean engines = !fromHook || engineHookEnabled();
            List<Resource> all = snapshot();
            all.sort(Comparator.comparingInt(r -> r.kind.ordinal()));
            for (Resource r : all) {
                if (r.stop == null || !safe(r.ours)) continue;
                // VYOM_ENGINE_SHUTDOWN_HOOK=0 keeps its old meaning: the crash hook leaves engines + servers alone
                // (clean quit still stops them).
                if (!engines && (r.kind == Kind.ENGINE || r.kind == Kind.SERVER)) continue;
                run("exit " + r.name, r.stop);
            }
        }
    }

    /** Crash-safe engine cleanup is ON unless VYOM_ENGINE_SHUTDOWN_HOOK is 0/false/off/no. */
    static boolean engineHookEnabled() { return flagOn("VYOM_ENGINE_SHUTDOWN_HOOK"); }

    /** ONE JVM hook for the whole app, installed the first time anything registers. */
    private static void installExitHook() {
        if (!hookInstalled.compareAndSet(false, true)) return;
        Thread t = new Thread(new Runnable() { public void run() { shutdownAll(true); } }, "vyom-lifecycle-exit");
        try { Runtime.getRuntime().addShutdownHook(t); exitHook = t; }
        catch (IllegalStateException alreadyExiting) { /* JVM already shutting down */ }
    }

    /** test seam: the single registered exit hook (null if never installed). */
    static Thread exitHook() { return exitHook; }

    // ---------------------------------------------------------------- duties (the one scheduler)

    private static volatile ScheduledThreadPoolExecutor sched;
    private static final Map<String, ScheduledFuture<?>> DUTIES = new ConcurrentHashMap<>();
    private static final Map<String, String> DUTY_INFO = new ConcurrentHashMap<>();

    private static ScheduledThreadPoolExecutor sched() {
        ScheduledThreadPoolExecutor s = sched;
        if (s != null) return s;
        synchronized (DUTIES) {
            if (sched == null) {
                AtomicInteger n = new AtomicInteger();
                // Generous core size: a duty may block on a cold model load (warm pings, a watchdog restart), and one
                // blocked duty must never starve the reap tick or the mode observer.
                ScheduledThreadPoolExecutor x = new ScheduledThreadPoolExecutor(8, rr -> {
                    Thread t = new Thread(rr, "vyom-lifecycle-" + n.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                });
                x.setRemoveOnCancelPolicy(true);
                sched = x;
            }
            return sched;
        }
    }

    /** Run {@code body} after {@code firstDelayMs}, then {@code periodMs} after each run finishes (a sleep-loop's
     *  exact timing, never overlapping itself). Re-registering a name replaces the previous duty. */
    public static void every(String name, long firstDelayMs, long periodMs, Runnable body) {
        cancel(name);
        Runnable guarded = guard(name, body);
        DUTIES.put(name, sched().scheduleWithFixedDelay(guarded, Math.max(0, firstDelayMs), Math.max(1, periodMs),
                TimeUnit.MILLISECONDS));
        DUTY_INFO.put(name, "every " + human(periodMs));
    }

    /** Run {@code body} once after {@code delayMs}. Re-registering a name replaces it. */
    public static void once(String name, long delayMs, Runnable body) {
        cancel(name);
        DUTIES.put(name, sched().schedule(guard(name, body), Math.max(0, delayMs), TimeUnit.MILLISECONDS));
        DUTY_INFO.put(name, "once");
    }

    /** Cancel a duty by name (no-op if absent). */
    public static void cancel(String name) {
        ScheduledFuture<?> f = DUTIES.remove(name);
        DUTY_INFO.remove(name);
        if (f != null) f.cancel(false);
    }

    /** Is a duty currently scheduled? */
    public static boolean scheduled(String name) { ScheduledFuture<?> f = DUTIES.get(name); return f != null && !f.isDone(); }

    private static void cancelAllDuties() { for (String n : new ArrayList<>(DUTIES.keySet())) cancel(n); tickOn.set(false); }

    private static Runnable guard(String name, Runnable body) {
        return new Runnable() { public void run() {
            try { body.run(); } catch (Throwable t) { Fault.note("lifecycle-duty-" + name, t); }   // a throw must not kill the duty
        } };
    }

    // ---------------------------------------------------------------- idle (the one reap tick)

    private static final AtomicBoolean tickOn = new AtomicBoolean();
    static long tickMs() { return Math.max(1_000, Env.l("VYOM_LIFECYCLE_TICK_MS", 5_000)); }

    private static void ensureTick() {
        if (tickOn.compareAndSet(false, true))
            every("idle-reap", tickMs(), tickMs(), new Runnable() { public void run() { tick(); } });
    }

    /** One idle pass: release any resource idle past its window and not busy. The subsystem's reap re-checks
     *  under its own lock, so an in-flight use is never cut. Returns the names released (test seam). */
    static List<String> tick() {
        List<String> released = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Resource r : snapshot()) {
            if (r.idleMs <= 0 || r.reap == null || r.lastUse == null) continue;
            if (!safe(r.up) || safe(r.busy)) continue;
            long last;
            try { last = r.lastUse.getAsLong(); } catch (Throwable t) { continue; }
            if (now - last > r.idleMs) { run("reap " + r.name, r.reap); released.add(r.name); }
        }
        return released;
    }

    // ---------------------------------------------------------------- mode (offline <-> online)

    private static Boolean lastCloudPrimary;   // null until the first observation; guarded by modeLock
    private static final Object modeLock = new Object();
    private static volatile String lastTransition = "none yet";

    /** The mode policies are ON unless VYOM_LIFECYCLE_EVICT is 0/false/off/no. */
    public static boolean evictEnabled() { return flagOn("VYOM_LIFECYCLE_EVICT"); }

    /** Mode-flip hysteresis in {@link #watchMode} is ON unless VYOM_LIFECYCLE_DEBOUNCE is 0/false/off/no. */
    static boolean debounceEnabled() { return flagOn("VYOM_LIFECYCLE_DEBOUNCE"); }

    /** A flip seen once by the watcher, waiting for its confirming second observation (null = none). */
    private static volatile Boolean pendingFlip;

    /**
     * Watch the brain mode on a duty: every {@code periodMs} read {@code cloudPrimary} and apply any transition.
     * Hysteresis: a flip AWAY from the established mode acts only when seen on 2 consecutive observations, so a
     * flaky network that blips for one sample never parks + relaunches the heavy engine (a 60s cold start) each time;
     * a real flip lands one period later. The first observation (boot) is immediate. {@link #observeMode} itself stays
     * immediate. {@code VYOM_LIFECYCLE_DEBOUNCE=0} acts on every observation (the pre-debounce behaviour).
     */
    public static void watchMode(BooleanSupplier cloudPrimary, long periodMs) {
        pendingFlip = null;
        every("mode-watch", periodMs, periodMs, new Runnable() { public void run() {
            boolean cp;
            try { cp = cloudPrimary.getAsBoolean(); } catch (Throwable t) { return; }   // unknown -> no transition
            Boolean cur = mode();
            if (!debounceEnabled() || cur == null || cur == cp) { pendingFlip = null; observeMode(cp); return; }
            if (Boolean.valueOf(cp).equals(pendingFlip)) { pendingFlip = null; observeMode(cp); }   // confirmed
            else pendingFlip = cp;                                                                  // first sighting
        } });
    }

    /**
     * Edge-triggered mode handler. The FIRST observation applies the online policy if we start cloud-primary (an
     * online boot never keeps a local brain resident for nothing); after that only a real flip acts. Idempotent:
     * repeating the same mode does nothing. Returns a one-line description of what happened (test seam / log).
     */
    public static String observeMode(boolean cloudPrimary) {
        synchronized (modeLock) {
            Boolean prev = lastCloudPrimary;
            lastCloudPrimary = cloudPrimary;
            if (prev != null && prev == cloudPrimary) return "";
            if (prev == null && !cloudPrimary) return "";            // offline boot: today's eager pre-warm handles it
            String edge = (prev == null ? "start" : (prev ? "online" : "offline")) + "→" + (cloudPrimary ? "online" : "offline");
            if (!evictEnabled()) { lastTransition = edge + " (VYOM_LIFECYCLE_EVICT=0: no action)"; return lastTransition; }
            List<String> acted = new ArrayList<>();
            for (Resource r : snapshot()) {
                Runnable p = cloudPrimary ? r.onCloud : r.onLocal;
                if (p == null) continue;
                run((cloudPrimary ? "online-policy " : "offline-policy ") + r.name, p);
                acted.add(r.name);
            }
            lastTransition = edge + " at " + java.time.LocalTime.now().withNano(0) + " → policies: "
                    + (acted.isEmpty() ? "(none)" : String.join(", ", acted));
            System.out.println("LIFECYCLE mode " + lastTransition);
            return lastTransition;
        }
    }

    /** The last observed mode: null unknown, true cloud-primary, false local-primary. */
    public static Boolean mode() { synchronized (modeLock) { return lastCloudPrimary; } }

    // ---------------------------------------------------------------- readout

    /** Owners that register lazily when their class loads (first OCR / MCP call / web.open / voice). Loading them
     *  here only REGISTERS them — their static init starts nothing — so the readout lists them even before first use. */
    private static final String[] LAZY_OWNERS = { "Ocr", "McpClient", "GoldenEye", "Chromium", "VaaniAec" };

    static void registerLazyOwners() {
        for (String cn : LAZY_OWNERS) {
            try { Class.forName(cn, true, Lifecycle.class.getClassLoader()); } catch (Throwable ignore) {}
        }
    }

    /** The "lifecycle" command: every managed resource with its live state and its WHEN-policy. Read-only. */
    public static String report() {
        registerLazyOwners();
        Boolean m = mode();
        StringBuilder sb = new StringBuilder("Lifecycle — one owner for everything I run.\n")
            .append("mode: ").append(m == null ? "unknown (not observed yet)" : (m ? "ONLINE — cloud is the brain"
                    : "OFFLINE/LOCAL — local is the brain"))
            .append(" · mode policies ").append(evictEnabled() ? "ON" : "OFF (VYOM_LIFECYCLE_EVICT=0)")
            .append(" · flip debounce ").append(debounceEnabled() ? "2 observations" : "OFF (VYOM_LIFECYCLE_DEBOUNCE=0)")
            .append(pendingFlip == null ? "" : " (flip to " + (pendingFlip ? "online" : "offline") + " awaiting confirmation)")
            .append(" · last transition: ").append(lastTransition).append('\n')
            .append("machine: ").append(machineLine()).append('\n');
        List<Resource> all = snapshot();
        all.sort(Comparator.comparingInt(r -> r.kind.ordinal()));
        Map<String, List<Resource>> kids = new LinkedHashMap<>();
        for (Resource r : all) if (r.parent != null) kids.computeIfAbsent(r.parent, k -> new ArrayList<>()).add(r);
        Kind shown = null;
        for (Resource r : all) {
            if (r.parent != null && get(r.parent) != null) continue;   // printed under its parent
            if (r.kind != shown) { sb.append('\n').append(r.kind).append('\n'); shown = r.kind; }
            line(sb, r, "  ");
            for (Resource k : kids.getOrDefault(r.name, List.of())) line(sb, k, "    └ ");
        }
        if (!DUTY_INFO.isEmpty()) {
            sb.append("\nDUTIES (one scheduler)\n");
            for (Map.Entry<String, String> e : new java.util.TreeMap<>(DUTY_INFO).entrySet())
                sb.append("  ").append(e.getKey()).append(" — ").append(e.getValue()).append('\n');
        }
        return sb.toString().strip();
    }

    private static void line(StringBuilder sb, Resource r, String indent) {
        boolean up = safe(r.up), ours = safe(r.ours);
        sb.append(indent).append(r.name).append("  ").append(up ? "UP" : "down")
          .append(" · ").append(ours ? "started by me" : (up ? "not started by me" : "—"))
          .append(" · policy: ").append(r.policy);
        if (r.idleMs > 0 && r.lastUse != null && up) {
            long idle = System.currentTimeMillis() - safeLong(r.lastUse);
            sb.append(" · idle ").append(human(idle)).append(" / releases at ").append(human(r.idleMs));
        }
        String d = null;
        try { d = r.detail == null ? null : r.detail.get(); } catch (Throwable ignore) {}
        if (d != null && !d.isBlank()) sb.append(" · ").append(d);
        sb.append('\n');
    }

    /** One read-only line about the conditions Vyom decides under: memory pressure, power, Low Power Mode. */
    static String machineLine() {
        String lvl = run("sysctl", "-n", "kern.memorystatus_vm_pressure_level").trim();
        String pressure = switch (lvl) { case "1" -> "normal"; case "2" -> "WARN"; case "4" -> "CRITICAL"; default -> "unknown"; };
        String ps = run("pmset", "-g", "ps");
        String power = ps.contains("AC Power") ? "on AC" : ps.contains("Battery Power") ? "on battery" : "power unknown";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)%").matcher(ps);
        String pct = m.find() ? " " + m.group(1) + "%" : "";
        String lpm = run("pmset", "-g").contains("lowpowermode         1") || run("pmset", "-g").matches("(?s).*lowpowermode\\s+1.*")
                ? " · Low Power Mode ON (local models ~3x slower)" : "";
        return "memory pressure " + pressure + " · " + power + pct + lpm;
    }

    private static String run(String... cmd) {
        try {
            Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            String o = new String(p.getInputStream().readAllBytes());
            p.waitFor(2, TimeUnit.SECONDS);
            return o;
        } catch (Exception e) { return ""; }
    }

    // ---------------------------------------------------------------- helpers

    static String human(long ms) {
        if (ms < 0) return "—";
        if (ms < 1000) return ms + "ms";
        long s = ms / 1000;
        if (s < 120) return s + "s";
        long mnt = s / 60;
        if (mnt < 120) return mnt + "m" + (s % 60 == 0 ? "" : " " + (s % 60) + "s");
        return (mnt / 60) + "h " + (mnt % 60) + "m";
    }

    private static boolean flagOn(String name) {
        String v = Env.get(name);
        if (v == null || v.isBlank()) return true;
        v = v.trim().toLowerCase();
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no"));
    }

    private static boolean safe(BooleanSupplier s) { try { return s != null && s.getAsBoolean(); } catch (Throwable t) { return false; } }
    private static long safeLong(LongSupplier s) { try { return s.getAsLong(); } catch (Throwable t) { return 0; } }

    private static void run(String what, Runnable r) {
        try { r.run(); } catch (Throwable t) { Fault.note("lifecycle", new RuntimeException(what + ": " + t, t)); }
    }

    /** test seam: forget all registrations, duties and the observed mode (the JVM hook stays — it is harmless). */
    static void resetForTest() {
        cancelAllDuties();
        synchronized (REG) { REG.clear(); }
        synchronized (modeLock) { lastCloudPrimary = null; lastTransition = "none yet"; }
        pendingFlip = null;
    }
}
