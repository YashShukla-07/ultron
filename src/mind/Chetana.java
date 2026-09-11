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

    /** the process-wide shared workspace - the single field the whole mind attends to. */
    public static final Chetana I = new Chetana();

    private static final int STREAM = 50;   // how many recent foci to keep as the stream of consciousness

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
    public synchronized void clear() { now = null; stream.clear(); }

    /** one-line read of what's on Vyom's mind right now, for the HUD. */
    public String summary() {
        Focus f = now;
        if (f == null) return "chetana: idle";
        return "now: \"" + shorten(f.goal) + "\" · " + f.mood + " · " + f.level
             + (f.confidence == null ? "" : " · " + f.confidence);
    }

    private static String shorten(String s) { return s.length() <= 48 ? s : s.substring(0, 48) + "…"; }
}
