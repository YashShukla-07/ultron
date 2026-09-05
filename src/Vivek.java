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
 */
public class Vivek {

    public enum Level { SIMPLE, MEDIUM, HARD }

    /** deep-analysis cues -> HARD (worth the full three-seat debate + live web grounding). */
    private static final List<String> HARD_WORDS = List.of(
        "compare", "versus", " vs ", "pros and cons", "trade-off", "tradeoff", "trade off",
        "analyse", "analyze", "evaluate", "in depth", "prove", "difference between",
        "design a", "architecture", "optimize", "optimise", "step by step");

    /** softer reasoning cues -> at least MEDIUM (a light debate, cross-checked but quick). */
    private static final List<String> MEDIUM_WORDS = List.of(
        "why ", "how does", "how do", "explain", "should i", "which is better",
        "what causes", "what happens if", "summarize", "summarise", "recommend");

    /**
     * Classify a request into the effort it deserves. Pure + static. Explicit intent cues (HARD/MEDIUM
     * words) are trusted BEFORE FastRouter.complexity, which is deliberately over-eager (it flags a plain
     * "why is the sky blue" as COMPLEX). So a soft "why/how/explain" stays MEDIUM, and only genuinely
     * analytical asks, code, or long-and-heavy questions with no soft cue land as HARD.
     */
    public static Level classify(String goal) {
        if (goal == null) return Level.SIMPLE;
        String g = goal.toLowerCase().strip();
        if (g.isEmpty()) return Level.SIMPLE;
        int words = g.split("\\s+").length;
        if (words < 4) return Level.SIMPLE;                              // too short to be worth a debate

        if (HARD_WORDS.stream().anyMatch(g::contains)) return Level.HARD;        // deep analysis
        if (MEDIUM_WORDS.stream().anyMatch(g::contains)) return Level.MEDIUM;    // soft reasoning cue

        FastRouter.Complexity c = FastRouter.complexity(goal);
        if (c == FastRouter.Complexity.CODE || c == FastRouter.Complexity.COMPLEX) return Level.HARD;
        if (c == FastRouter.Complexity.NORMAL && words >= 5) return Level.MEDIUM;   // a substantive question
        return Level.SIMPLE;
    }
}
