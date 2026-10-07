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
    private volatile Atma atma;        // his soul/identity, folded into the honest self-report (Phase 7; may be null)

    private static final int MAX_FORESIGHTS = 16;   // keep only a handful of pre-thought problems
    private final java.util.LinkedHashMap<String, String> foresights = new java.util.LinkedHashMap<>();   // goal -> prior thinking
    private final java.util.Map<String, Long> foresightAt = new java.util.HashMap<>();   // goal -> when it was formed (BRAIN-AUDIT #8: real tSensed)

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

    /** attach the soul so the reportable self-model ({@link #report}) can fold in honest identity (Phase 7). */
    public void setAtma(Atma a) { this.atma = a; }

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
                settleModeIfIdle();        // BRAIN-AUDIT #11 — keep the self-model honest even when WORK is gated
                if (dueForMull()) mull();
            } catch (InterruptedException e) {
                return;
            } catch (Exception ignored) {
                // never let a bad mull kill the inner life; try again next interval.
            }
        }
    }

    /**
     * BRAIN-AUDIT #11 — the self-model must not go stale. The idle→INTERNAL mode flip is STATE, not background WORK:
     * the actual mulling ({@link #growTrainingData}, pointing Gyan) is rightly gated by {@link BackgroundGate} (RAM
     * under QUICK/busy), but the MODE the self-report reads must still tell the truth. Previously the ONLY TASK→INTERNAL
     * flip lived inside {@link #mull} (behind that gate), so under QUICK the mode stayed TASK forever and the self-report
     * said "focused on what you're asking me" while the user was idle. So once the user has been quiet past the idle
     * horizon, let the arbiter re-engage the resting default REGARDLESS of the work gate (it still honours its own
     * hysteresis dwell). Part 18: "the default mode is ON when external demands fall away." Cheap, swallow-safe, no IO.
     */
    void settleModeIfIdle() {
        try {
            if (System.currentTimeMillis() - lastActivity < IDLE_MS) return;   // still active → leave TASK engaged
            Dwar.I.arbitrate(false, false);                                     // idle + quiet → resting default (DMN)
        } catch (Exception ignored) {}
    }

    /** test seam: backdate the last-activity clock so {@link #settleModeIfIdle} sees the user as idle (no sleeping). */
    void markIdleForTest() { lastActivity = System.currentTimeMillis() - IDLE_MS - 1000; }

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
        // Phase 7 — the mode switch (Part 18/19): a mull is the DEFAULT mode's work (DMN). The user is idle (dueForMull
        // enforced ≥60 s quiet), so engage INTERNAL mode — the arbiter flips TASK→INTERNAL once the hysteresis dwell
        // has passed, which it long since has. This is the anticorrelated counterpart to AskTool engaging TASK on a
        // live turn: consolidation/mulling runs only when task-execution is NOT (Fox 2005). Cheap, swallow-safe.
        try { Dwar.I.arbitrate(false, false); } catch (Exception ignored) {}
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

    // ===================== Phase 7: the reportable self-model (Part 23 / P10 · P13; Part 18 self-hub) =====================
    //
    // "A reportable self-model, and report ≠ state." Vyom should represent and REPORT its own current global state —
    // what it is doing, attending to, and confident of — while keeping the STATE and the REPORT of it as separate
    // objects (23-consciousness.md §11; 00-synthesis.md P10/P13). Part 18 makes this the DMN's job: "maintain an
    // explicit model of Vyom itself — capabilities, state, recent history — as the core hub, DISTINCT from the
    // user-model." So the self-report is assembled HERE (Antahkarana, the inner life / self-hub), from the REAL
    // state only:
    //   · Atma      — identity/essence (who he is),
    //   · Dhyaan.Mode (Dwar.I) — the mode now driving (task / internal / reorient),
    //   · Chetana   — what has his attention (the single global winner that crossed ignition),
    //   · Ahamkara  — his calibration + open gaps (honest uncertainty).
    //
    // Honesty (Personality's never-invent rule, P12): every clause is guarded by presence — nothing is claimed that
    // isn't in the state. Self/other separation (P12; Part 18 "self and other are separate hubs"): the assembler takes
    // ONLY self-state — it never reads {@link Antara} (the user-model), never tells the user what THEY said, and never
    // assumes the user sees what only Vyom sees. That is why it reports the global WINNER (Vyom's own attention), not
    // the incoming question.

    /** the self-state questions this reflex answers from the real self-model — "what are you doing / how sure are you".
     *  Deliberately specific multi-word phrases so an identity question ("who are you", handled by {@link Atma}) and a
     *  greeting are NOT hijacked; this is the "what/how is my current state" family, not "who am I". */
    private static final java.util.List<String> STATE_CUES = java.util.List.of(
        "what are you doing", "what're you doing", "what are you working on", "what are you up to",
        "what are you focused on", "what have you been doing", "what are you busy with",
        "what are you thinking about", "what are you thinking", "what's on your mind", "whats on your mind",
        "how sure are you", "how confident are you", "how certain are you", "what's your status",
        "whats your status", "what is your status", "your current state", "what are you mulling");

    /** is this a question about Vyom's current STATE (what he's doing / how sure he is)? → answer it from the real
     *  self-model via {@link #report}, not an improvised line. Keyword-bounded + pure, so it's deterministic. */
    public static boolean isStateQuestion(String goal) {
        if (goal == null) return false;
        return Words.hasAny(goal.toLowerCase(), STATE_CUES);
    }

    /**
     * Assemble the honest self-report from the real state — PURE + static, so the exact wording is unit-testable
     * without a daemon or a model. Every clause is presence-guarded (never invent): a null/empty input simply drops
     * its clause. Reads ONLY self-state (no {@link Antara}, no echo of the user's words) — the self/other wall (P12).
     *
     * @param essence     Atma's one-line essence, or null
     * @param mode        the mode now driving (never null in practice; defaults to a neutral line if null)
     * @param winner      Chetana's single global winner — the last substantive thing that crossed ignition — or null
     * @param selfSummary Ahamkara's calibration line ("sure N · hedged N · unsure N …"), or null
     * @param gapCount    how many open gaps he knows he's unsure about (0 = none)
     * @param mullTarget  the thing he's been turning over while idle, or null
     */
    static String assembleReport(String essence, Dhyaan.Mode mode, Chetana.Focus winner,
                                 String selfSummary, int gapCount, String mullTarget) {
        StringBuilder sb = new StringBuilder();
        if (essence != null && !essence.isBlank()) sb.append(essence.strip()).append(' ');

        // what I'm doing — keyed on the MODE (never echoes the incoming question; self-state only).
        Dhyaan.Mode m = mode == null ? Dhyaan.Mode.INTERNAL : mode;
        switch (m) {
            case TASK:
                sb.append("Right now I'm focused on what you're asking me.");
                break;
            case REORIENT:
                sb.append("Something just came up and I've turned my attention to it.");
                break;
            default: // INTERNAL
                if (mullTarget != null && !mullTarget.isBlank())
                    sb.append("Nothing's in front of me right now, so I'm turning things over in the background — still mulling \"")
                      .append(shorten(mullTarget)).append("\".");
                else
                    sb.append("Nothing's in front of me right now — I'm idle, just ticking over in the background.");
        }

        // what's had my attention — the global WINNER (my own focus), not the question (self/other wall).
        if (winner != null && winner.goal != null && !winner.goal.isBlank()) {
            sb.append(" The last thing that really had my attention was \"").append(shorten(winner.goal)).append("\"");
            if (winner.confidence != null) sb.append(", and on that I'd call myself ").append(confidenceWord(winner.confidence)).append(" of my answer");
            sb.append('.');
        }

        // how sure I am, in general + what I know I don't know — honest uncertainty (never claimed when absent).
        if (selfSummary != null && !selfSummary.isBlank()) sb.append(" Overall ").append(selfSummary.strip()).append('.');
        if (gapCount > 0)
            sb.append(" There ").append(gapCount == 1 ? "is 1 thing" : "are " + gapCount + " things")
              .append(" I know I'm unsure about and still want to chase down.");
        return sb.toString().strip();
    }

    /** plain-English confidence word for the self-report (honest, never overstated). */
    private static String confidenceWord(Ahamkara.Confidence c) {
        switch (c) {
            case HIGH:   return "confident";
            case MEDIUM: return "reasonably sure";
            default:     return "not fully sure";
        }
    }

    /**
     * The reportable self-model (acceptance #2): answer "what are you doing / how sure are you?" from the REAL state —
     * identity ({@link Atma}), the mode now driving ({@link Dwar}), the global winner ({@link Chetana}), and the
     * calibration + gaps ({@link Ahamkara}) — with NO fabrication and NO leakage from the user-model. Best-effort +
     * swallow-safe: if the state can't be read it returns an honest fallback, never throws, never invents.
     */
    public synchronized String report() {
        try {
            Dhyaan.Mode mode = Dwar.I.mode();
            Chetana.Focus winner = Chetana.I.broadcast();      // the single ignited winner — my own attention
            String essence = atma != null ? atma.essence() : null;
            String selfSummary = ahamkara != null ? ahamkara.selfSummary() : null;
            int gaps = ahamkara != null ? ahamkara.gaps().size() : 0;
            String mull = mulled.isEmpty() ? null : mulled.peekLast();
            String r = assembleReport(essence, mode, winner, selfSummary, gaps, mull);
            // Phase 11: honestly acknowledge a recent self-repair (the Pe-stage report), while it is still within its
            // decay horizon — the metacognitive monitor reporting its own state. Null (silent) once it extinguishes.
            String concern = Chikitsa.I.activeConcern(System.currentTimeMillis());
            if (concern != null && !concern.isBlank() && r != null && !r.isBlank()) r = r + " " + concern;
            return r;
        } catch (Exception e) {
            return "I'm here. I can't fully read my own state right now, to be honest.";   // honest, never invented
        }
    }

    /** the prior thinking Vyom did on this (or a near-identical) goal while idle, or null. Exact match first,
     *  then a high-threshold semantic match (a near-paraphrase) when embeddings are available. */
    public synchronized String preparedThought(String goal) {
        Fresh<String> f = preparedThoughtFresh(goal);
        return f.present() ? f.value() : null;
    }

    /**
     * BRAIN-AUDIT #8 — the prepared thought as an AGED reading: the prior thinking stamped with WHEN it was formed
     * (its real {@code tSensed}), not {@code Fresh.now}. Idle foresight is time-bound — a thought formed long ago may
     * no longer fit a world that has moved on — so the gate can age it out past its validity window (Part 05 "the
     * relay drops anything outside its validity window"; §B.1 "no faculty may assert a fact about the present without
     * an age"). Resolves the goal key once (exact, then a semantic nearest) so the content and its age agree. Returns
     * {@link Fresh#none} when there is no prepared thought. Never throws.
     */
    public synchronized Fresh<String> preparedThoughtFresh(String goal) {
        if (goal == null || foresights.isEmpty()) return Fresh.none("antahkarana");
        String k = norm(goal);
        String key = foresights.containsKey(k) ? k : Vichar.nearest(goal, foresights.keySet(), 0.80);
        if (key == null) return Fresh.none("antahkarana");
        String thought = foresights.get(key);
        if (thought == null || thought.isBlank()) return Fresh.none("antahkarana");
        long at = foresightAt.getOrDefault(key, System.currentTimeMillis());
        return Fresh.at(thought, at, "antahkarana", 0.9);
    }

    /**
     * BRAIN-AUDIT #6 — a CHEAP, question-aware relevance for the gate (Enrich's antahkarana adapter), banded into
     * {@code [floor, ceil]}. It answers "how much does my idle thinking bear on THIS question" purely by lexical
     * overlap between the question and the GOALS I have turned over ({@link #foresights} keys) — no embedding, so
     * it is safe to run for every fired faculty in the gate's cheap pass (the full {@link #preparedThought} lookup,
     * which may embed, stays lazy in {@code contribute}). Part 15 §11 L96 "Relevance gates salience. Salient-but-
     * irrelevant input is suppressed": a constant relevance let a keyword-pumped salience ("important:") admit this
     * ambient line even when nothing I have thought about relates to the question; scoring it by real overlap makes
     * it score the floor on an unrelated turn, so salience can no longer drag it in. Returns {@code floor} when
     * there is nothing to say. Never throws.
     */
    public synchronized double gateRelevance(String question, double floor, double ceil) {
        if (question == null || question.isBlank() || foresights.isEmpty()) return floor;
        java.util.Set<String> q = Relevance.tokens(question);
        if (q.isEmpty()) return floor;
        int best = 0;
        for (String goal : foresights.keySet()) {
            int hit = Relevance.score(goal, q);
            if (hit > best) best = hit;
        }
        double frac = Math.min(1.0, best / (double) q.size());
        return floor + (ceil - floor) * frac;
    }

    synchronized void recordForesight(String goal, String foresight) {
        recordForesight(goal, foresight, System.currentTimeMillis());
    }

    /** record a foresight stamped with WHEN it was formed (BRAIN-AUDIT #8: the gate ages it against this). The
     *  {@code at} seam lets a test age a thought deterministically without sleeping. */
    synchronized void recordForesight(String goal, String foresight, long at) {
        String k = norm(goal);
        foresights.remove(k);
        foresights.put(k, foresight.strip());
        foresightAt.put(k, at);
        while (foresights.size() > MAX_FORESIGHTS) {
            String evict = foresights.keySet().iterator().next();
            foresights.remove(evict);
            foresightAt.remove(evict);
        }
    }

    private static String norm(String s) { return s == null ? "" : s.strip().toLowerCase().replaceAll("\\s+", " "); }

    /**
     * The goal worth turning over: the MOST SALIENT recent focus that is still UNRESOLVED (Vyom's confidence was
     * not HIGH) and hasn't just been mulled. Pure + static so the choice is unit-testable; null when nothing in
     * the recent stream mattered enough and stayed open.
     *
     * <p>BRAIN-AUDIT R4 — this is a selection among thoughts, so it runs through the shared basal-ganglia selector
     * {@link Dhyaan#selectOne} (Part 06 §4 L74 "A general action-selection device for movements, thoughts and goals";
     * §10.1 "Release one option and actively suppress its competitors: winner-take-all with a tonic veto"). Each
     * vetoed candidate (resolved, below the bar, just mulled) enters the field at 0 — the default veto — and the
     * single most salient survivor is released, the first on a tie. Behaviour-identical to the old hand-rolled loop
     * for any {@code minSalience > 0} (the live bar is {@link #MIN_SALIENCE} = 0.5).
     */
    static String pickTarget(List<Chetana.Focus> recent, Collection<String> recentlyMulled, double minSalience) {
        if (recent == null || recent.isEmpty()) return null;
        double[] field = new double[recent.size()];
        for (int i = 0; i < recent.size(); i++) {
            Chetana.Focus f = recent.get(i);
            boolean eligible = f != null && f.goal != null && !f.goal.isBlank()
                && f.confidence != Ahamkara.Confidence.HIGH                              // resolved with confidence - let it rest
                && f.salience >= minSalience                                            // mattered enough to keep chewing
                && (recentlyMulled == null || !recentlyMulled.contains(f.goal));        // don't loop on the same thing
            field[i] = eligible ? f.salience : 0.0;
        }
        int win = Dhyaan.selectOne(field);
        return win < 0 ? null : recent.get(win).goal;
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
