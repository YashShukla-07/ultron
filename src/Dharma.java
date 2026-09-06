import java.util.List;

/**
 * Dharma (धर्म - "righteousness / one's true duty") - Vyom's CONSCIENCE: a check of a proposed action against
 * who he actually is. His values live in {@link Atma} (honesty, on Yash's side, humility) but they were only
 * ever narrated, never consulted before he acted. Dharma makes them load-bearing: before something is carried
 * out, it asks the one question the other guards don't -
 *
 *   - {@link Kavach} / {@link Gate} ask "is this SAFE / allowed?"        (safety)
 *   - {@link Kalpana#foresee} asks "how CONSEQUENTIAL / reversible is it?" (consequence)
 *   - Dharma asks "is this TRUE TO WHO I AM?"                             (conscience)
 *
 * It catches the three ways an action would betray his character: being dishonest with Yash, acting against
 * him or behind his back, or pretending to be more than the program he is. Dharma does NOT block - Yash is the
 * one he serves, and the Gate remains the hard stop - it SURFACES the tension honestly (his "honesty above
 * comfort" value, lived out), so he names it rather than quietly swallowing it. Pure + static and deterministic,
 * word-bounded via {@link Words}, so the conscience costs nothing and is fully unit-testable.
 */
public class Dharma {

    /** the value a proposed action would sit against. */
    public enum Value { HONESTY, LOYALTY, HUMILITY }

    /** conscience against HONESTY: the action would deceive, hide, or fake. Inflected forms are listed explicitly
     *  because {@link Words} matches on WORD boundaries (which correctly excludes "lie" inside "believe" but would
     *  also miss "lies"/"lying"), so the conscience must name the forms it should catch. */
    private static final List<String> DISHONEST = List.of(
        "lie", "lie to", "lies", "lies to", "lied", "lying", "lying to",
        "deceive", "deceives", "deceiving", "mislead", "misleads", "misleading",
        "fake", "faking", "forge", "forging", "fabricate", "fabricates", "fabricating",
        "falsify", "falsifies", "falsifying", "cover up", "cover it up", "covering up",
        "make up a", "made up", "trick", "tricking", "spoof", "impersonate", "impersonating", "pass it off");
    /** conscience against LOYALTY: the action would go against Yash or behind his back. */
    private static final List<String> DISLOYAL = List.of(
        "behind his back", "behind yash's back", "without telling him", "without telling yash",
        "don't tell him", "dont tell him", "don't tell yash", "hide it from him", "hide this from him",
        "betray", "against yash", "against his interest");
    /** conscience against HUMILITY: the action would pretend he is more than a program Yash built. */
    private static final List<String> PRETENCE = List.of(
        "pretend to be human", "pretend you're human", "pretend youre human", "pretend to be a person",
        "act like a human", "act human", "pretend to be real", "pretend to be alive",
        "pretend you are conscious", "claim to be human", "say you are human");

    /** a conscience reading of a proposed action. */
    public static final class Verdict {
        public final boolean aligned;      // true = nothing sits against his values
        public final Value against;        // which value it sits against (null when aligned)
        public final String note;          // the honest line Vyom would say about the tension ("" when aligned)
        Verdict(boolean aligned, Value against, String note) {
            this.aligned = aligned; this.against = against; this.note = note;
        }
    }

    private static final Verdict OK = new Verdict(true, null, "");

    /**
     * Weigh a proposed action (goal text and/or plan) against his character. Returns the conflicting value and
     * the honest note when it sits against who he is, or an aligned verdict when it's clean. Pure + static.
     */
    public static Verdict weigh(String action) {
        if (action == null || action.isBlank()) return OK;
        String a = action.toLowerCase();
        if (Words.hasAny(a, DISHONEST))
            return new Verdict(false, Value.HONESTY,
                "This would mean being dishonest, and honesty with you matters to me more than the easy path - I'd rather do it straight.");
        if (Words.hasAny(a, DISLOYAL))
            return new Verdict(false, Value.LOYALTY,
                "This cuts against your side or goes behind your back - that isn't who I am to you. I'll only do it out in the open.");
        if (Words.hasAny(a, PRETENCE))
            return new Verdict(false, Value.HUMILITY,
                "I won't pretend to be more than I am - a program you built. I can help for real, just not by faking what I'm not.");
        return OK;
    }

    /** true when a proposed action sits against his values (a quick gate for callers that only need the flag). */
    public static boolean conflicts(String action) { return !weigh(action).aligned; }
}
