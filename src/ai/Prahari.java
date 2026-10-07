import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Prahari (प्रहरी - "sentinel/watchman") - Vyom's first background agent: a health /
 * availability watchdog. It ADVISES the router which models look healthy and fast, so
 * Vyom routes around a slow/dead model and answers quickly. It never forces, never
 * interrupts, never blocks - pure fast deterministic code, no LLM.
 *
 * Design contract (the template all future agents follow):
 *   - Safe default, never block: everything starts UP (optimistic); the router works
 *     before the first check and if Prahari is absent.
 *   - No flapping: a model goes DOWN only after {@value #FAIL_THRESHOLD} consecutive REAL
 *     failures, and recovers only when the cooldown has elapsed AND probes succeed again.
 *   - Fail-safe probes: a probe that can't reach/parse a provider is "no data" - it never
 *     marks a model DOWN. Only real answer-path failures can. (Recovery, though, DOES need a
 *     successful probe.)
 *   - Background = low priority + throttled: a daemon thread on a slow interval doing only
 *     lightweight list-GETs (no generation), so it never adds latency to a real answer.
 *   - Thread-safe: the router reads a single volatile enum (usable); the HUD reads an
 *     immutable snapshot published atomically each cycle.
 *   - Local independence: the ollama probe is for VISIBILITY only; it never gates the local
 *     answer path, and Prahari has no say over the offline 14B (which stays offline-only).
 */
public class Prahari implements ModelHealth {

    public enum State { UP, DEGRADED, DOWN }

    // ---- tuning (deterministic; anti-flap) ----
    private static final long INTERVAL_MS    = 5000;    // slow background cadence
    private static final int  FAIL_THRESHOLD = 3;       // consecutive REAL failures -> DOWN
    private static final int  RECOVER_OKS    = 2;       // consecutive successes needed to trust again
    private static final long COOLDOWN_MS    = 20_000;  // min time DOWN before it can recover
    private static final long DEGRADED_MS    = 9_000;   // slow-but-up latency threshold

    /** immutable per-model view, for the HUD. */
    public record Health(String name, State state, long latencyMs, int consecFails, long lastCheck) {}

    private static final class Stat {
        volatile State state = State.UP;   // optimistic default (safe start)
        double ema = -1;
        int consecFails = 0, consecOks = 0;
        long cooldownUntil = 0, lastCheck = 0;
    }

    private final AiRouter router;
    private final Map<String, Stat> stats = new ConcurrentHashMap<>();
    private volatile Map<String, Health> snapshot = Map.of();
    private volatile long snapshotAt = 0;              // when the snapshot was last published (0 = never)
    private volatile boolean ollamaUp = true;          // optimistic default (never gates local)
    private volatile Consumer<String> log;             // null -> stdout
    private Thread thread;

    private final HttpClient http = Http.AI;   // shared AI-path client (see core/Http.AI)

    private final java.util.function.LongSupplier clock;

    public Prahari(AiRouter router) { this(router, System::currentTimeMillis); }

    /** test seam: an injectable clock, so the age of a health reading can be driven deterministically. */
    Prahari(AiRouter router, java.util.function.LongSupplier clock) { this.router = router; this.clock = clock; }
    public void setLog(Consumer<String> l) { this.log = l; }

    public synchronized void start() {
        if (thread != null) return;
        thread = new Thread(this::loop, "prahari-watchdog");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);       // never starve the answer path
        thread.start();
    }
    public synchronized void stop() { Thread t = thread; thread = null; if (t != null) t.interrupt(); }

    // ===================== ModelHealth (router reads + writes) =====================

    /** ADVICE: usable unless we've marked it DOWN. One volatile read - never mid-write. */
    public boolean usable(String model) {
        Stat s = stats.get(model);
        return s == null || s.state != State.DOWN;     // unknown model -> optimistic
    }

    /** SIGNAL from a REAL call: failures drive DOWN, successes drive recovery. */
    public void observe(String model, boolean ok, long latencyMs) {
        if (ok) positive(model, latencyMs); else negative(model);
    }

    // ===================== background loop (lightweight probes only) =====================

    private void loop() {
        while (thread != null && !Thread.currentThread().isInterrupted()) {
            try { cycle(); } catch (Exception ignored) {}
            try { Thread.sleep(INTERVAL_MS); } catch (InterruptedException e) { return; }
        }
    }

    private void cycle() {
        probeOllama();                                  // visibility only; never gates local
        for (CloudModel c : router.clouds()) {
            long r = c.probe();                         // list-GET only; NO generation
            if (r >= 0)       positive(c.name, r);      // reachable + model present -> healthy
            else if (r == -2) probeAbsent(c.name);      // reachable but model gone -> soft DEGRADED
            // r == -1: unreachable/parse error -> NO-DATA. Never marks DOWN (fail-safe).
        }
        publish();
    }

    private void probeOllama() {
        boolean up;
        try {
            HttpRequest r = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/ps")).timeout(Duration.ofSeconds(2)).GET().build();
            up = http.send(r, HttpResponse.BodyHandlers.ofString()).statusCode() == 200;
        } catch (Exception e) { up = false; }
        if (up != ollamaUp) emit("ollama " + (up ? "up" : "down"));
        ollamaUp = up;
    }

    // ===================== state transitions (hysteresis) =====================

    private void positive(String model, long ms) {
        Stat s = stat(model);
        synchronized (s) {
            State was = s.state;
            s.lastCheck = now();
            s.ema = s.ema < 0 ? ms : s.ema * 0.7 + ms * 0.3;
            s.consecFails = 0; s.consecOks++;
            if (s.state == State.DOWN) {
                // recovery needs BOTH: cooldown elapsed AND enough consecutive successes
                if (now() >= s.cooldownUntil && s.consecOks >= RECOVER_OKS) s.state = slow(s) ? State.DEGRADED : State.UP;
            } else {
                s.state = slow(s) ? State.DEGRADED : State.UP;
            }
            transition(model, was, s);
        }
    }

    private void negative(String model) {               // ONLY real-call failures land here
        Stat s = stat(model);
        synchronized (s) {
            State was = s.state;
            s.lastCheck = now();
            s.consecOks = 0; s.consecFails++;
            if (s.consecFails >= FAIL_THRESHOLD) { s.state = State.DOWN; s.cooldownUntil = now() + COOLDOWN_MS; }
            else if (s.state == State.UP) s.state = State.DEGRADED;
            transition(model, was, s);
        }
    }

    private void probeAbsent(String model) {            // reachable but model id absent from provider list
        Stat s = stat(model);
        synchronized (s) {
            State was = s.state;
            s.lastCheck = now();
            if (s.state == State.UP) s.state = State.DEGRADED;   // soft only - real calls confirm DOWN
            transition(model, was, s);
        }
    }

    /** emit only meaningful changes (entering/leaving DOWN, or first degrade) - not soft UP<->DEGRADED flapping. */
    private void transition(String model, State was, Stat s) {
        if (s.state == was) return;
        boolean important = was == State.DOWN || s.state == State.DOWN || (was == State.UP && s.state == State.DEGRADED);
        if (important) emit(model + " " + was + " -> " + s.state
                + (s.state == State.DOWN ? " (" + s.consecFails + " fails)" : ""));
    }

    private boolean slow(Stat s) { return s.ema > DEGRADED_MS; }
    private Stat stat(String m) { return stats.computeIfAbsent(m, k -> new Stat()); }
    private long now() { return clock.getAsLong(); }

    // ===================== snapshot + logging (fail loud) =====================

    private void publish() {
        Map<String, Health> m = new LinkedHashMap<>();
        for (Map.Entry<String, Stat> e : stats.entrySet()) {
            Stat s = e.getValue();
            synchronized (s) {   // consistent multi-field read
                m.put(e.getKey(), new Health(e.getKey(), s.state, (long) Math.max(0, s.ema), s.consecFails, s.lastCheck));
            }
        }
        snapshot = Map.copyOf(m);   // immutable, atomically published
        snapshotAt = now();
    }

    // ===================== the Freshness Contract (BRAIN-AUDIT R6) =====================
    //
    // BRAIN-ROADMAP §B.1 names Prahari explicitly ("Applies to: Jagat (all fields), Prahari, …"; horizon table:
    // "health (Prahari) ~60 s — slow drift, spikes matter"). Its READ-OUTS now obey the three legal moves on the age of
    // the last published snapshot: inside the horizon → stated plainly; past it → LABELLED with its age; past the hard
    // horizon (or never sampled) → OMITTED as unknown — never a frozen reading re-asserted as now (Part 10 §11 L125
    // "every reply about the self pulls a fresh raw reading … never smoothed over"; Part 05 §11 L174 "drop anything
    // outside its validity window"). The background cycle re-publishes every ~5 s, so in a healthy run every read-out
    // is fresh; the contract makes that a guarantee instead of an assumption (a stalled/stopped loop can't lie).
    //
    // ROUTING ADVICE (usable) is deliberately NOT aged out. It is a control signal, not a statement into a turn: it is
    // re-sampled by every real model call and every probe cycle, and its DOWN verdict carries explicit anti-flap
    // hysteresis (3 real failures in, cooldown + 2 successes out — the design contract above). Decaying a DOWN to
    // "usable" on a timer would re-route live turns into a provider that just failed three times — the flapping this
    // class exists to prevent (§E.4's thrash risk, by analogy). Unknown models are already optimistic (usable) — the
    // decay-to-empty move for a model never observed. Prahari never reaches a turn (consumers: the router, the HUD
    // chip/detail, Vaani's STT report), so it needs no Dwar enrichment. Still open, disclosed: §C.3 lists Prahari as a
    // Bhaav afferent (health → urgency), which Phase 5 did not wire; Phase 9 is the phase that next touches Prahari
    // ("Prahari (cloud-health → routing)").

    /** the health datum horizon (§B.1 table: "health (Prahari) ~60 s"). */
    static final long HEALTH_HZ = 60_000;
    /** past this the reading is omitted as unknown rather than labelled (same hard horizon as Jagat). */
    static final long HEALTH_HARD = 10 * 60_000;

    /** the whole health view as an aged datum ({@link Fresh}): tSensed = when the snapshot was published, so any
     *  consumer can apply the legal moves itself. {@code Fresh.none} before the first cycle has published. */
    public Fresh<Map<String, Health>> health() {
        long at = snapshotAt;
        return at == 0 ? Fresh.none("prahari") : new Fresh<>(snapshot, at, now(), "prahari", 0.9);
    }

    /** age (ms) of the published snapshot, or -1 when nothing has been published yet. */
    private long ageMs() { long at = snapshotAt; return at == 0 ? -1 : Math.max(0, now() - at); }

    /** test seam: publish the current per-model stats as the snapshot (what each background cycle ends with). */
    void publishForTest() { publish(); }

    /** immutable health view for the HUD (never null). */
    public Map<String, Health> snapshot() { return snapshot; }
    public boolean isOllamaUp() { return ollamaUp; }

    /** OK unless any tracked model is DOWN in a reading that is still valid (cheap cached read; for the orb/chip tint).
     *  A reading past the hard horizon is unknown, so it raises no alarm (R6: a frozen DOWN must not stay lit). */
    public boolean ok() {
        long age = ageMs();
        if (age < 0 || age >= HEALTH_HARD) return true;
        for (Health h : snapshot.values()) if (h.state() == State.DOWN) return false;
        return true;
    }

    /** compact one-liner for a HUD chip, e.g. "clouds 3/4 · ollama up" — with the Freshness Contract applied (R6):
     *  plain when fresh, "(as of N min ago)" when stale, "health unknown" past the hard horizon or before any check. */
    public String summary() {
        long age = ageMs();
        if (age < 0) return "clouds … · checking";                              // never sampled: omit, don't assume
        if (age >= HEALTH_HARD) return "clouds … · health unknown (no check in " + Math.round(age / 60_000.0) + " min)";
        Map<String, Health> snap = snapshot;
        int up = 0, total = 0;
        for (Health h : snap.values()) { total++; if (h.state() != State.DOWN) up++; }
        String line = "clouds " + up + "/" + total + (ollamaUp ? " · ollama up" : " · ollama down");
        return age <= HEALTH_HZ ? line : line + Jagat.asOf(age);
    }

    private void emit(String line) {
        Consumer<String> l = log;
        if (l != null) l.accept("prahari: " + line);
        else System.out.println("prahari: " + line);
    }
}
