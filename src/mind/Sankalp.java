/**
 * Sankalp (संकल्प - "resolve, the intention one has set the mind upon") - Vyom's ACTIVE INTENT: the distilled
 * thread of what you are working on right now, and the gravity that ambiguous, terse inputs fall toward.
 *
 * Conversation already keeps the last ~20 raw turns, and FastRouter.isContextual already spots a follow-up.
 * What was missing is a single PERSISTENT sense of the current topic that survives interruptions. You ask
 * about ISRO's Mars mission, then "what time is it?", then "and its budget?" - the raw last turn ("what time
 * is it") can't resolve "its budget", but Sankalp knows checking the time is a TRANSIENT command, not a topic,
 * so it never overwrites the thread: the intent still reads "ISRO's Mars mission" and the follow-up lands right.
 *
 * The model:
 *   - a substantive request ESTABLISHES or SHIFTS the intent (subject = distill(goal), strength = BASE);
 *   - a terse follow-up on a live thread REINFORCES it (stronger, extended, subject unchanged);
 *   - a transient machine command ("open safari") or small talk LEAVES the thread untouched;
 *   - an explicit reset ("forget that", "new topic") CLEARS it;
 *   - strength DECAYS with silence (half-life ~10 min), so a stale thread stops exerting pull.
 *
 * The whole update/decay/distill is a set of PURE static functions (unit-tested); the singleton just holds the
 * current immutable Intent and folds a one-line anchor into the answer path. In-session (not persisted across
 * restarts) - conversational continuity is the point; resuming a day-old thread is a separate feature.
 */
public final class Sankalp {

    /** the one intent tracker. Singleton like Chetana.I / Jagat.I so the engine, answerer and planner share it. */
    public static final Sankalp I = new Sankalp();

    // ---- tunables (package-visible so tests read the same numbers) ----
    static final double BASE       = 0.6;              // a fresh intent starts here
    static final double REINFORCE  = 0.2;              // added per on-topic follow-up (capped at 1.0)
    static final double MIN_LIVE   = 0.25;             // below this (after decay) the thread is stale -> no gravity
    static final long   HALFLIFE_MS = 10 * 60_000L;    // strength halves every ~10 min of silence

    /** an immutable active intent. */
    public static final class Intent {
        public final String subject;
        final double strength;
        final long touchedAt;
        final int turns;
        Intent(String subject, double strength, long touchedAt, int turns) {
            this.subject = subject; this.strength = strength; this.touchedAt = touchedAt; this.turns = turns;
        }
    }

    private volatile Intent intent;   // null when there is no active thread

    private Sankalp() {}

    /** Observe one real user turn and update the active intent. Cheap + deterministic (no LLM, no I/O). */
    public void observe(String goal) {
        boolean contextual = FastRouter.isContextual(goal);
        boolean trivial     = Habits.trivial(goal == null ? "" : goal);
        intent = step(intent, goal, System.currentTimeMillis(), contextual, trivial);
    }

    /** The live subject (what you're working on), or "" when there is no live thread. */
    public String focus() {
        Intent cur = intent;
        return isLive(cur, System.currentTimeMillis()) ? cur.subject : "";
    }

    /** Compact anchor line for a prompt, or "" when there is no live thread. */
    public String forPrompt() {
        String f = focus();
        return f.isEmpty() ? "" : "(You're currently working on: " + f + ".)";
    }

    /** The current intent (for the HUD / diagnostics), or null. */
    public Intent current() { return intent; }

    /** Clear the thread (session reset / new conversation). */
    public void clear() { intent = null; }

    // ================================ pure logic (unit-tested) ================================

    /**
     * The one transform: given the current intent and this turn, return the next intent (or null when cleared).
     * Order matters - an explicit reset wins, then small talk and machine commands are ignored (they never
     * define the thread), then a terse follow-up on a LIVE thread reinforces it, and anything else substantive
     * establishes or shifts the subject.
     */
    static Intent step(Intent cur, String goal, long now, boolean contextual, boolean trivial) {
        if (goal == null || goal.isBlank()) return cur;
        if (isClear(goal)) return null;                       // "forget that / new topic" -> no active intent
        if (trivial) return cur;                              // greeting / thanks -> leave the thread untouched
        if (isTransientCommand(goal)) return cur;             // "open safari", "what time is it" -> not a topic
        boolean live = isLive(cur, now);
        if (contextual && live) return reinforce(cur, now);   // terse follow-up on a live thread -> strengthen
        return new Intent(distill(goal), BASE, now, 1);       // substantive -> (re)establish the subject
    }

