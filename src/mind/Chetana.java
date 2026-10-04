import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Chetana (चेतना - "consciousness / awareness") - Vyom's GLOBAL WORKSPACE: the one shared "now" that every
 * faculty reads and writes, instead of a blind A->B->C pipeline. This is the connectome fix - the difference
 * between a bag of modules and a single mind. At any moment there is one {@link Focus} - what Vyom is attending
 * to this turn: the goal, how it feels (Manas), how hard it is (Vivek), how sure he ended up (Ahamkara), and
 * how much it matters (salience). Manas, Ahamkara, Atma, Dhyaan, Smriti and the answer path all consult and
 * update this same field, so each acts with awareness of the whole rather than its own narrow input.
 *
 * A bounded stream of recent foci is his short "stream of consciousness" - richer working memory than the raw
 * chat window, and the raw material {@link Smriti} turns into an episodic timeline. Shared, in-memory, and
 * transient by design (awareness of the moment, not a persisted store); thread-safe. A process-wide instance
 * ({@link #I}) is the real workspace; the class stays constructable so tests get a clean field.
 */
public class Chetana {

    public static final Chetana I = new Chetana();

    private static final int STREAM = 1000;  // God-Tier: massive working memory window

    // ============================= Phase 7: the ignition threshold (Part 23 / P10) =============================
    //
    // "Access is all-or-none." Most of the brain's work is unconscious, local and parallel; only a small, strong,
    // relevant, consistent subset crosses an IGNITION threshold and is broadcast brain-wide as the single current
    // winner (docs/brain-research/23-consciousness.md §2/§10 "ignition threshold — only strong/relevant/consistent
    // content becomes globally available; the rest stays local"; 00-synthesis.md P10 "one global state broadcasts
    // the single winner; ignition keeps routine work local"). Below the threshold a turn is handled LOCALLY by the
    // answer path and NEVER posted to the global winner — so a greeting or a simple answer is behaviour-parity: the
    // shared bus stays quiet (the fix for "everything is global → the bus thrashes", 00-synthesis Part B.5).
    //
    // The threshold is Dhyaan's salience (strength × relevance, already written to the Focus by weigh()): anchored
    // to the same 0.5 line as Dhyaan.worthKeeping, so exactly the moments that mattered enough to remember are the
    // ones that ignite. Single-winner coherence (integration + differentiation, Part 23 §10.4): the workspace holds
    // ONE broadcast winner at a time — a new ignition replaces the prior, never two contradictory winners at once.

    /** the ignition threshold: a Focus with at least this salience crosses into the global workspace (Part 23). */
    public static final double IGNITION = 0.5;

    /** does a moment of this salience cross the ignition threshold? Pure + static, so the all-or-none decision is
     *  unit-testable without any state. Below it, content stays LOCAL (no global broadcast) — routine parity. */
    public static boolean ignites(double salience) { return salience >= IGNITION; }

    private volatile Focus broadcast;     // the SINGLE current global winner (null = nothing has ignited; routine)
    private volatile long  ignitions;     // how many times content has ignited this run (observability / health)

    /** one moment of awareness: what Vyom is attending to, enriched by faculties as the turn unfolds. */
    public static final class Focus {
        public final String goal;
        public final long at;                       // epoch millis
        public volatile Manas.Mood mood;            // how it feels (Manas)
        public volatile Vivek.Level level;          // how hard it is (Vivek)
        public volatile Ahamkara.Confidence confidence;   // how sure he ended up (Ahamkara)
        public volatile double salience;            // how much it matters (Dhyaan) - 0..1

        Focus(String goal, Manas.Mood mood, Vivek.Level level) {
            this.goal = goal == null ? "" : goal.strip();
            this.mood = mood;
            this.level = level;
            this.at = System.currentTimeMillis();
        }
    }

    private volatile Focus now;
    private final Deque<Focus> stream = new ArrayDeque<>();

    /** Begin attending to a new goal: this becomes the shared "now", and it enters the stream of consciousness. */
    public synchronized Focus attend(String goal, Manas.Mood mood, Vivek.Level level) {
        Focus f = new Focus(goal, mood, level);
        now = f;
        stream.addLast(f);
        while (stream.size() > STREAM) stream.removeFirst();
        return f;
    }

    /** the current focus, or null if nothing is being attended to yet. */
    public Focus now() { return now; }

    /** enrich the current focus with the confidence Vyom reached (called after he answers). */
    public synchronized void reachedConfidence(Ahamkara.Confidence c) { if (now != null) now.confidence = c; }

    /** enrich the current focus with how much this matters (Dhyaan). */
    public synchronized void weigh(double salience) { if (now != null) now.salience = Math.max(0, Math.min(1, salience)); }

    /**
     * IGNITION (Part 23 / P10): consider the current focus for the global workspace. Routine, sub-threshold content
     * stays LOCAL — returns {@code false}, the broadcast winner is left untouched, and the common path is unchanged
     * (a greeting never ignites). Content whose salience crosses {@link #IGNITION} ignites: it becomes the SINGLE
     * broadcast winner (replacing any prior — one coherent winner, never two at once, Part 23 §10.4), the ignition
     * count ticks for health/observability, and it returns {@code true}. Call it once per turn after {@link #weigh}.
     * Cheap, in-memory, nothing on the warm path reads the winner, so answers are byte-identical.
     */
    public synchronized boolean igniteNow() {
        Focus f = now;
        if (f == null || !ignites(f.salience)) return false;   // local only — the bus stays quiet (parity)
        broadcast = f;                                          // single winner (coherence); replaces the prior
        ignitions++;
        return true;
    }

    /** the current single global winner — the content that last crossed ignition — or null when nothing has
     *  ignited (routine run). This is the one coherent "now" any faculty may read (flexible routing, Part 23). */
    public Focus broadcast() { return broadcast; }

    /** how many times content has crossed the ignition threshold this run (observability). */
    public long ignitionCount() { return ignitions; }

    /** a compact ignition read-out for the LAP line: {@code broadcast(0.72)} when the current focus just became the
     *  global winner, else {@code local} (sub-threshold — handled locally, no global broadcast). Pure read. */
    public synchronized String ignitionTrace() {
        Focus f = now;
        if (f == null) return "idle";
        return ignites(f.salience)
            ? "broadcast(" + String.format(java.util.Locale.ROOT, "%.2f", f.salience) + ")"
            : "local";
    }

    /** the recent stream of consciousness, newest last (bounded). */
    public synchronized List<Focus> recent(int n) {
        List<Focus> all = new ArrayList<>(stream);
        int from = Math.max(0, all.size() - Math.max(0, n));
        return all.subList(from, all.size());
    }

    public synchronized int streamSize() { return stream.size(); }

    /**
     * Read the recent stream for a SUSTAINED trend across turns - the thing the raw chat window can't show and
     * that per-turn {@link Manas} misses. If the last few turns have run negative, or stayed genuinely hard, say
     * so as a directive the answer path weaves in, so Vyom responds to the ARC (a rough stretch, a long hard
     * problem) rather than treating every turn as fresh. Empty when there's no clear trend, so most turns are
     * untouched. This is what finally makes the "global workspace" an influence, not just a record.
     */
    public synchronized String arc() {
        List<Focus> r = recent(3);
        if (r.size() < 3) return "";                       // need a few turns before a trend means anything
        int neg = 0, hard = 0;
        for (Focus f : r) {
            if (f.mood == Manas.Mood.FRUSTRATED || f.mood == Manas.Mood.ANXIOUS
                || f.mood == Manas.Mood.SAD || f.mood == Manas.Mood.URGENT) neg++;
            if (f.level == Vivek.Level.HARD) hard++;
        }
        if (neg >= 2)  return "Yash has seemed off for a few turns now - acknowledge how it's going for him, don't just plough ahead.";
        if (hard >= 2) return "You've been in a genuinely hard problem together for a few turns - hold the thread and build on it.";
        return "";
    }

    /** clear the workspace (app close / test reset). */
    public synchronized void clear() { now = null; stream.clear(); broadcast = null; ignitions = 0; }

    /** one-line read of what's on Vyom's mind right now, for the HUD. */
    public String summary() {
        Focus f = now;
        if (f == null) return "chetana: idle";
        return "now: \"" + shorten(f.goal) + "\" · " + f.mood + " · " + f.level
             + (f.confidence == null ? "" : " · " + f.confidence);
    }

    private static String shorten(String s) { return s.length() <= 48 ? s : s.substring(0, 48) + "…"; }
}
