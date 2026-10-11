import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Sanchalan (संचालन - "coordination") - Vyom's cerebellar forward model. It wraps every PLAN step the
 * {@link WorkflowEngine} runs (sequential and parallel) in a
 * <b>predict → compare → correct</b> loop: before a step runs it emits a cheap, deterministic prediction
 * (expected success, expected latency, whether the step's own effect is an expected self-caused change); after
 * the step it compares actual to predicted and produces a genuine, <i>signed</i> prediction error; then it
 * routes that error - to {@link Prerna} as the reward-prediction-error, to {@link Playbook} as a skill signal
 * (low error raises confidence), and, when the error is large, as a salient <b>reorient</b>. This turns
 * reactive tool execution ("run the plan") into execution that learns ("get better at running plans").
 *
 * <p><b>Research anchors.</b> The cerebellum forward-models the outcome of <i>every</i> action, compares
 * predicted to actual, and uses the <b>prediction error</b> to correct and to automate skill; it also cancels
 * self-caused sensation (docs/brain-research/07-cerebellum.md). The single deepest principle: <b>P1</b>
 * "predict → compare → send only the error" (00-synthesis §1; Part 13 reafference cancellation; Part 22
 * error-based plasticity). The error <i>is</i> the reward-prediction-error for the dopamine wire (Part 20); a
 * skill is automated as it proves reliable, driven by low error not raw count (Part 06 basal ganglia). This is
 * the interface the roadmap specifies in §C.2 and the deliverable of §D Phase 4.
 *
 * <p><b>The gap it fills (§C.2).</b> {@link Kalpana} foresees <i>once</i> before a grave step. Nothing
 * predicted the result of each ordinary tool step, compared it to reality, and learned from the miss.
 * Sanchalan is that continuous predict/compare/correct loop - the one-shot foresight simplification mistake
 * (Part 07 §11.6) made right.
 *
 * <p><b>Honesty / discipline (§E.1).</b> predict() is cheap and in-memory - a heuristic + a learned
 * per-context expectation, <b>never</b> a model call per step (that would wreck latency). It degrades
 * gracefully: disabled, or on any exception, it no-ops (records "no prediction") and the step runs exactly as
 * before. It introduces no autonomy: it never executes anything and every step still defers to {@link Seema}
 * (via the shared {@link Kalpana} risk read) and the Gate's confirm-once for outward actions.
 *
 * <p><b>Scope — deliberately not every tool call (BRAIN-AUDIT R6c).</b> Tool calls a faculty makes DIRECTLY are not
 * forward-modeled: {@link Grounding#web}'s forced lookup, {@link Bodh}'s evidence search, and {@link Gyan}'s background
 * gathering (web.search / web.fetch / web.image / image.look / web.goto+read). Two research-grounded reasons, not
 * neglect: (1) the learned context is the tool NAME, and Part 07 §11 L157 asks to "represent the context of each
 * prediction richly … so that the error lands on the right context and doesn't smear across all of them" — pooling a
 * background, often-offline Gyan fetch into the same {@code web.search} key as a planned step would teach the plan path
 * the wrong expectation; (2) the efferents are GLOBAL ({@link Dwar#armBreak}, NE percept invalidation, {@link Bhaav}),
 * so idle-time failures would perturb the live mind — the transient-failure → surprise → arousal coupling BRAIN-AUDIT
 * #4/#5 dismantled. Extending coverage needs richer context keys + foreground-only efferents first (an open item,
 * with Phase 13's forward-modeled tool control). Pinned by {@code AuditR6SanchalanScopeTests}.
 */
public final class Sanchalan {

    /**
     * Phase 13 (action mastery): a process-wide handle to THE forward model. Plan tool-steps already run through
     * {@code WorkflowEngine}'s instance; the Kara/cua DESKTOP-ACTION path runs OUTSIDE the WorkflowEngine, so it
     * reaches the same cerebellar model here to predict→compare→correct its outward actions. Set once at wiring
     * (VyomCore); null until then and in tests, where the action path degrades to a plain call (no regression).
     */
    public static volatile Sanchalan I;

    // ---- the learned forward model (per-context expectation). "Expansion recoding" (Part 07 §11) wants a rich
    //      context so the error lands on the right place; the atomic skill context is the tool name - the unit
    //      Playbook and the basal ganglia both chunk. Cheap running stats, persisted. ----

    /** expected success for a never-seen context (a mild optimism prior - most steps succeed). */
    public static final double PRIOR_SUCCESS = 0.80;
    /** samples at which the model's confidence in a context is considered "full". */
    static final int CONF_FULL = 8;
    /** EMA rate for the learned success estimate (the cerebellar two-rate learner's fast adapter).
     *
     *  <p><b>Phase 8 — hungrier (BRAIN-ROADMAP §D Phase 8; env {@code VYOM_SUCCESS_LR}).</b> Raised {@code 0.25 →
     *  0.30}: the forward model folds a larger share of each new observation into its learned expectation, so a
     *  tool's success estimate converges toward reality FASTER and the loop "gets better at running plans"
     *  compounds over fewer uses (Part 02 §8 "ACh sets the speed of memory update"; Part 22 error-based
     *  plasticity). Bounded + stable: an EMA with rate &lt; 1 is monotone toward its target — it never
     *  overshoots or oscillates (the over-learning guard). The OLD/shipped value was 0.25. */
    public static final double SUCCESS_LR = Env.d("VYOM_SUCCESS_LR", 0.30);
    /** EMA rate for the learned latency estimate + variance. */
    static final double LAT_LR = 0.25;
    /** the graded surprise (0..1) at/above which an error is "surprising" → a reorient (noise-adjusted line).
     *  Phase 8: exposed as {@code VYOM_SURPRISE_THRESHOLD}, HELD at 0.50 — lowering it would reorient on ordinary
     *  noise (over-learning), raising it would miss genuine surprise; the hungrier learning is taken on the rate
     *  and the error→drive weighting, not by widening what counts as a surprise. */
    public static final double SURPRISE_THRESHOLD = Env.d("VYOM_SURPRISE_THRESHOLD", 0.50);
    /** a floor on the learned-timing tolerance window, so a fast tool isn't "late" on jitter. */
    static final long LATENCY_MIN_WINDOW_MS = 400;
    /** how many standard deviations beyond the mean still counts as on-time. */
    static final double LATENCY_K = 2.0;
    /** how much of the signed RPE folds into Prerna's momentum per step (small: momentum is an EMA).
     *
     *  <p><b>Phase 8 — hungrier (BRAIN-ROADMAP §D Phase 8; env {@code VYOM_RPE_TO_PRERNA}).</b> Raised {@code 0.05
     *  → 0.08}: a surprising outcome moves Vyom's drive MORE, so a run of misses raises his hunger to improve
     *  (Gyan grinds harder) and a run of wins eases it, sooner — the Sanchalan error signal is weighted up into
     *  the reward loop (Part 20 RPE). Still small (momentum is an EMA, clamped to [-1,1]), so it sharpens the
     *  response without destabilising it. The OLD/shipped value was 0.05. */
    static final double RPE_TO_PRERNA = Env.d("VYOM_RPE_TO_PRERNA", 0.08);
    /** <b>Phase 8 — ACh→learning-rate coupling span</b> (env {@code VYOM_ACH_LR_SPAN}). Raised {@code 0.6 → 0.8}:
     *  a surprising prediction error (which raises ACh) now drives the forward model to learn even faster from
     *  the new evidence — "sample more, learn faster on surprise" (Part 02 §3/§8). Neutral-parity by construction
     *  ({@link Bhaav#gain} is 1.0 at the resting ACh level, so {@link #effectiveSuccessLr} == {@link #SUCCESS_LR}
     *  exactly when ACh is neutral) and the result stays bounded in [0.05, 0.6]. The OLD/shipped value was 0.6. */
    static final double ACH_LR_SPAN = Env.d("VYOM_ACH_LR_SPAN", 0.8);

    /** the ACh→learning-rate coupling span (Phase 8 dial; read by {@link #effectiveSuccessLr} + the telemetry harness). */
    public static double achLrSpan() { return ACH_LR_SPAN; }
    /** how much of the signed RPE folds into Prerna's momentum per step (Phase 8 dial; read by {@link #correct} + telemetry). */
    public static double rpeToPrerna() { return RPE_TO_PRERNA; }
    /** below this |rpe| the reward is pure noise → skip the Prerna write (learning fires on error, Part 07 §11). */
    static final double RPE_NOISE_FLOOR = 0.02;
    /** base salience a surprise adds to Dhyaan's field before the magnitude term. */
    static final double REORIENT_BASE = 0.30;
    /** BRAIN-AUDIT R6: a self-caused effect that DEVIATES from the prediction is flagged, not cancelled (env
     *  {@code VYOM_REAFF_FLAG_DEVIATIONS}, default on; 0 restores the legacy cancel-every-self-caused-success). */
    static final boolean FLAG_SELF_DEVIATIONS = Env.i("VYOM_REAFF_FLAG_DEVIATIONS", 1) != 0;

    /** the Dwar channel a large prediction error publishes to - the efferent to the gate (§C.2; Part 05/15). */
    public static final String SURPRISE_CHANNEL = "sanchalan:surprise";

    // ============================= the predict / compare / correct types =============================

    /** a prediction of a step's outcome, emitted BEFORE it runs (the efference copy + forward model). */
    public static final class Prediction {
        public final String tool;
        public final Kalpana.Risk risk;      // the shared Kalpana/Seema risk read (boundary deferral)
        public final double expectedSuccess; // 0..1 learned (or prior) probability this step succeeds
        public final double confidence;      // 0..1 how sure the model is (grows with samples)
        public final long expectedLatencyMs; // learned mean latency (0 = no timing model yet)
        public final long latencyWindowMs;   // learned-timing tolerance (0 = none)
        public final boolean selfCaused;     // a success will CAUSE an expected observable change (reafference)
        public final boolean predicted;      // false = no prediction (degraded / disabled) → observe no-ops
        public final long startNs;           // when the step began, for the latency comparison

        Prediction(String tool, Kalpana.Risk risk, double expectedSuccess, double confidence,
                   long expectedLatencyMs, long latencyWindowMs, boolean selfCaused, boolean predicted, long startNs) {
            this.tool = tool; this.risk = risk; this.expectedSuccess = expectedSuccess; this.confidence = confidence;
            this.expectedLatencyMs = expectedLatencyMs; this.latencyWindowMs = latencyWindowMs;
            this.selfCaused = selfCaused; this.predicted = predicted; this.startNs = startNs;
        }
        /** the no-prediction datum: observe() treats it as a no-op (the step ran, nothing to compare). */
        public static Prediction none() {
            return new Prediction("", Kalpana.Risk.SAFE, PRIOR_SUCCESS, 0, 0, 0, false, false, System.nanoTime());
        }
    }

    /** the signed prediction error produced by comparing actual to predicted - the only thing that drives
     *  learning (Part 07: the climbing-fibre error signal; graded, not pass/fail). */
    public static final class Error {
        public final String tool;
        public final boolean ok;                 // did the step actually succeed?
        public final double signedRpe;           // actualReward - predictedReward, in [-2, 2] (the RPE, Part 20)
        public final double magnitude;           // |error| mapped to 0..1 (graded surprise)
        public final boolean surprising;         // magnitude ≥ threshold AND not reafference-cancelled
        public final boolean reafferenceCancelled;// a self-caused expected change → not news (Part 07/13)
        public final boolean late;               // outcome arrived beyond the learned-timing window
        public final long latencyMs;
        public final double reorientSalience;    // the salience a surprise raises on Dhyaan's field (0 if none)
        public final String note;                // short human/trace note

        Error(String tool, boolean ok, double signedRpe, double magnitude, boolean surprising,
              boolean reafferenceCancelled, boolean late, long latencyMs, double reorientSalience, String note) {
            this.tool = tool; this.ok = ok; this.signedRpe = signedRpe; this.magnitude = magnitude;
            this.surprising = surprising; this.reafferenceCancelled = reafferenceCancelled; this.late = late;
            this.latencyMs = latencyMs; this.reorientSalience = reorientSalience; this.note = note;
        }
    }

    /** one context's running expectation (success + timing). Mutable, guarded by the model map + save lock. */
    private static final class Stat {
        volatile int samples = 0;
        volatile double slowRate = PRIOR_SUCCESS;
        volatile double fastRate = PRIOR_SUCCESS;
        volatile double latMean = 0;   // ms
        volatile double latVar = 0;    // ms^2
        volatile int latSamples = 0;
    }

    // ============================= state =============================

    private final Prerna prerna;        // efferent: the error IS the RPE (may be null → skip)
    private final Playbook playbook;    // efferent: low error raises skill confidence (may be null → skip)
    private final Bhaav bhaav;          // Phase 5: a surprise feeds ACh/NE; ACh tunes the learning rate
    private final Path dir;             // persistence (workspace/sanchalan)
    private final Map<String, Stat> model = new ConcurrentHashMap<>();
    private volatile boolean enabled = true;
    private volatile Error lastSurprise = null;
    private volatile Consumer<String> traceSink = s -> {};

    /** live constructor: the engine hands its real Prerna + Playbook, and the error routes into the GLOBAL
     *  {@link Bhaav} bus so a surprise retunes gain for the whole mind (Phase 5). */
    public Sanchalan(Prerna prerna, Playbook playbook) {
        this(prerna, playbook, Paths.get(AppDirs.workspace(), "sanchalan"), Bhaav.I);
        // R5: the model is written on a debounce, so a clean exit must flush the last window (live instance only —
        // a test instance's temp dir is never touched after the run).
        // Owned by Lifecycle: runs on the clean quit too (a JVM hook alone was skipped by Chromium's halt).
        final Sanchalan self = this;
        Lifecycle.atExit("sanchalan-flush", Lifecycle.Kind.DATA, new Runnable() { public void run() { self.flush(); } });
    }

    /** test seam: an explicit dir (and any efferents, which may be null) so unit tests never touch the real
     *  one. Uses a FRESH, ISOLATED {@link Bhaav} so a surprising-error test can't leak gain onto the global bus
     *  (keeps Phase-4 learning-rate convergence at exact parity: a private neutral Bhaav ⇒ SUCCESS_LR exactly). */
    Sanchalan(Prerna prerna, Playbook playbook, Path dir) {
        this(prerna, playbook, dir, new Bhaav(System::currentTimeMillis));
    }

    /** full test seam: inject the Bhaav bus too, so the ACh→learning-rate coupling is unit-testable in isolation. */
    Sanchalan(Prerna prerna, Playbook playbook, Path dir, Bhaav bhaav) {
        this.prerna = prerna; this.playbook = playbook; this.dir = dir; this.bhaav = bhaav; load();
    }

    /** turn the forward model off (then predict() returns {@link Prediction#none()} and observe() no-ops). */
    public void setEnabled(boolean on) { this.enabled = on; }
    public boolean enabled() { return enabled; }

    /** route the per-step trace line (and the REORIENT) to a sink (e.g. the HUD/journal) as well as stdout. */
    public void setTraceSink(Consumer<String> sink) { if (sink != null) this.traceSink = sink; }

    /** the most recent surprising error (for Phase 5 / in-app verification), or null. */
    public Error lastSurprise() { return lastSurprise; }

    // ============================= predict =============================

    /**
     * Predict a step's outcome BEFORE it runs. Cheap + deterministic + in-memory (no model call): reads the
     * learned per-tool expectation (or a prior when unseen), the shared {@link Kalpana}/{@link Seema} risk read,
     * and whether the step is self-causing (its success is itself an expected observable change → reafference).
     * On disable or any exception it returns {@link Prediction#none()} so the step runs exactly as today (§E.1).
     * {@code t} may be null (the per-step prediction does not need the turn's mood/salience).
     */
    public Prediction predict(Step s, Dwar.TurnContext t) {
        long startNs = System.nanoTime();
        if (!enabled || s == null || s.tool() == null || s.tool().isBlank()) return Prediction.none();
        try {
            String tool = s.tool();
            // shares the risk read with Kalpana (which defers to Seema): every predicted step respects the one
            // "is this inside me?" oracle, and an outward/grave step is flagged - Sanchalan adds no autonomy.
            Kalpana.Risk risk = Kalpana.foresee(tool + " " + String.valueOf(s.args())).risk;
            Stat st = model.get(tool);
            double es, conf; long latMean, window;
            if (st == null || st.samples == 0) {
                es = PRIOR_SUCCESS; conf = 0.15; latMean = 0; window = 0;   // never seen → prior, low confidence
            } else {
                es = clamp01(st.fastRate);
                conf = clamp01(Math.min(1.0, st.samples / (double) CONF_FULL));
                latMean = Math.round(st.latMean);
                double sd = Math.sqrt(Math.max(0.0, st.latVar));
                window = Math.max(LATENCY_MIN_WINDOW_MS, Math.round(latMean * 0.5 + LATENCY_K * sd));
            }
            return new Prediction(tool, risk, es, conf, latMean, window, isSelfCausing(tool), true, startNs);
        } catch (Exception ex) { Fault.note("sanchalan:predict", ex); return Prediction.none(); }
    }

    // ============================= compare =============================

    /** compare a {@link ToolResult} against the prediction (convenience over the primitive below). */
    public Error compare(Prediction p, ToolResult r, long latencyMs) {
        return compare(p, r != null && r.ok(), latencyMs);
    }

    /**
     * Compare actual to predicted and produce the signed prediction error (the climbing-fibre signal). The
     * reward is graded into the error via the expected-success probability, so this is a true
     * reward-prediction-error (Part 20), not a pass/fail: a success that was <i>expected</i> (the model already
     * knew this step works) yields ≈0 error - the dopamine analogue habituates to a fully-predicted reward -
     * while an <i>unexpected</i> failure yields a large negative error. A self-caused, expected change is
     * cancelled (reafference, Part 07/13): the step's own effect is not treated as a surprising world event.
     * Late-beyond-the-learned-window is itself an error term (Part 07 "learned timing"). Pure + deterministic.
     */
    public Error compare(Prediction p, boolean ok, long latencyMs) {
        if (p == null) return null;
        double es = clamp01(p.predicted ? p.expectedSuccess : PRIOR_SUCCESS);
        double actualReward    = ok ? 1.0 : -1.0;
        double predictedReward = 2.0 * es - 1.0;              // map 0..1 → -1..1
        double rpe = actualReward - predictedReward;          // the reward-prediction-error, [-2, 2]
        double mag = clamp01(Math.abs(rpe) / 2.0);            // graded surprise, 0..1
        boolean late = p.expectedLatencyMs > 0 && p.latencyWindowMs > 0
                    && latencyMs > p.expectedLatencyMs + p.latencyWindowMs;
        if (late) mag = clamp01(mag + 0.15);                  // being late is itself a (smaller) error signal
        // reafference: a self-caused action that succeeded produced exactly the change it was meant to - its
        // own effect is predicted, so it is NOT a surprising external event (tickling yourself, Part 07 §11).
        // BRAIN-AUDIT R6: cancel only a PREDICTED self-effect. The old rule (selfCaused && ok) also cancelled a
        // self-caused success the model had predicted would FAIL — and since a predicted self-effect is never
        // surprising anyway, the cancellation only ever changed the outcome in exactly that DEVIATING case. The
        // research says the opposite: Part 13 §10 L103 "Subtract the predicted consequences of your own actions, and
        // flag deviations"; §11 L129 "Self-caused changes are suppressed unless they deviate from expectation";
        // synthesis §2 L15 "cancel self-effects but flag deviations from them". Reversible: VYOM_REAFF_FLAG_DEVIATIONS=0.
        boolean reaff = p.selfCaused && ok && (!FLAG_SELF_DEVIATIONS || mag < SURPRISE_THRESHOLD);
        boolean surprising = !reaff && mag >= SURPRISE_THRESHOLD;
        double reorient = surprising ? surpriseSalience(mag) : 0.0;
        String note = surprising ? (ok ? "better-than-predicted" : "predicted-success→got-failure")
                                 : (reaff ? "self-caused(reafferent)" : "as-predicted");
        return new Error(p.tool, ok, rpe, mag, surprising, reaff, late, latencyMs, reorient, note);
    }

    // ============================= correct =============================

    /**
     * Route the error (§C.2 efferents). The forward model first learns reality (a cheap running stat - the
     * model must follow the world); then the <i>error</i> drives the sparse downstream signals (Part 07 §11
     * "learning fires only on error"): to {@link Prerna} as the RPE (Part 20), to {@link Playbook} as a skill
     * signal where low error raises confidence (Part 06), and, when large, as a salient reorient published to
     * {@link Dwar} (Part 05/15). Best-effort: a null/absent efferent is simply skipped; nothing throws upward.
     */
    public void correct(Error e) {
        if (e == null) return;
        try {
            updateModel(e.tool, e.ok, e.latencyMs);                       // the forward model tracks reality
            // the error IS the reward-prediction-error (Part 20): fold the surprise into drive. A fully-predicted
            // success contributes ≈0 (habituation); an unexpected failure/success moves momentum.
            if (prerna != null && Math.abs(e.signedRpe) > RPE_NOISE_FLOOR) {
                try { prerna.reward(e.signedRpe * RPE_TO_PRERNA); } catch (Exception ex) { Fault.note("sanchalan:prerna", ex); }
            }
            // skill automation (Part 06): a low-error run raises this skill's confidence, a surprise lowers it -
            // driven by the error, never the raw count. A reafferent (self-caused, expected) step is a clean run.
            if (playbook != null) {
                try { playbook.reinforce(e.tool, e.magnitude); } catch (Exception ex) { Fault.note("sanchalan:playbook", ex); }
            }
            // a LARGE error is salient (§C.2; Part 15) → remember it and publish it to the gate as a reorient.
            if (e.surprising) {
                lastSurprise = e;
                try {
                    // BRAIN-AUDIT #4: a surprise is "unexpected uncertainty" — NE's cache-invalidation trigger. Held
                    // percepts are re-sampled on their next read (Part 02 §11 L201 "aging data is one trigger for a
                    // refresh, and *surprise* should be another"; §11 L224 "surprise → invalidate cached percepts").
                    // Done BEFORE publishing the surprise so the event channel below (a signal, not a world-percept,
                    // and re-sampler-less) is published fresh and not immediately withheld.
                    Dwar.I.invalidatePercepts();
                    Dwar.I.publish(SURPRISE_CHANNEL,
                        Fresh.now("surprise on " + e.tool + " (" + e.note + ")", "sanchalan", 1.0));
                    // BRAIN-AUDIT #3: the surprise now has an EFFERENT — it arms the gate's relevance-filtered
                    // circuit-breaker for this tool, so the next remembered plan that relies on it is re-validated
                    // (re-planned) instead of executed blind (Part 07 §11 L158; Part 19 §11 L107; see Dwar.armBreak).
                    Dwar.I.armBreak(e.tool);
                } catch (Exception ex) { Fault.note("sanchalan:dwar", ex); }
                // PHASE 5 — the prediction error IS the ACh/NE source (BRAIN-ROADMAP §D Phase 5 dep; Part 02 §3
                // "surprise broadcast": a surprising outcome raises ACh — sample more, learn faster — and NE —
                // arousal/reorient). This is the Phase-4→Phase-5 link: a genuine error signal now retunes gain.
                // Best-effort; a disabled Bhaav no-ops, so it never changes the degraded path.
                try { if (bhaav != null) bhaav.set(Bhaav.Signal.error(e.magnitude)); } catch (Exception ex) { Fault.note("sanchalan:bhaav", ex); }
            }
        } catch (Exception ex) { Fault.note("sanchalan:correct", ex); }
    }

    // ============================= observe: the engine's single call =============================

    /**
     * The one call the tool loop makes AFTER a step's terminal outcome: compare + correct + emit the per-step
     * trace line (predicted vs actual + signed error), and the REORIENT when the error is large. A
     * {@link Prediction#none()} (degraded / disabled) is a no-op so the step is unaffected. Never throws.
     */
    public Error observe(Prediction pred, int step, boolean ok, String err) {
        if (pred == null || !pred.predicted) return null;
        try {
            long latencyMs = Math.max(0, (System.nanoTime() - pred.startNs) / 1_000_000);
            Error e = compare(pred, ok, latencyMs);
            correct(e);
            String line = traceLine(step, pred, e);
            System.out.println(line);
            try { traceSink.accept(line); } catch (Exception ignore) {}
            return e;
        } catch (Exception ex) { Fault.note("sanchalan:observe", ex); return null; }
    }

    // ============================= pure helpers (unit-testable) =============================

    /** the context key a prediction/error is filed under - the atomic skill (the tool name). Part 07 §11
     *  "represent context richly so the error lands on the right context"; the tool is that unit here. */
    public static String contextKey(String tool) { return tool == null ? "" : tool.strip(); }

    /** true when a tool's successful effect is an expected observable change (so a resulting change is
     *  reafferent - self-caused, not news): opening/closing an app, navigating the browser, playing media,
     *  driving the desktop, or mutating a file. Deterministic + word-bounded, like {@link Kalpana}. */
    public static boolean isSelfCausing(String tool) {
        if (tool == null) return false;
        String t = tool.toLowerCase(Locale.ROOT);
        return SELF_CAUSING.contains(t)
            || t.startsWith("fs.") && !t.equals("fs.read") && !t.equals("fs.list") && !t.equals("fs.find") && !t.equals("fs.grep");
    }
    private static final java.util.Set<String> SELF_CAUSING = java.util.Set.of(
        "app.open", "app.close", "web.open", "youtube.play", "video.show", "photo.show",
        "desktop.act", "desktop.commit", "download", "doc.create", "self.compile", "media.edit",
        "image.generate", "video.generate", "notes", "input", "ui");

    /**
     * Reafference test (Part 07/13), expressed over {@link Fresh#changedFrom}: a change in a percept that
     * <i>we</i> caused ({@code selfCaused}) is reafferent and must be CANCELLED - not reported as a surprising
     * external event; a change we did <i>not</i> cause is exafferent - genuine news. This is how "Vyom opened
     * an app → the front app changed" is told apart from "the user opened an app". Pure + static.
     *
     * @return true when the change should be cancelled (reafferent); false when it is news or there was no change.
     */
    public static boolean reafferent(Fresh<String> before, Fresh<String> after, boolean selfCaused) {
        if (before == null || after == null || !after.present()) return false;
        boolean changed = after.changedFrom(before.value());
        return changed && selfCaused;
    }

    /** the salience a surprise of graded magnitude raises on Dhyaan's one priority field: a surprise is
     *  maximally relevant (relevance 1.0), so the field is {@code priority(base + magnitude, 1.0)}. */
    public static double surpriseSalience(double magnitude) {
        return Dhyaan.priority(clamp01(REORIENT_BASE + clamp01(magnitude)), 1.0);
    }

    // ============================= model learning + persistence =============================

    /**
     * PHASE 5 (BRAIN-ROADMAP §D Phase 5; Part 02 §8 "ACh sets the learning rate / speed of memory update") —
     * the effective success-learning rate, tuned by {@link Bhaav} ACh: under novelty / uncertainty / a
     * prediction-error spike (ACh ↑) the forward model learns FASTER from the new evidence; when ACh is low it
     * updates more conservatively. <b>Neutral-gain parity (§E.4):</b> at the resting ACh level (0.5) the gain is
     * exactly 1.0, so this returns {@link #SUCCESS_LR} unchanged — byte-identical to pre-Phase-5 behaviour and
     * to every Phase-4 test. Per-consumer opt-in: Sanchalan reads the bus; it is not pushed to. Bounded in [lo,hi].
     */
    double effectiveSuccessLr() {
        double ach = bhaav == null ? Bhaav.NEUTRAL : bhaav.ach();
        double lr = SUCCESS_LR * Bhaav.gain(ach, ACH_LR_SPAN);   // ach 0.5 → ×1.0 (parity); Phase 8 span 0.8: 1.0 → ×1.8; 0 → ×0.2
        return lr < 0.05 ? 0.05 : (lr > 0.6 ? 0.6 : lr);
    }

    private void updateModel(String tool, boolean ok, long latencyMs) {
        if (tool == null || tool.isBlank()) return;
        Stat st = model.computeIfAbsent(tool, k -> new Stat());
        double fastLr = effectiveSuccessLr();   // ACh-tuned (neutral ⇒ SUCCESS_LR exactly, §E.4)
        double slowLr = 0.05; // The slow adapter learns weakly (Part 07 §8)
        synchronized (st) {
            int n = st.samples + 1;
            double obs = ok ? 1.0 : 0.0;
            // BRAIN-AUDIT #5: Genuine two-rate learner. Stop prior wipe.
            // Part 07 §8: "Two learners running at once: a fast process that learns strongly but forgets quickly; a slow process that learns weakly but retains."
            // Part 07 §11 lists "catastrophic overwrite" as mistake #3.
            st.fastRate = st.fastRate + fastLr * (obs - st.fastRate);
            st.slowRate = st.slowRate + slowLr * (obs - st.slowRate);
            st.samples = n;
            if (latencyMs > 0) {
                if (st.latSamples == 0) { st.latMean = latencyMs; st.latVar = 0; }
                else {
                    double d = latencyMs - st.latMean;
                    st.latMean += LAT_LR * d;
                    st.latVar = (1 - LAT_LR) * (st.latVar + LAT_LR * d * d);   // EMA variance
                }
                st.latSamples++;
            }
        }
        persistSoon();
    }

    // ============================= persistence (BRAIN-AUDIT R5) =============================
    //
    // R5: save() used to rewrite model.tsv on EVERY tool step, synchronously on the step's thread — hot-path disk I/O
    // the latency invariant (§E.1 "anything that would add hot-path I/O is pushed behind a precondition") forbids. The
    // file holds only the SLOW adapter (load() resets the fast one to it): Part 07 §11 L155 "Keep a fast adapter (this
    // session) and a slow adapter (consolidated over days)" — and the slow one moves 5% per observation (§8 L118-120
    // "a slow process that learns weakly but retains"). Persisting it per step buys nothing at its timescale, so the
    // write is DEBOUNCED onto a background daemon: the first change arms one write SAVE_DEBOUNCE_MS later, and every
    // step inside that window rides the same write. A clean exit flushes (shutdown hook on the live instance); a hard
    // crash loses at most one window of slow-adapter nudges. Reversible: VYOM_SANCHALAN_SAVE_MS=0 restores the legacy
    // write-every-step.

    /** the debounce window (ms) between the first unsaved model change and its write; 0 = legacy write-every-step. */
    static final long SAVE_DEBOUNCE_MS = Env.l("VYOM_SANCHALAN_SAVE_MS", 2_000L);
    private volatile long saveDebounceMs = SAVE_DEBOUNCE_MS;
    private final AtomicBoolean dirty = new AtomicBoolean(false);
    private final AtomicBoolean flushArmed = new AtomicBoolean(false);
    private final AtomicLong writes = new AtomicLong(0);
    private static final ScheduledExecutorService SAVER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "vyom-sanchalan-save");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });

    /** mark the model changed and arm ONE background write for the window (no I/O on the calling thread). */
    private void persistSoon() {
        long ms = saveDebounceMs;
        if (ms <= 0) { save(); return; }                       // legacy: write on every step
        dirty.set(true);
        if (flushArmed.compareAndSet(false, true)) {
            try { SAVER.schedule(() -> { flushArmed.set(false); flush(); }, ms, TimeUnit.MILLISECONDS); }
            catch (RejectedExecutionException e) { flushArmed.set(false); flush(); }
        }
    }

    /** write the model now if it changed since the last write (the debounce timer, the shutdown hook, tests). */
    public void flush() { if (dirty.getAndSet(false)) save(); }

    /** how many times this instance has written model.tsv (observability + tests). */
    long writes() { return writes.get(); }

    /** test seam: set this instance's debounce window (0 = legacy write-every-step). */
    void setSaveDebounceForTest(long ms) { this.saveDebounceMs = ms; }

    /** a tool's learned success estimate (for tests / inspection), or the prior when unseen. */
    public double successRate(String tool) {
        Stat st = model.get(tool);
        return st == null || st.samples == 0 ? PRIOR_SUCCESS : clamp01(st.fastRate);
    }
    /** how many times a tool has been observed (for tests / inspection). */
    public int samples(String tool) { Stat st = model.get(tool); return st == null ? 0 : st.samples; }

    private String traceLine(int step, Prediction p, Error e) {
        StringBuilder sb = new StringBuilder("SANCHALAN n=").append(step)
            .append(" tool=").append(p.tool)
            .append(" risk=").append(p.risk)
            .append(" pred=").append(fmt(p.expectedSuccess)).append("(c").append(fmt(p.confidence)).append(")")
            .append(" got=").append(e.ok ? "OK" : "FAIL")
            .append(" rpe=").append(signed(e.signedRpe))
            .append(" err=").append(fmt(e.magnitude))
            .append(" lat=").append(e.latencyMs).append("ms");
        if (e.reafferenceCancelled) sb.append(" REAFFERENT(self-caused→cancelled)");
        if (e.late) sb.append(" LATE(>").append(p.expectedLatencyMs + p.latencyWindowMs).append("ms)");
        if (e.surprising) sb.append(" REORIENT salience=").append(fmt(e.reorientSalience)).append(" (").append(e.note).append(")");
        return sb.toString();
    }

    private void load() {
        try {
            Path f = dir.resolve("model.tsv");
            if (!Files.exists(f)) return;
            for (String line : Files.readAllLines(f)) {
                if (line.isBlank()) continue;
                String[] p = line.split("\t");
                if (p.length < 5) continue;
                try {
                    Stat st = new Stat();
                    st.samples = Integer.parseInt(p[1]);
                    st.slowRate = Double.parseDouble(p[2]); // The slow adapter survives a reload
                    st.fastRate = st.slowRate;              // The fast adapter forgets quickly
                    st.latMean = Double.parseDouble(p[3]);
                    st.latVar = Double.parseDouble(p[4]);
                    st.latSamples = p.length > 5 ? Integer.parseInt(p[5]) : (st.latMean > 0 ? st.samples : 0);
                    model.put(p[0], st);
                } catch (NumberFormatException ignore) {}
            }
        } catch (IOException e) { System.out.println("  sanchalan load failed: " + e.getMessage()); }
    }

    private synchronized void save() {
        try {
            Files.createDirectories(dir);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Stat> en : model.entrySet()) {
                Stat s = en.getValue();
                sb.append(en.getKey()).append('\t').append(s.samples).append('\t').append(s.slowRate)
                  .append('\t').append(s.latMean).append('\t').append(s.latVar).append('\t').append(s.latSamples)
                  .append('\n');
            }
            AppDirs.writeAtomic(dir.resolve("model.tsv"), sb.toString());
            writes.incrementAndGet();
        } catch (IOException e) { System.out.println("  sanchalan save failed: " + e.getMessage()); }
    }

    private static double clamp01(double v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    private static String fmt(double v) { return String.format(Locale.ROOT, "%.2f", v); }
    private static String signed(double v) { return String.format(Locale.ROOT, "%+.2f", v); }
}
