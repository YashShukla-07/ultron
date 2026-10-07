import java.util.ArrayList;
import java.util.List;

/**
 * Dhyaan (ध्यान - "attention / focus") - Vyom's salience faculty: how much something deserves focus right now,
 * and how much it is worth holding onto. A brain isn't a flat recorder - it weights. An emotionally-charged or
 * genuinely hard moment burns in; idle small talk washes over. Dhyaan is that weighting, as one number.
 *
 * {@link #salience} scores a moment 0..1 from what really shapes attention: how hard it is (Vivek), how it feels
 * (Manas) - the emotion->memory wire, since a stressed or urgent turn should stick - and explicit emphasis in
 * the words ("important", "remember this"). That score is written into the {@link Chetana} workspace so every
 * faculty shares it, and it decides what {@link Smriti} keeps - so what Vyom remembers is what mattered, not
 * everything. Pure + static and deterministic, so attention costs nothing and is fully testable.
 */
public class Dhyaan {

    /** explicit "this matters" cues from the user - a strong pull on attention and memory. */
    private static final List<String> EMPHASIS = List.of(
        "important", "remember this", "remember that", "don't forget", "dont forget", "critical",
        "crucial", "urgent", "note this", "key point", "make sure", "!!!", "pay attention", "this matters");

    /** how much this moment deserves focus / is worth remembering, 0..1. Pure + static, word-bounded. */
    public static double salience(String text, Manas.Mood mood, Vivek.Level level) {
        double s = 0.20;   // baseline
        if (level == Vivek.Level.HARD) s += 0.30;
        else if (level == Vivek.Level.MEDIUM) s += 0.15;
        if (mood == Manas.Mood.URGENT || mood == Manas.Mood.FRUSTRATED
            || mood == Manas.Mood.ANXIOUS || mood == Manas.Mood.SAD) s += 0.35;   // strong feeling burns in
        else if (mood == Manas.Mood.GRATEFUL || mood == Manas.Mood.HAPPY) s += 0.15;
        if (text != null) {
            String t = text.toLowerCase();
            if (Words.hasAny(t, EMPHASIS)) s += 0.30;
            if (!t.isBlank() && t.split("\\s+").length >= 12) s += 0.10;   // a substantive ask, not a quip
        }
        return s < 0 ? 0 : (s > 1 ? 1 : s);
    }

    /** a moment salient enough to hold onto in the episodic timeline. */
    public static boolean worthKeeping(double salience) { return salience >= 0.5; }

    /**
     * The one priority value a contribution carries into the gate ({@link Dwar}): bottom-up {@code salience}
     * fused with top-down {@code relevance}. Research: P5 "one priority field, read by all; relevance gates
     * salience" (00-synthesis §5; Part 15 - a single parietal priority map fuses salience with relevance, and
     * a salient-but-irrelevant item is actively suppressed). Dhyaan owns this field; the gate reads it.
     *
     * <p><b>Phase 2 (BRAIN-ROADMAP §D Phase 2) — this field is now ACTIVE:</b> {@link Dwar#admit} sorts
     * contributions by this priority, applies a salience threshold, and budgets the turn (top-N), so a
     * loud-but-irrelevant item is <i>suppressed</i>, not merely out-competed (the notification/keyword-hijack
     * fix, Part 19). Urgent affect ({@link Manas.Mood#URGENT}) enters the field as a salience term via
     * {@link #salience} (not just a tone directive), so a genuinely urgent moment raises the whole field.
     * Pure + static, clamped to 0..1. */
    public static double priority(double salience, double relevance) {
        double s = salience  < 0 ? 0 : (salience  > 1 ? 1 : salience);
        double r = relevance < 0 ? 0 : (relevance > 1 ? 1 : relevance);
        return s * r;
    }

    // ============================= basal-ganglia selection (Part 06) =============================

    /**
     * Select-one-inhibit-rest over a scored candidate set — the basal-ganglia action-selection rule
     * (Part 06 §10.1 "the default is 'no' for everything; release one option and actively suppress its
     * competitors: winner-take-all with a tonic veto"; §11 "Selection should release one and inhibit the
     * rest, so the agent doesn't do two conflicting things or speak in two voices"). Returns the index of the
     * single highest-priority candidate, or -1 when the set is empty or every candidate is at/below zero
     * (nothing clears the default veto). Ties resolve to the first (stable), so selection is deterministic.
     *
     * <p><b>Who selects through it (BRAIN-AUDIT R4 — this javadoc used to name callers that never called it).</b>
     * {@link Antahkarana#pickTarget} releases the ONE unresolved concern the default-mode network mulls (Part 06 §4
     * "action-selection … for movements, thoughts and goals"). {@link Dwar#admit} applies the same rule over the same
     * field but reads it through {@link #rank} (top-N under a budget — {@code budget 1} is exactly select-one, as the
     * power reflex's reflex-vs-deliberate bid uses it). {@code Iccha.offer} releases one ask-first offer by a fixed
     * cascade (grounded offer → strongest habit) with {@code Dharma.conflicts} as its NoGo veto — select-one in
     * effect, but NOT through this primitive (a field-driven re-wire was deferred in PHASE2-LOG to protect working
     * behaviour). Pure + static, so selection costs nothing and is fully unit-testable. */
    public static int selectOne(double[] priorities) {
        if (priorities == null) return -1;
        int best = -1; double top = 0.0;   // 0 = the default veto: a candidate must be strictly > 0 to be released
        for (int i = 0; i < priorities.length; i++) {
            if (priorities[i] > top) { top = priorities[i]; best = i; }
        }
        return best;
    }

