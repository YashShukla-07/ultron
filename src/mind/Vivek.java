import java.util.List;

/**
 * Vivek (विवेक - "discernment") - the triage layer that sits BETWEEN the user and Bodh. Before any answer is
 * attempted, Vivek looks at the request and decides how much thinking it deserves: SIMPLE, MEDIUM, or HARD.
 * That one judgment drives the routing:
 * The three cognition tiers, ascending: BODH (basic) < UUCH BODH (उच्च, higher) < PARAM BODH (परम, supreme).
 *   - SIMPLE  -> BODH: the fast single-model path (greetings, trivia, quick lookups). No debate.
 *   - MEDIUM  -> UUCH BODH: a light debate (proposer -> chair), grounded - cross-checked but quick.
 *   - HARD    -> PARAM BODH: the deep debate (2 proposers -> critic -> chair), grounded + fresh web facts.
 *
 * Keeping the level decision here (not inside Bodh) means the "how hard is this" logic lives in one place and
 * scales the effort to the task - so ordinary questions stay snappy while genuinely hard ones get the full
 * churn. Deterministic and instant (no model call), so the triage itself never adds latency; pure + static so
 * it is fully unit-testable.
 *
 * <p>PHASE 3 (BRAIN-ROADMAP §D Phase 3) — this is the CHEAP GIST pass of the fast→escalate hierarchy (P9 "fast
 * gist then recurrent refinement — spend depth only on ambiguous input"). It ALWAYS runs and never calls a
 * model. The recurrent refinement — the model-checked re-triage ({@link Nirnay}) and the debate tiers
 * ({@link Bodh}) — is spent ONLY on the ambiguous cases this gist can't confidently place; that escalation is
 * {@code Nirnay}'s explicit, ambiguity-driven decision (never a keyword), not {@code Vivek}'s.
 */
public class Vivek {

    public enum Level { SIMPLE, MEDIUM, HARD, GOD_TIER }

    /**
     * How hard the user wants Vyom to think, as a manual override of Vivek's automatic call - the "effort knob".
     * AUTO (default) leaves the decision to {@link #classify}; the others bias it up or down. A real control,
     * not a label: it changes the actual cognition tier (fast single model ↔ light debate ↔ full deep debate ↔ multi-agent).
     */
    public enum Effort {
        QUICK,   // always the fast single-model path - snappy, no debate
        AUTO,    // Vivek decides per request (default)
        DEEP,    // think one tier harder than usual
        MAX,     // full deep debate for any substantive request
        GOD;     // god-tier multi-agent sub-loop spawn
        public Effort next() { Effort[] v = values(); return v[(ordinal() + 1) % v.length]; }
        public String label() { return name(); }
    }

    // The user's effort preference, persisted so it survives restarts. Declared here (after the enums, before
    // the word lists) and loaded from a self-contained file read - it never touches the classification statics,
    // so static-init order is safe. (See the static-init lesson: a field that loads state at class-init must not
    // read a static declared below it; this one reads only EFFORT_FILE + the Effort enum.)
    private static final java.nio.file.Path EFFORT_FILE = java.nio.file.Paths.get(AppDirs.workspace(), "effort.txt");
    private static volatile Effort effort = loadEffort();

    /** the current effort setting (never null). */
    public static Effort effort() { return effort; }

    /** set the user's effort preference and persist it (best-effort; a write failure just isn't remembered). */
    public static synchronized void setEffort(Effort e) {
        effort = (e == null) ? Effort.AUTO : e;
        try { AppDirs.writeAtomic(EFFORT_FILE, effort.name() + "\n"); } catch (Exception ignored) {}
    }

    private static Effort loadEffort() {
        try {
            if (java.nio.file.Files.exists(EFFORT_FILE))
                return Effort.valueOf(java.nio.file.Files.readString(EFFORT_FILE).strip());
        } catch (Exception ignored) {}
        return Effort.AUTO;
    }

    /** deep-analysis cues -> HARD (worth the full three-seat debate + live web grounding). */
    private static final List<String> HARD_WORDS = List.of(
        "compare", "versus", " vs ", "pros and cons", "trade-off", "tradeoff", "trade off",
        "analyse", "analyze", "evaluate", "in depth", "in-depth", "prove", "difference between",
        "design a", "design the", "architecture", "architect", "optimize", "optimise", "optimizing",
        "step by step", "walk me through", "strategy for", "best approach", "justify");

    /** softer reasoning cues -> at least MEDIUM (a light debate, cross-checked but quick). */
    private static final List<String> MEDIUM_WORDS = List.of(
        "why", "how does", "how do", "how is", "how are", "how can", "explain", "should i",
        "which is better", "what causes", "what happens if", "what does", "what would happen",
        "summarize", "summarise", "recommend", "pros or cons", "benefits of", "downside", "downsides",
        "drawbacks", "advantages of");

