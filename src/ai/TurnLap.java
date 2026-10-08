import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * TurnLap — the per-TURN stage profile (SPEED-AND-MULTIMODAL-ROADMAP A0). {@link Lap} times ONE {@link Ai#ask}
 * call; a single user turn makes several of those (planner, debate, answer, Samiksha judge…) plus tool I/O, so
 * the per-ask LAP lines can't say WHERE a slow turn's wall-clock went. TurnLap is the companion: it brackets the
 * whole turn ({@link VyomEngine#run}) and accumulates stage timings from the seams that already exist, then emits
 * ONE line when the turn ends:
 *
 *   TURN total=8423ms ttft=3210ms first=3215ms route=planned plan=2950ms/1 steps=5100ms/2 replan=0ms/0 triage=410ms/1 ...
 *
 * total = wall-clock of the turn. ttft = first streamed model token on the turn (Ai.ask's onPartial seam). first =
 * first answer text that reached the user's streaming sink (SpeakStream) — the "first visible output"; "-" when no
 * sink is attached (CLI/tests), where the reply only appears at total. route = how the plan was chosen (reflex /
 * attach / fast / cache / planned / hier). Each stage is ms/count, accumulated across the turn.
 *
 * STAGES NEST — read them as a tree, not a sum. Turn level: plan (choosePlan / planner.plan), decompose
 * (planner.decompose), steps (tool execution, seed plan), replan (planner.nextAction in the agentic loop), synth
 * (synthesizeAnswer / the hierarchical wrap-up). An `ask` STEP's time is inside `steps`, and AskTool breaks it
 * down: triage (Nirnay re-check) → gate (Dwar.admit) → debate (Bodh) → ground (knowledge.forPrompt +
 * Grounding.web) → answer (ai.ask) → verify (Samiksha, incl. its forced web lookup). Parallel steps each add their
 * own sub-stage time, so ask sub-stages can exceed the steps wall-clock on a parallel wave.
 *
 * WHY A SEPARATE CLASS (not more fields on Lap): Lap is per-ask, created inside Ai.ask on whatever thread asks, and
 * emitted when that ask returns — a turn has many. Turn stages also run on worker threads (parallel tool waves,
 * AskTool on the workflow pool), so a thread-local can't follow them. The engine runs ONE turn at a time (run() is
 * synchronized), so a single process-wide "active turn" is the honest seam: begin/end in run(), stage adds from any
 * thread. Caveat: a background faculty that happens to hit an instrumented seam DURING a turn is counted in it
 * (BackgroundGate stands the background mind down during turns, so this is rare).
 *
 * Pure observability: every entry point is null-safe, a no-op outside a turn, and swallows any exception, so it can
 * never change or break the answer path. Always on like LAP; VYOM_TURNLAP=0 silences the line.
 */
public final class TurnLap {

    private TurnLap() {}

    /** Stage order for the emitted line (turn level, then the ask breakdown). Unknown stages are appended. */
    static final String[] ORDER = {
        "plan", "decompose", "steps", "replan", "synth",
        "triage", "gate", "debate", "ground", "answer", "verify"
    };

    /**
     * One local (Ollama) model call's load/RAM accounting (A0.1). Immutable value; a turn keeps the list in call
     * order so the TURN line can show WHICH faculty loaded WHICH model, and split the cold-load cost
     * (load_duration) from the generation cost (eval_duration). {@code loadMs < 0} / {@code genMs < 0} mean "the
     * response didn't report it" (shown as {@code ?}); a warm model reports load≈0.
     */
    static final class ModelCall {
        final String model, faculty, keepAlive; final boolean cloudPrimary; final long loadMs, pevalMs, genMs; final int evalCount;
        ModelCall(String model, String faculty, boolean cloudPrimary, long loadMs, long pevalMs, long genMs, int evalCount, String keepAlive) {
            this.model = s(model); this.faculty = s(faculty); this.cloudPrimary = cloudPrimary;
            this.loadMs = loadMs; this.pevalMs = pevalMs; this.genMs = genMs; this.evalCount = evalCount; this.keepAlive = s(keepAlive);
        }
        private static String s(String v) { return v == null ? "-" : v; }
        /** one bracketed, whitespace-free entry. {@code peval} = prompt-ingestion ms (Ollama prompt_eval_duration):
         *  A0.2 showed this — not dispatch — is what makes a warm local turn's wall-clock exceed load+gen, so it is
         *  shown explicitly and {@code load+peval+gen} accounts for the whole local call.
         *  {@code model[faculty=…,cloudPrimary=…,load=…ms,peval=…ms,gen=…ms,tok=…,keepAlive=…]}. */
        String render() {
            return model + "[faculty=" + faculty + ",cloudPrimary=" + cloudPrimary
                 + ",load=" + dur(loadMs) + ",peval=" + dur(pevalMs) + ",gen=" + dur(genMs)
                 + ",tok=" + (evalCount < 0 ? "?" : evalCount) + ",keepAlive=" + keepAlive + "]";
        }
        private static String dur(long msv) { return msv < 0 ? "?" : msv + "ms"; }
    }

    /** One turn's accumulators. Package-private so the test can drive the formatter directly. */
    static final class Turn {
        final long t0;
        int depth = 1;
        final AtomicLong firstTokenNs = new AtomicLong(-1);
        final AtomicLong firstVisibleNs = new AtomicLong(-1);
        final AtomicReference<String> route = new AtomicReference<>("-");
        final Map<String, long[]> stages = new ConcurrentHashMap<>();   // name -> {ns, count}
        final java.util.List<ModelCall> models = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        Turn(long t0) { this.t0 = t0; }

        void add(String stage, long ns) {
            long[] a = stages.computeIfAbsent(stage, k -> new long[2]);
            synchronized (a) { a[0] += Math.max(0, ns); a[1]++; }
        }

        /** the TURN line for this turn, as of {@code nowNs}. */
        String line(long nowNs) {
            StringBuilder sb = new StringBuilder("TURN total=").append(ms(nowNs - t0)).append("ms")
                .append(" ttft=").append(rel(firstTokenNs.get()))
                .append(" first=").append(rel(firstVisibleNs.get()))
                .append(" route=").append(route.get());
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (String s : ORDER) { long[] a = stages.get(s); if (a != null) { seen.add(s); stage(sb, s, a); } }
            for (Map.Entry<String, long[]> e : new java.util.TreeMap<>(stages).entrySet())
                if (!seen.contains(e.getKey())) stage(sb, e.getKey(), e.getValue());
            // A0.1: the per-call model-load/RAM segment (local Ollama calls only; empty on a cloud/reflex turn).
            synchronized (models) {
                if (!models.isEmpty()) {
                    sb.append(" models=");
                    for (int i = 0; i < models.size(); i++) { if (i > 0) sb.append(';'); sb.append(models.get(i).render()); }
                }
            }
            return sb.toString();
        }

        private String rel(long ns) { return ns < 0 ? "-" : ms(ns - t0) + "ms"; }
        private static void stage(StringBuilder sb, String name, long[] a) {
            long ns, n; synchronized (a) { ns = a[0]; n = a[1]; }
            sb.append(' ').append(name).append('=').append(ms(ns)).append("ms/").append(n);
        }
        private static long ms(long ns) { return Math.max(0, ns) / 1_000_000; }
    }

    private static final AtomicReference<Turn> ACTIVE = new AtomicReference<>();
    private static volatile String last = null;   // the last emitted line (for tests + the baseline harness)

    /** Open a turn (or nest into the active one — a correction re-run / proactive sub-run is the SAME turn). */
    public static void begin() {
        try {
            synchronized (ACTIVE) {
                Turn t = ACTIVE.get();
                if (t == null) ACTIVE.set(new Turn(System.nanoTime()));
                else t.depth++;
            }
        } catch (Exception ignored) {}
    }

    /** Close the turn; the outermost close emits the TURN line. A close with no open turn is a no-op. */
    public static void end() {
        try {
            Turn done = null;
            synchronized (ACTIVE) {
                Turn t = ACTIVE.get();
                if (t == null) return;
                if (--t.depth <= 0) { ACTIVE.set(null); done = t; }
            }
            if (done != null) {
                String l = done.line(System.nanoTime());
                last = l;
                if (!silenced()) System.out.println(l);
            }
        } catch (Exception ignored) {}
    }

    /** A stage start mark. Pair with {@link #add}: {@code long t = TurnLap.mark(); …; TurnLap.add("plan", t);} */
    public static long mark() { return System.nanoTime(); }

    /** Add the time since {@code startNs} to a stage of the active turn (no-op outside a turn). */
    public static void add(String stage, long startNs) {
        try {
            Turn t = ACTIVE.get();
            if (t != null && stage != null) t.add(stage, System.nanoTime() - startNs);
        } catch (Exception ignored) {}
    }

    /** Name how this turn's plan was chosen (first call wins — a nested sub-run doesn't overwrite the turn's route). */
    public static void route(String r) {
        try { Turn t = ACTIVE.get(); if (t != null && r != null) t.route.compareAndSet("-", r); }
        catch (Exception ignored) {}
    }

    /** First streamed model token on this turn (idempotent). Called from Ai.ask's onPartial wrapper. */
    public static void firstToken() {
        try { Turn t = ACTIVE.get(); if (t != null) t.firstTokenNs.compareAndSet(-1, System.nanoTime()); }
        catch (Exception ignored) {}
    }

    /** First answer text reached the user's streaming sink (idempotent). Called from the SpeakStream sink wrapper. */
    public static void firstVisible() {
        try { Turn t = ACTIVE.get(); if (t != null) t.firstVisibleNs.compareAndSet(-1, System.nanoTime()); }
        catch (Exception ignored) {}
    }

    // A0.1 — faculty attribution. The local (Ollama) call sites in AiRouter don't know WHO asked (planner, Nirnay
    // triage, Bodh-local, Gyan). The caller sets this thread-local right before its router call; because the call is
    // synchronous on the same thread, the tag reaches AiRouter.callOllama*. The Ai.ask answer path tags "answer"
    // directly and ignores this, so a stale planner tag can never mislabel the answer record. Best-effort: a local
    // router call from a caller that didn't set a tag shows the last tag set on this thread (or "?").
    private static final ThreadLocal<String> FACULTY = new ThreadLocal<>();

    /** Set this thread's faculty tag for the next local model call; returns the previous tag (for restore). */
    public static String faculty(String f) {
        try { String prev = FACULTY.get(); if (f != null) FACULTY.set(f); return prev == null ? "?" : prev; }
        catch (Exception e) { return "?"; }
    }

    /** The faculty tag in force on this thread ("?" if none set). */
    public static String facultyNow() {
        try { String f = FACULTY.get(); return f == null ? "?" : f; } catch (Exception e) { return "?"; }
    }

    /**
     * Record one local (Ollama) model call on the active turn (A0.1): the model, the initiating faculty, whether
     * the cloud was the primary brain at call time, the cold-load ms (Ollama {@code load_duration}), the
     * prompt-ingestion ms ({@code prompt_eval_duration} — A0.2: the real cost that dwarfs a warm local turn), the
     * generation ms ({@code eval_duration}), the token count ({@code eval_count}) and the {@code keep_alive} chosen.
     * {@code loadNs}/{@code pevalNs}/{@code genNs} are nanoseconds as Ollama reports them; pass {@code < 0} when the
     * field is absent. No-op outside a turn; never throws.
     */
    public static void model(String model, String faculty, boolean cloudPrimary, long loadNs, long pevalNs,
                             long genNs, long evalCount, String keepAlive) {
        try {
            Turn t = ACTIVE.get();
            if (t != null)
                t.models.add(new ModelCall(model, faculty, cloudPrimary,
                        loadNs < 0 ? -1 : loadNs / 1_000_000, pevalNs < 0 ? -1 : pevalNs / 1_000_000,
                        genNs < 0 ? -1 : genNs / 1_000_000,
                        evalCount < 0 ? -1 : (int) Math.min(Integer.MAX_VALUE, evalCount), keepAlive));
        } catch (Exception ignored) {}
    }

    /** The last emitted TURN line (null before the first turn ends). */
    public static String last() { return last; }

    /** true while a turn is open. */
    static boolean active() { return ACTIVE.get() != null; }

    /** VYOM_TURNLAP in {0,false,no,off} silences the stdout line (the accumulator still runs; last() still works). */
    static boolean silenced() {
        try {
            String v = Env.get("VYOM_TURNLAP");
            if (v == null) return false;
            String s = v.trim().toLowerCase();
            return s.equals("0") || s.equals("false") || s.equals("no") || s.equals("off");
        } catch (Exception e) { return false; }
    }
}