    /** decayed strength right now: strength * 2^(-elapsed / half-life). */
    static double liveStrength(Intent cur, long now) {
        if (cur == null) return 0;
        long elapsed = Math.max(0, now - cur.touchedAt);
        return cur.strength * Math.pow(2, -(double) elapsed / HALFLIFE_MS);
    }

    /** a thread is live while its decayed strength is still above the floor. */
    static boolean isLive(Intent cur, long now) { return cur != null && liveStrength(cur, now) >= MIN_LIVE; }

    /** reinforce a live thread: bump off its DECAYED strength (so a long-idle thread doesn't leap to full). */
    static Intent reinforce(Intent cur, long now) {
        double s = Math.min(1.0, liveStrength(cur, now) + REINFORCE);
        return new Intent(cur.subject, s, now, cur.turns + 1);
    }

    // lead-ins and inquiry verbs stripped to leave just the topic phrase ("tell me about black holes" -> "black holes").
    private static final java.util.regex.Pattern LEAD = java.util.regex.Pattern.compile(
        "(?i)^(hey vyom[,]?\\s+|ok vyom[,]?\\s+|vyom[,]?\\s+|please\\s+|can you\\s+|could you\\s+|would you\\s+|"
      + "i want to\\s+|i need to\\s+|i'd like to\\s+|help me\\s+|let's\\s+|lets\\s+|"
      + "tell me about\\s+|tell me\\s+|explain\\s+|show me\\s+|give me\\s+|"
      + "what is\\s+|what's\\s+|whats\\s+|what are\\s+|how do i\\s+|how do you\\s+|how can i\\s+|"
      + "why is\\s+|why do\\s+|who is\\s+|who's\\s+)+");

    /** distil a substantive request down to its topic phrase - heuristic, conservative, capped. Pure + static. */
    static String distill(String goal) {
        String s = goal == null ? "" : goal.strip();
        s = LEAD.matcher(s).replaceAll("");
        s = s.replaceAll("(?i)^(a|an|the)\\s+", "");
        s = s.replaceAll("[?.!]+$", "").strip();
        if (s.isEmpty()) s = goal == null ? "" : goal.strip();
        return s.length() > 80 ? s.substring(0, 80).strip() : s;
    }

    // explicit "drop the current thread" signals.
    private static final java.util.regex.Pattern CLEAR = java.util.regex.Pattern.compile(
        "(?i)^(forget (that|it|this)|never ?mind|new topic|different (topic|question|subject)|"
      + "change (of |the )?(topic|subject)|let'?s move on|moving on|scratch that|on another note|"
      + "switching gears|unrelated\\b.*)\\b.*");

    static boolean isClear(String goal) {
        return goal != null && CLEAR.matcher(goal.strip()).matches();
    }

    // machine/system operations + status peeks that are actions, NOT topics - they must never define the thread.
    // Deliberately narrow: it excludes task verbs that DO carry a subject (write/make/find/plan/translate/debug…).
    private static final java.util.regex.Pattern TRANSIENT = java.util.regex.Pattern.compile(
        "(?i)^(open|close|launch|quit|kill|start|stop|mute|unmute|pause|resume|play|set|turn|increase|decrease|"
      + "raise|lower|lock|unlock|restart|reboot|shut ?down|sleep|connect|disconnect|screenshot|volume|brightness)\\b.*");
    private static final java.util.regex.Pattern STATUS_PEEK = java.util.regex.Pattern.compile(
        "(?i)^(what('?s| is)? the (time|date)|what time|what day|time now|how are you|who are you|what are you)\\b.*");

    static boolean isTransientCommand(String goal) {
        if (goal == null) return false;
        String g = goal.strip();
        return TRANSIENT.matcher(g).matches() || STATUS_PEEK.matcher(g).matches();
    }
}