    /** the indices of a scored set ordered by priority, highest first (stable on ties) — the ranked read-out
     *  of the one priority field that {@link Dwar#admit} walks to admit the top-N and suppress the rest. Pure. */
    public static List<Integer> rank(double[] priorities) {
        List<Integer> order = new ArrayList<>();
        if (priorities == null) return order;
        for (int i = 0; i < priorities.length; i++) order.add(i);
        // stable sort by priority desc: Integer indices, comparator compares the scores they point at.
        order.sort((a, b) -> Double.compare(priorities[b], priorities[a]));
        return order;
    }

    // ============================= EVC seam (P13) — Phase 5 plugs in here =============================

    /**
     * Expected Value of Control (P13 "spend control where it pays"; BRAIN-ROADMAP §B.2): spend an expensive check
     * when stakes are high or confidence is low; skip it on a trivial turn. The two inputs are {@code stakes} (how
     * much this moment matters — Dhyaan's salience) and {@code confidence} (how sure Vyom is — Ahamkara), both 0..1.
     *
     * <p><b>Live consumers (born a Phase-2 seam; wired in Phase 5 — BRAIN-AUDIT R3 corrected a stale note here
     * that still called it an unconsulted seam).</b>
     * <ul>
     *   <li>{@code AskTool} <b>gates the {@link Samiksha} cross-check</b> on it: {@link #worthSpending}{@code (stakes,
     *       conf, }{@link #spendThreshold()}{@code )}, and that bar is read from the live {@link Bhaav} bus — ACh lowers
     *       it so Vyom checks more under novelty; NE does not move it at the shipped span 0 ({@link #SPEND_NE_SPAN},
     *       BRAIN-AUDIT #4); at the resting levels it is exactly {@link #SPEND_THRESHOLD}.</li>
     *   <li>{@link Nirnay} <b>records</b> it in the triage trace ({@code evc=} on the LAP line) but escalates on its
     *       ambiguity score vs its own Bhaav-tuned {@code escalationThreshold()} (BRAIN-AUDIT #10), not on this value.</li>
     *   <li>{@link Kalpana}'s simulation does <b>not</b> read it: it is gated by its own irreversibility check (a
     *       GRAVE step in a multi-step plan) — the "irreversible action" leg of P13.</li>
     * </ul>
     * Pure + static and unit-tested; the live wiring is pinned by {@code Phase5Tests} and {@code AuditR3EvcCommentTests}. */
    public static double expectedValueOfControl(double stakes, double confidence) {
        double s = stakes     < 0 ? 0 : (stakes     > 1 ? 1 : stakes);
        double c = confidence < 0 ? 0 : (confidence > 1 ? 1 : confidence);
        // value of spending effort rises with stakes and with DOUBT (1 - confidence): a high-stakes,
        // low-confidence turn is where a re-check pays; a trivial, confident turn is where it is wasted.
        return s * (1.0 - c);
    }

    // ===================== Phase 5: the EVC gate, now WIRED (P13; §D Phase 5 scope item 3) =====================

    /** the neutral spend threshold an expensive check (Samiksha verification) must clear in EVC to run — the
     *  bar at the resting {@link Bhaav} level. Tuned so only a genuinely TRIVIAL turn (low stakes AND no real
     *  doubt) falls below it; a substantial or doubtful turn clears it (no quality regression).
     *
     *  <p><b>Phase 8 (BRAIN-ROADMAP §D Phase 8; env {@code VYOM_SPEND_THRESHOLD}).</b> Deliberately HELD at
     *  {@code 0.05}: the deterministic EVC sweep (Phase8Telemetry) shows 0.05 already SKIPS every trivial turn
     *  (EVC ≈ 0.02) while RUNNING every careful one — the hard high-stakes turn lands at EVC ≈ 0.06, so raising
     *  the bar to 0.07 would wrongly skip it (a quality regression the "no quality drop" acceptance forbids).
     *  (The Phase-8 "FAST win via NE urgency" was withdrawn by BRAIN-AUDIT #4 — see {@link #SPEND_NE_SPAN}.)
     *  Env-configurable so a user can still move it; the OLD/shipped value is 0.05. */
    public static final double SPEND_THRESHOLD = Env.d("VYOM_SPEND_THRESHOLD", 0.05);

