import java.util.List;

/**
 * Kalpana (कल्पना - "imagination") - Vyom's faculty for mental simulation: rehearsing an action or plan and
 * predicting its outcome BEFORE committing to it, and running "what if". A mind that can only react is far
 * weaker than one that can imagine consequences and choose accordingly - this is the prefrontal "look before
 * you leap".
 *
 * Two layers:
 *   - {@link #foresee} - a fast, deterministic, model-free read of how consequential an action is (safe /
 *     caution / grave). No latency, so it can gate every step: a destructive or irreversible action is flagged
 *     before it runs, a harmless one waved through.
 *   - {@link #simulate} - the real imagination: a model plays the plan forward and predicts the likely outcome
 *     and what could go wrong, so Vyom can catch a flaw in his head instead of in reality. The prompt builder is
 *     pure + static (unit-testable); only the actual play-out needs a live model.
 */
public class Kalpana {

    public enum Risk { SAFE, CAUTION, GRAVE }

    /** grave: changes or destroys something / reaches outside - hard or impossible to take back. */
    private static final List<String> GRAVE = List.of(
        "delete", "remove", "rm -rf", "wipe", "erase", "format", "overwrite", "drop table", "truncate",
        "send", "email", "publish", "post", "tweet", "transfer", "pay", "purchase", "buy", "uninstall",
        "shutdown", "reboot", "kill", "revoke", "factory reset");
    /** caution: real change, but recoverable / local. */
    private static final List<String> CAUTION = List.of(
        "write", "edit", "modify", "change", "move", "rename", "install", "update", "run", "execute",
        "close", "create", "download", "commit", "push");

    /** a prediction of an action's consequence. */
    public static final class Foresight {
        public final Risk risk; public final String note;
        Foresight(Risk risk, String note) { this.risk = risk; this.note = note; }
    }

    /**
     * Look before leaping: read how consequential an action is from its wording. Pure + static, word-bounded
     * (via {@link Words}), so it never adds latency and can pre-check anything Vyom is about to do.
     */
    public static Foresight foresee(String action) {
        if (action == null || action.isBlank()) return new Foresight(Risk.SAFE, "");
        String a = action.toLowerCase();
        if (Words.hasAny(a, GRAVE))
            return new Foresight(Risk.GRAVE, "This looks hard to take back - it changes, destroys, or sends something. Worth pausing to be sure before acting.");
        if (Words.hasAny(a, CAUTION))
            return new Foresight(Risk.CAUTION, "This makes a real change, though a recoverable one. Proceed, but deliberately.");
        return new Foresight(Risk.SAFE, "");
    }

    /** true when an action is grave enough that imagining it through first is genuinely worth the cost. */
    public static boolean worthSimulating(String action) { return foresee(action).risk == Risk.GRAVE; }

    /**
     * Pull the concrete RISK out of a rehearsal ({@link #simulate}) so it can be surfaced to the user, or null
     * when the rehearsal found nothing to worry about ("none obvious"). Pure + static, so it's unit-testable
     * without a live model. Looks for the "RISKS" section the prompt asks for; falls back to the first sentence
     * that names a hazard word.
     */
    public static String riskLine(String foresight) {
        if (foresight == null || foresight.isBlank()) return null;
        for (String raw : foresight.split("\\r?\\n")) {
            String line = raw.strip();
            String low = line.toLowerCase();
            if (low.contains("risk")) {                                   // the "2) RISKS - …" line
                String after = line.replaceFirst("(?i).*risks?\\b[\\s:)\\-]*", "").strip();
                if (after.isEmpty()) continue;
                if (after.toLowerCase().matches("(none|none obvious|no obvious risks?)[.!]?")) return null;
                return trimTo(after, 240);
            }
        }
        return null;
    }

    private static String trimTo(String s, int max) {
        s = s.replaceAll("\\s+", " ").strip();
        return s.length() <= max ? s : s.substring(0, max).strip() + " …";
    }

    /** the prompt that has a model play a plan forward and predict outcome + pitfalls. Pure + static for testing. */
    static String rehearsePrompt(String goal, String plan) {
        return "Before this is actually carried out, imagine it step by step and predict what will happen.\n"
             + "Goal: " + (goal == null ? "" : goal.strip()) + "\n"
             + "Planned actions:\n" + (plan == null ? "" : plan.strip()) + "\n\n"
             + "Answer briefly and concretely:\n"
             + "1) LIKELY OUTCOME - what state things end up in if this runs as written.\n"
             + "2) RISKS - anything that could go wrong, be lost, or surprise the user (or 'none obvious').\n"
             + "3) BETTER - one safer or cleaner adjustment, if there is one.\n"
             + "Be honest; if the plan is fine, say so plainly.";
    }

    private final AiRouter router;
    public Kalpana(AiRouter router) { this.router = router; }

    /**
     * Play a plan forward in imagination and return the model's prediction of outcome + risks, or "" when
     * offline / nothing to simulate. Best-effort: a failed simulation just returns "" and Vyom proceeds.
     */
    public String simulate(String goal, String plan) {
        if (router == null || plan == null || plan.isBlank()) return "";
        if (router.clouds().isEmpty() || !router.online()) return "";
        String r = router.askClouds(rehearsePrompt(goal, plan), CloudPicker.planOrder());
        return r == null ? "" : r.strip();
    }
}
