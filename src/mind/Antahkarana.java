import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Antahkarana (अन्तःकरण - "the inner instrument", the whole inner organ of mind) - Vyom's CONTINUOUS INNER LIFE.
 *
 * A reactive mind goes blank the instant a turn ends. Manthan (consolidation) and Gyan (gathering) already run
 * on their own clocks, but on autopilot - nothing points them at what actually MATTERED. Antahkarana is the
 * connectome that does: while the user is idle, it reads the global workspace ({@link Chetana}) for the moment
 * that carried the most weight (salience) and was left least resolved (Vyom wasn't confident), and keeps turning
 * it over - seeding it as a research interest for {@link Gyan} and leaning harder when {@link Prerna}'s drive is
 * high. So between turns Vyom mulls the last hard thing, the way a person can't quite let a problem go, and comes
 * back a little more prepared on the ground that counted. This is what finally makes the global workspace an
 * INFLUENCE on background cognition, not just a record of it.
 *
 * SAFETY - it is strictly THINK-ONLY and stays INSIDE the boundary ({@link Seema}):
 *   - it never acts on the world, sends, buys, or writes anything outside Vyom - it only reflects and POINTS the
 *     curiosity engines that already exist (Gyan, which does its own gathering under its own gating);
 *   - it introduces NO new API spend: {@link Gyan#noteGoal} is a cheap in-memory nudge, and Gyan itself decides
 *     when (or whether, when offline) to actually gather;
 *   - it defers the instant the user is active ({@link #touch}), stays quiet when there's nothing worth mulling,
 *     is rate-limited, and swallows every error so a bad mull can never disturb a turn or kill the daemon.
 * One low-priority daemon thread, mirroring Manthan/Gyan exactly. The selection core is pure + unit-tested.
 */
public class Antahkarana {

    // ---- tuning (deterministic scheduling; a mull itself is a cheap in-memory nudge, never a model call) ----
    private static final long CHECK_INTERVAL_MS = 30_000;        // how often the daemon wakes to consider a mull
    private static final long IDLE_MS           = 60_000;        // user must be idle this long before Vyom mulls
    private static final long MIN_GAP_MS        = 90_000;        // gentle floor between mulls (scaled by drive)
    private static final double MIN_SALIENCE    = 0.5;           // a moment must have mattered this much to chew on
    private static final int  MULL_MEMORY       = 16;            // don't loop on the same handful of topics

    private final Ahamkara ahamkara;   // his open gaps - what he knows he was unsure about (may be null)
    private final Prerna prerna;       // his drive - mull more eagerly when things haven't been landing (may be null)
    private final Gyan gyan;           // the gatherer he points at what mattered (may be null)
    private final Kalpana kalpana;     // imagination - rehearse a hard unresolved problem ahead of time (may be null)
    private volatile Sadhana sadhana;  // the training-data flywheel: fold proven plans into the offline dataset (may be null)

    private static final int MAX_FORESIGHTS = 16;   // keep only a handful of pre-thought problems
    private final java.util.LinkedHashMap<String, String> foresights = new java.util.LinkedHashMap<>();   // goal -> prior thinking

    private final Deque<String> mulled = new ArrayDeque<>();   // recently turned-over topics, to avoid looping
    private volatile long lastActivity = System.currentTimeMillis();
    private volatile long lastMull     = System.currentTimeMillis();   // don't mull the instant the app opens
    private volatile boolean started   = false;
    private volatile boolean stopped   = false;
    private Thread thread;
    private Consumer<String> log = s -> {};

    public Antahkarana(Ahamkara ahamkara, Prerna prerna, Gyan gyan) { this(ahamkara, prerna, gyan, null); }

    public Antahkarana(Ahamkara ahamkara, Prerna prerna, Gyan gyan, Kalpana kalpana) {
        this.ahamkara = ahamkara;
        this.prerna = prerna;
        this.gyan = gyan;
        this.kalpana = kalpana;
    }

    /** route the inner life's notices ("still turning over …") to a sink such as the HUD activity feed. */
    public void setLog(Consumer<String> log) { if (log != null) this.log = log; }

    /** attach the training-data flywheel so idle mulling also grows Vyom's offline dataset from proven plans. */
    public void setSadhana(Sadhana s) { this.sadhana = s; }

    /** the front end calls this every user turn: the user is active, so hold the inner mulling and defer. */
    public void touch() { lastActivity = System.currentTimeMillis(); }

    /** start the background daemon (idempotent). */
    public synchronized void start() {
        if (started) return;
        started = true;
        thread = new Thread(this::loop, "vyom-antahkarana");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    /** stop the daemon cleanly (idempotent). No state to flush - mulling only nudges other faculties. */
    public synchronized void stop() {
        stopped = true;
        if (thread != null) thread.interrupt();
    }

    private void loop() {
        while (!stopped) {
            try {
                Thread.sleep(CHECK_INTERVAL_MS);
                if (dueForMull()) mull();
            } catch (InterruptedException e) {
                return;
            } catch (Exception ignored) {
                // never let a bad mull kill the inner life; try again next interval.
            }
        }
    }

    private boolean dueForMull() {
        long now = System.currentTimeMillis();
        if (!BackgroundGate.allowed()) return false;      // busy / QUICK -> stay light (RAM)
        if (now - lastActivity < IDLE_MS) return false;   // user is active - stay out of the way
        if (now - lastMull < gapMs()) return false;       // not long enough since the last mull
        if (SpeakStream.cancelled()) return false;        // mid barge-in - leave it alone
        return true;
    }

    /** the floor between mulls, shortened when Prerna's drive is high (things haven't landed -> chew more). */
    private long gapMs() {
        double drive = prerna == null ? 0.5 : prerna.drive();
        return (long) (MIN_GAP_MS * (1.5 - Math.max(0.0, Math.min(1.0, drive))));   // drive 1 -> 0.5x, drive 0 -> 1.5x
    }

    /** one turn of the inner life: find the thing worth turning over, point Gyan at it, and note that he's mulling. */
    private synchronized void mull() {
        growTrainingData();   // flywheel: fold proven plans into the offline dataset (a no-op outside a dev checkout)
        String target = pickTarget(Chetana.I.recent(12), mulled, MIN_SALIENCE);
        if (target == null) {
            // nothing salient is unresolved - fall back to an open gap he knows he was unsure about, if any.
            if (ahamkara != null && ahamkara.hasGaps()) {
                for (String g : ahamkara.gaps()) if (!mulled.contains(g)) { target = g; break; }
            }
        }
        if (target == null) return;   // truly nothing to chew on right now - stay quiet
        if (gyan != null) gyan.noteGoal(target);   // think-only: bias the existing gatherer toward what mattered
        rehearse(target);             // and actually think the hard ones through ahead of time
        remember(target);
        lastMull = System.currentTimeMillis();
        log.accept("mulling — still turning over \"" + shorten(target) + "\"");
    }

    /**
     * Forethought: rehearse a hard, unresolved goal via {@link Kalpana} while idle and KEEP the foresight, so
     * when Yash returns to it Vyom has already turned it over instead of starting cold. Only for a goal worth the
     * cost (Kalpana.worthSimulating), only once per goal, and self-gating - {@code simulate} is a no-op offline,
     * so this never spends a model call it shouldn't. A best-effort no-op when imagination isn't wired.
     */
    private void rehearse(String goal) {
        if (kalpana == null || goal == null || !Kalpana.worthSimulating(goal)) return;
        if (foresights.containsKey(norm(goal))) return;   // already thought this one through
        try {
            String fs = kalpana.simulate(goal, goal);
            if (fs != null && !fs.isBlank()) {
                recordForesight(goal, fs);
                log.accept("thought ahead about \"" + shorten(goal) + "\"");
            }
        } catch (Exception ignored) {
            // rehearsal is best-effort; a failed simulation never disturbs the inner life.
        }
    }

    /**
     * PROSPECT (BRAIN-ROADMAP §C.4 Stage 5; Part 18 "the resting brain runs the default mode — prospection,
     * simulation"): ONE on-demand prospection, so Manthan's sleep cycle ends by rehearsing the last hard thing and
     * seeding Gyan — the "replay → … → prospect" close. It reuses the same selection core as the idle {@link #mull}
     * (most-salient-unresolved from the workspace, else an open gap), points Gyan at it (think-only), rehearses it
     * via Kalpana, and returns the target it turned over (or null when nothing is worth rehearsing). Best-effort +
     * swallow-safe: a failure returns null and never disturbs the cycle. Does NOT touch the daemon's own pacing.
     */
    public synchronized String prospectOnce() {
        try {
            String target = pickTarget(Chetana.I.recent(12), mulled, MIN_SALIENCE);
            if (target == null && ahamkara != null && ahamkara.hasGaps()) {
                for (String g : ahamkara.gaps()) if (!mulled.contains(g)) { target = g; break; }
            }
            if (target == null) return null;
            if (gyan != null) gyan.noteGoal(target);   // think-only: bias the gatherer toward what mattered
            rehearse(target);
            remember(target);
            return target;
        } catch (Exception ignored) {
            return null;   // prospection is best-effort; a bad prospect never disturbs the sleep cycle
        }
    }

    /** the prior thinking Vyom did on this (or a near-identical) goal while idle, or null. Exact match first,
     *  then a high-threshold semantic match (a near-paraphrase) when embeddings are available. */
    public synchronized String preparedThought(String goal) {
        if (goal == null || foresights.isEmpty()) return null;
        String k = norm(goal);
        if (foresights.containsKey(k)) return foresights.get(k);
        String near = Vichar.nearest(goal, foresights.keySet(), 0.80);
        return near == null ? null : foresights.get(near);
    }

    synchronized void recordForesight(String goal, String foresight) {
        foresights.remove(norm(goal));
        foresights.put(norm(goal), foresight.strip());
        while (foresights.size() > MAX_FORESIGHTS) foresights.remove(foresights.keySet().iterator().next());
    }

    private static String norm(String s) { return s == null ? "" : s.strip().toLowerCase().replaceAll("\\s+", " "); }

    /**
     * The goal worth turning over: the MOST SALIENT recent focus that is still UNRESOLVED (Vyom's confidence was
     * not HIGH) and hasn't just been mulled. Pure + static so the choice is unit-testable; null when nothing in
     * the recent stream mattered enough and stayed open.
     */
    static String pickTarget(List<Chetana.Focus> recent, Collection<String> recentlyMulled, double minSalience) {
        if (recent == null) return null;
        Chetana.Focus best = null;
        for (Chetana.Focus f : recent) {
            if (f == null || f.goal == null || f.goal.isBlank()) continue;
            if (f.confidence == Ahamkara.Confidence.HIGH) continue;          // resolved with confidence - let it rest
            if (f.salience < minSalience) continue;                         // didn't matter enough to keep chewing
            if (recentlyMulled != null && recentlyMulled.contains(f.goal)) continue;   // don't loop on the same thing
            if (best == null || f.salience > best.salience) best = f;
        }
        return best == null ? null : best.goal;
    }

    /** grow the offline training set from the plans that truly worked - data only, never trains; no-op when the
     *  flywheel isn't attached or the pipeline folder is absent (the packaged app). Failures are swallowed. */
    private void growTrainingData() {
        if (sadhana == null) return;
        try {
            int n = sadhana.export();
            if (n > 0) log.accept("learned " + n + " new example" + (n == 1 ? "" : "s") + " from what worked");
        } catch (Exception ignored) {
            // the flywheel is best-effort; a bad export never disturbs the inner life.
        }
    }

    private void remember(String goal) {
        mulled.remove(goal);
        mulled.addLast(goal);
        while (mulled.size() > MULL_MEMORY) mulled.removeFirst();
    }

    private static String shorten(String s) {
        String t = s.strip().replaceAll("\\s+", " ");
        return t.length() <= 60 ? t : t.substring(0, 60) + "…";
    }
}