    /** meta / self / social -> the fast path (never debate "what can you do"). */
    private static final List<String> META_WORDS = List.of(
        "what can you do", "what can you actually do", "what all can you do", "what else can you do",
        "who are you", "what are you", "how are you", "your name", "what do you do",
        "how can you help", "what are you capable", "capable of");

    /** atomic factual lookups -> instant SIMPLE, even at 5+ words ("capital of Japan", "who painted ..."). */
    private static final List<String> LOOKUP_WORDS = List.of(
        "capital of", "population of", "currency of", "how many", "how much is", "how old",
        "how tall", "how far", "how long is", "what year", "when did", "when was", "when is",
        "where is", "where are", "who painted", "who wrote", "who invented", "who discovered",
        "who created", "who founded", "who directed", "who composed", "who won", "square root of",
        "define", "spell", "translate", "how do you say", "how do i say", "word for", "what time",
        "distance between", "boiling point", "atomic number");

    /** debugging / performance intent - genuinely hard when it's about code. */
    private static final List<String> DEBUG_WORDS = List.of(
        "fix", "debug", "error", "bug", "slow", "optimize", "optimise", "refactor", "won't compile",
        "not working", "doesn't work", "why is my", "how do i fix", "memory leak", "crash",
        "exception", "failing", "stack trace", "segfault", "null pointer");

    /** tokens that mark a message as being about code (so debugging cues escalate correctly). */
    private static final List<String> CODE_TOKENS = List.of(
        "code", "function", "python", "java", "javascript", "typescript", "c++", "rust", "golang",
        "sql", "query", "regex", "array", "loop", "recursion", "recursive", "fibonacci", "algorithm",
        "compile", "variable", "api", "endpoint", "class", "method", "script", "linked list",
        "binary tree", "runtime", "pointer", "async", "thread", "server");

    /** follow-up connectors that mark a context-dependent turn ("and ...", "ok now ...", "also ..."). */
    private static final List<String> FOLLOW_STARTS = List.of(
        "and ", "ok ", "okay ", "now ", "also ", "then ", "so ", "but ", "what about", "how about",
        "do the same", "make it", "and what", "same for", "same thing");

    /** pronoun references that (with little other content) mean the real subject is in a PRIOR turn. */
    private static final List<String> PRONOUN_REFS = List.of(
        "it", "that", "them", "those", "the other", "the last one", "this one", "the same", "the previous");

    /** massive scale cues -> GOD_TIER (multi-agent spawn). */
    private static final List<String> GOD_WORDS = List.of(
        "build a full app", "build an app", "create an entire", "massive project", "god tier",
        "architect the whole", "break every limit", "unleash", "build a complete", "make a whole",
        "build me a", "create a full");

    /**
     * Classify a request into the effort it deserves. Pure + static, word-bounded (via {@link Words}) so a cue
     * never fires inside another word. Order encodes intent, not just keywords: strong emotion on a short vent
     * stays fast and warm; meta/social is fast; code DEBUGGING is hard while code EXPLAIN is medium; a vague
     * follow-up never escalates to the full debate; and an atomic factual lookup is instant even at 5+ words -
     * so ordinary questions stay snappy and only genuinely hard, self-contained asks get the deep churn.
     */
    public static Level classify(String goal) {
        if (goal == null) return Level.SIMPLE;
        String g = goal.toLowerCase().strip();
        if (g.isEmpty()) return Level.SIMPLE;
        int words = g.split("\\s+").length;

        if (Words.hasAny(g, GOD_WORDS) && words >= 4) return Level.GOD_TIER;

        boolean codey = Words.hasAny(g, CODE_TOKENS);
        boolean hardSignal = Words.hasAny(g, HARD_WORDS) || (codey && Words.hasAny(g, DEBUG_WORDS));

        // Any real feeling on a short message -> answer FAST and warm (a vent, an urgent ask, a thank-you), not
        // a multi-model debate. A genuinely hard ask (hard signal) still gets the effort it needs.
        if (Manas.read(goal) != Manas.Mood.NEUTRAL && words <= 12 && !hardSignal) return Level.SIMPLE;

        if (words < 4) return Level.SIMPLE;                              // too short to be worth a debate
        if (Words.hasAny(g, META_WORDS)) return Level.SIMPLE;           // (gap 3) don't debate "what can you do"

        boolean follow = isFollowUp(g, words);
        boolean mediumCue = Words.hasAny(g, MEDIUM_WORDS);

        // A current-fact lookup ("price of X now", "latest version", "weather today") is answered by grounding
        // the fetched fact in ONE step - no debate. Guarded so an analytical "why/how" fresh ask stays MEDIUM.
        if (Grounding.needsFresh(g) && !hardSignal && !mediumCue) return Level.SIMPLE;

        if (codey && Words.hasAny(g, DEBUG_WORDS)) return Level.HARD;    // (gap 5) code debugging is hard...
        // (gap 4/7) a context-dependent follow-up doesn't escalate: with a hard cue it caps at MEDIUM, and a
        // plain "do the same for France" with no analytical cue drops to SIMPLE.
        if (follow && !hardSignal && !mediumCue) return Level.SIMPLE;
        if (Words.hasAny(g, HARD_WORDS)) return follow ? Level.MEDIUM : Level.HARD;
        // (gap 9) a soft cue is MEDIUM - unless the ask is long / multi-part (several clauses), which is HARD.
        if (mediumCue) return (words >= 18 || commas(g) >= 2) ? Level.HARD : Level.MEDIUM;

        FastRouter.Complexity c = FastRouter.complexity(goal);
        if (codey || c == FastRouter.Complexity.CODE) return Level.HARD;   // writing/implementing code from scratch
        // (gap 3/8) atomic fact -> instant, but NOT a "how many ... if ..." reasoning/word problem.
        if (Words.hasAny(g, LOOKUP_WORDS) && !Words.hasAny(g, List.of("if ", "assuming", "suppose", "given that")))
            return Level.SIMPLE;
        if (c == FastRouter.Complexity.COMPLEX) return Level.HARD;
        // Residual: no keyword cue fired and it isn't obviously code or a lookup - exactly where keyword triage
        // is BLIND and the old code just guessed from length. Read the MEANING instead (a conceptually involved
        // ask reads HARD/MEDIUM even with no signal word; a plain one reads SIMPLE). Null - embeddings absent or
        // the read wasn't confident - falls through to the same length heuristic as before, so zero regression.
        Level meant = semanticTier(goal);
        if (meant != null) return meant;
        if (c == FastRouter.Complexity.NORMAL && words >= 5) return Level.MEDIUM;
        return Level.SIMPLE;
    }