    /** <b>NE→EVC coupling span — now OFF (shipped 0.0; BRAIN-AUDIT #4)</b> (env {@code VYOM_SPEND_NE_SPAN}; 0.4 =
     *  the withdrawn Phase-8 value). Phase 8 made NE RAISE the bar so Vyom verified LESS under arousal, citing
     *  "Part 02 §3 NE = faster, shallower, tighter focus" — a phrase the dossier does not contain. What Part 02 does
     *  say points the other way: NE means "the world changed, so throw out the model" (§10 L184) and "when
     *  observations break expectations, the system should drop held beliefs and re-sample the world" (§11 L201).
     *  It is NOT inverted here either, because the one NE bus also carries the battery-critical alarm (Part 03 §11
     *  L165), where more cross-checks would spend energy for no evidential reason; NE's supported efferent — the
     *  re-sample of held percepts — is implemented at the gate ({@link Dwar#invalidatePercepts}). A positive value
     *  restores the Phase-8 behaviour for an A/B on the Mac. */
    static final double SPEND_NE_SPAN = Env.d("VYOM_SPEND_NE_SPAN", 0.0);

    /**
     * The Bhaav-tuned EVC spend threshold (BRAIN-ROADMAP §D Phase 5/8; Part 02 §3). Under ACh (novelty /
     * uncertainty / a prediction-error spike) the bar FALLS, so Vyom verifies more readily ("sample more");
     * NE no longer moves it by default (BRAIN-AUDIT #4, {@link #SPEND_NE_SPAN}). <b>Neutral-gain parity (§E.4):</b> at the
     * resting ACh AND NE levels both gains are exactly 1.0, so this returns {@link #SPEND_THRESHOLD} unchanged.
     * Bounded to a sane band. Reads the global bus; {@link #spendThresholdFor} takes an explicit bus for tests. */
    public static double spendThreshold() { return spendThresholdFor(Bhaav.I); }

    /** the EVC spend bar for an explicit {@link Bhaav} (test seam; the live path uses {@link #spendThreshold}).
     *  ach↑ → lower bar → check more; NE: no effect at the shipped span 0 (BRAIN-AUDIT #4). Neutral ⇒ {@link #SPEND_THRESHOLD}. */
    public static double spendThresholdFor(Bhaav b) {
        double ach = b == null ? Bhaav.NEUTRAL : b.ach();
        double ne  = b == null ? Bhaav.NEUTRAL : b.ne();
        double t = SPEND_THRESHOLD * Bhaav.gain(ach, -0.5) * Bhaav.gain(ne, SPEND_NE_SPAN);
        return t < 0.02 ? 0.02 : (t > 0.25 ? 0.25 : t);
    }

    /**
     * EVC gate: should an expensive check RUN on this turn? (P13 "spend control where it pays"; §B.2 — Samiksha,
     * Nirnay re-triage, Kalpana simulation gate on expected value: run when stakes are high or confidence is low,
     * skip on trivial turns.) The two inputs are {@code stakes} (Dhyaan salience) and {@code confidence}
     * (Ahamkara, evidence-aware); the decision is {@code expectedValueOfControl(stakes, confidence) >= threshold}.
     * Pure + static, so the whole gate is unit-testable without a model. The {@code threshold} is
     * {@link #spendThreshold()} live (Bhaav-tuned), passed in here so the decision stays pure/testable. */
    public static boolean worthSpending(double stakes, double confidence, double threshold) {
        return expectedValueOfControl(stakes, confidence) >= threshold;
    }

    // ===================== Phase 7: the mode switch (the steering wheel) — Part 18/19 / P10 =====================
    //
    // The audit's core finding was "a strong engine with no steering wheel" — the brain's commonest failure class:
    // good networks, broken arbitration (19-brain-networks-switching.md §11). The fix is a dedicated, salience-driven
    // switch that OWNS which mode drives right now. Three modes, ANTICORRELATED (one at a time — Part 18 the DMN/CEN
    // toggle, Fox 2005; structurally enforced by this being a single enum):
    //   · TASK      — task-execution (CEN): focused on the user's request.
    //   · INTERNAL  — the default mode (DMN): idle consolidation / mulling / prospection (Antahkarana, Manthan).
    //   · REORIENT  — the transient attention-grab: a salient external event interrupting the default mode.
    //
    // Dhyaan owns the DECISION logic (salience → mode), kept PURE + static here so the switch is unit-testable without
    // state; Dwar.I holds the stateful arbiter (current mode, dwell, switch history) and calls these (19 §11 "the
    // salience layer only decides WHAT matters now, separate from the executive that acts"). The research names the
    // one real risk — a salience-driven switch can OSCILLATE (anxiety-like thrash) or get STUCK (rumination/ADHD-like
    // missed tasks); the mitigation is "transient switching with HYSTERESIS + an instrumented thrash detector"
    // (BRAIN-ROADMAP §E.4). The hysteresis lives in {@link #nextMode} (a non-salient flip is held until a minimum
    // dwell elapses); the failure modes are made observable by {@link #thrashing} / {@link #stuck}.

