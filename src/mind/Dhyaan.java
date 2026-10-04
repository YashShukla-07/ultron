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
     * <p>This is the one primitive the selecting faculties share: {@link Dwar#admit} releases the top-ranked
     * context and inhibits the rest (learned gating of the workspace, Part 06 §11 "the thalamus carries the
     * gate"); {@link Iccha} releases its single ask-first offer and inhibits the others; {@link Dharma} is the
     * NoGo veto on that release. Pure + static, so selection costs nothing and is fully unit-testable. */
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
     * Expected Value of Control (P13 "spend control where it pays"; BRAIN-ROADMAP §B.2) — the clean hook the
     * expensive checks ({@link Nirnay} re-triage, {@link Samiksha} verification, {@link Kalpana} simulation)
     * will gate on in Phase 5: run when confidence is low, stakes are high, or the action is irreversible;
     * skip on trivial turns. The two inputs are {@code stakes} (how much this moment matters — Dhyaan's
     * salience) and {@code confidence} (how sure Vyom is — Ahamkara), both 0..1.
     *
     * <p><b>Phase 2 is a seam only (scope item 4): neuromodulation is NOT wired yet.</b> This returns a value
     * in 0..1, but the live answer path does not yet consult it — Phase 5 ({@code Bhaav}) will set the spend
     * threshold from NE/ACh and route {@code Samiksha}/{@code Nirnay} through it. Kept here, pure + static and
     * tested, so the hook exists and is honest about doing nothing live yet. */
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
     *  doubt) falls below it; a substantial or doubtful turn clears it (no quality regression). */
    public static final double SPEND_THRESHOLD = 0.05;

    /**
     * The Bhaav-tuned EVC spend threshold (BRAIN-ROADMAP §D Phase 5; Part 02 §3 ACh "cue detection / sample
     * more"). Under ACh (novelty / uncertainty / a prediction-error spike) the bar FALLS, so Vyom verifies more
     * readily ("sample more"); when ACh is low it spends the check more sparingly. <b>Neutral-gain parity
     * (§E.4):</b> at the resting ACh level the gain is exactly 1.0, so this returns {@link #SPEND_THRESHOLD}
     * unchanged. Bounded to a sane band. */
    public static double spendThreshold() {
        double t = SPEND_THRESHOLD * Bhaav.gain(Bhaav.I.ach(), -0.5);   // ach↑ → lower bar → check more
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
}