    /** the similarity floor the semantic difficulty read must clear to be trusted over the length heuristic. */
    private static final double TIER_MIN = 0.58;

    /** example phrasings per difficulty tier, for {@link Vichar} to match a request's MEANING against. */
    private static final java.util.Map<Level, List<String>> TIER_ANCHORS = java.util.Map.of(
        Level.SIMPLE, List.of("a quick factual question with a short direct answer", "a simple lookup or a definition"),
        Level.MEDIUM, List.of("a question that needs a little reasoning to explain", "weighing a couple of options briefly"),
        Level.HARD,   List.of("a deep problem to reason through carefully from many angles",
                              "designing or comparing complex options with real trade-offs"));

    /** Semantic difficulty read for the ambiguous residual; null when embeddings are unavailable or unconfident,
     *  so the caller falls back to the length heuristic. Not used for the keyword-decided cases above it. */
    static Level semanticTier(String goal) {
        return Vichar.classify(goal, TIER_ANCHORS, TIER_MIN);
    }

    /** the tier to ACTUALLY use for this goal, honoring the user's effort setting. Stateful wrapper. */
    public static Level effective(String goal) { return effective(goal, effort); }

    /**
     * Apply an effort override to the automatic classification. Pure + static (testable). QUICK forces the fast
     * path; DEEP bumps one tier; MAX forces the full debate - but a trivial, very short ask (< 4 words, like a
     * greeting) stays SIMPLE even under DEEP/MAX, so "hi" never triggers a three-model debate.
     */
    static Level effective(String goal, Effort e) {
        Level base = classify(goal);
        if (e == null || e == Effort.AUTO) return base;
        if (e == Effort.QUICK) return Level.SIMPLE;
        int words = 0;
        if (goal != null) { String g = goal.strip(); if (!g.isEmpty()) words = g.split("\\s+").length; }
        if (words < 4) return base;                          // too trivial to force a debate
        if (e == Effort.GOD) return Level.GOD_TIER;
        return (e == Effort.MAX) ? Level.HARD : bump(base);  // MAX -> full debate; DEEP -> one tier up
    }

    private static Level bump(Level l) {
        return switch (l) { case SIMPLE -> Level.MEDIUM; case MEDIUM -> Level.HARD; case HARD -> Level.GOD_TIER; case GOD_TIER -> Level.GOD_TIER; };
    }

    private static int commas(String g) {
        int n = 0;
        for (int i = 0; i < g.length(); i++) if (g.charAt(i) == ',') n++;
        return n;
    }

    /** a context-dependent follow-up: a leading connector, or pronoun-referenced with little standalone content. */
    static boolean isFollowUp(String g, int words) {
        for (String s : FOLLOW_STARTS) if (g.startsWith(s) || g.equals(s.strip())) return true;
        if (Words.hasAny(g, List.of("what about", "how about"))) return true;
        return words <= 8 && Words.hasAny(g, PRONOUN_REFS);   // short + "it/that/the other one" -> subject is prior
    }
}