    public enum Mode { TASK, INTERNAL, REORIENT }

    /** the minimum a mode must hold before a NON-salient change may switch it away — the hysteresis that stops a
     *  wobble at a change-point from thrashing the switch (§E.4). A salient interrupt bypasses it (instant reorient,
     *  Part 18 "the default mode yields immediately to a salient interrupt"). */
    public static final long MIN_DWELL_MS = 2_000;

    /**
     * The switch rule (Part 19 §10 "a dedicated, transient switch that reassigns control on salient change"), pure +
     * static so every transition is deterministic and testable. Given the current mode and the two cheap signals —
     * is the user active, and did a salient external event just arrive — return the mode that should drive next:
     *
     * The asymmetry IS the hysteresis (engage fast, disengage slow — the thrash mitigation, §E.4):
     * <ul>
     *   <li><b>User active</b> → TASK, immediately, from any mode (responsiveness; engaging TASK suppresses the
     *       default mode — anticorrelation, Part 18). This is the direct INTERNAL→TASK flip the acceptance wants
     *       ("idle→active flips internal→task").</li>
     *   <li><b>Idle + a salient external event</b> (a reminder came due, an inbound message landed) → REORIENT: the
     *       transient attention-grab (the VAN circuit-breaker, Part 15/19), entered instantly — the default mode
     *       yields at once to a salient interrupt (Part 18) — but NOT yet full task engagement.</li>
     *   <li><b>Idle and quiet</b> → the default mode (DMN) re-engages: TASK/REORIENT → INTERNAL, but only once the
     *       current mode has held {@link #MIN_DWELL_MS} (hysteresis — don't dive into consolidation the instant a
     *       turn ends and a follow-up might still land). Below the dwell, hold the current mode.</li>
     * </ul>
     *
     * Anticorrelation is structural: the return is one mode, so TASK and INTERNAL can never be co-active (Part 18).
     */
    public static Mode nextMode(Mode current, boolean userActive, boolean salientInterrupt, long dwellMs) {
        if (current == null) current = Mode.INTERNAL;                 // the resting default is the DMN (Part 18)
        if (userActive) return Mode.TASK;                             // engage fast: active → task-execution (CEN)
        if (salientInterrupt && current != Mode.REORIENT) return Mode.REORIENT;   // instant yield to a salient event
        // idle + quiet: the default mode re-engages, but only after the hysteresis dwell (disengage slow)
        if (current == Mode.TASK || current == Mode.REORIENT)
            return dwellMs >= MIN_DWELL_MS ? Mode.INTERNAL : current;
        return Mode.INTERNAL;
    }

    /** two modes are ANTICORRELATED when one is TASK-positive and the other the (task-negative) default — the
     *  DMN↔CEN exclusion (Part 18, Fox 2005). Used by the arbiter's own test to prove the modes never co-activate. */
    public static boolean anticorrelated(Mode a, Mode b) {
        return (a == Mode.TASK && b == Mode.INTERNAL) || (a == Mode.INTERNAL && b == Mode.TASK);
    }

    /** the over-switching failure mode made observable (Part 19 §11 "over-switching = anxiety-like thrash"): more
     *  than {@code maxSwitches} transitions within {@code windowMs} is thrash. Pure over a ring of switch timestamps
     *  (epoch millis); counts only those inside the trailing window, so it is cheap and testable. */
    public static boolean thrashing(long[] switchTimes, long now, long windowMs, int maxSwitches) {
        if (switchTimes == null) return false;
        int recent = 0;
        for (long t : switchTimes) if (t > 0 && now - t <= windowMs) recent++;
        return recent > maxSwitches;
    }

    /** the stuck-mode failure (Part 19 §11 "stuck internal = rumination/missed tasks; stuck task = can't disengage"):
     *  a mode that has driven for longer than {@code maxDwellMs} without switching is stuck. Pure + static. */
    public static boolean stuck(long dwellMs, long maxDwellMs) { return dwellMs > maxDwellMs; }
}
