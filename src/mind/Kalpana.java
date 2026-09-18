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

        // ── THE VYOM BOUNDARY ──────────────────────────────────────────────────────
        // Vyom is Vyom. Inside his own workspace and codebase he has TOTAL FREEDOM to
        // self-upgrade, create tools, modify his own code, evolve without restriction.
        // Outside his boundary he NEVER touches anything without explicit user permission.
        // This is the foundational security contract, so it FAILS CLOSED: a mutating file
        // op whose target we cannot place inside the domain is treated as outside.
        boolean isFileOp = a.contains("fs.write") || a.contains("fs.edit") || a.contains("fs.delete")
                        || a.contains("fs.move") || a.contains("fs.mkdir") || a.contains("self.compile");
        if (isFileOp) {
            String ws  = AppDirs.workspace().toLowerCase();
            String cwd = System.getProperty("user.dir", "").toLowerCase();

            // Look at EVERY absolute path in the action (fs.move has a source AND a destination; an action
            // string may name several). If any names a spot outside the domain, permission is required.
            List<String> paths = extractPaths(action);
            boolean sawOutside = false, sawInside = false;
            for (String p : paths) {
                String path = p.toLowerCase();
                boolean isTempPath   = path.startsWith("/tmp") || path.startsWith("/var/tmp")
                                    || path.startsWith("/private/tmp");
                boolean insideDomain = path.startsWith(ws) || (!cwd.isEmpty() && path.startsWith(cwd));
                if (insideDomain || isTempPath) sawInside = true;
                else sawOutside = true;
            }

            if (sawOutside) {
                // OUTSIDE VYOM'S DOMAIN → require explicit permission, regardless of any inside paths present.
                return new Foresight(Risk.GRAVE,
                    "BOUNDARY: This touches a file outside Vyom's workspace. Your explicit permission is required.");
            }
            if (sawInside) {
                // Every named path is inside the domain → total freedom, no restriction.
                return new Foresight(Risk.SAFE, "");
            }
            // No absolute path found: the tool will resolve a relative path against its own FileAccess
            // sandbox (which is inside the domain), so fall through to the normal keyword risk read below.
        }

        if (Words.hasAny(a, GRAVE))
            return new Foresight(Risk.GRAVE, "This looks hard to take back - it changes, destroys, or sends something. Worth pausing to be sure before acting.");
        if (Words.hasAny(a, CAUTION))
            return new Foresight(Risk.CAUTION, "This makes a real change, though a recoverable one. Proceed, but deliberately.");
        return new Foresight(Risk.SAFE, "");
    }

    /**
     * Collect every absolute path named in an action string, however it's written: {@code path=/foo/bar.txt},
     * {@code to="/foo bar"}, {@code {src=/a, dst=/b}}, or a bare {@code /foo}. Delimiters ({@code =}, quotes,
     * braces, commas, pipes, whitespace) are flattened to spaces, then any token that begins with {@code /}
     * (or {@code ~/}, expanded to the home dir) is taken as a path. Case is preserved; the caller lowercases.
     */
    static List<String> extractPaths(String action) {
        List<String> out = new java.util.ArrayList<>();
        if (action == null) return out;
        String home = System.getProperty("user.home", "");
        for (String tok : action.replaceAll("[=,{}()|\"'`]", " ").split("\\s+")) {
            if (tok.isEmpty()) continue;
            if (tok.startsWith("~/") && !home.isEmpty()) tok = home + tok.substring(1);
            if (tok.startsWith("/")) out.add(tok);
        }
        return out;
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
        String[] lines = foresight.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].toLowerCase().contains("risk")) continue;
            // the risk may be inline on the "RISKS -" line, OR (markdown header style, e.g. "**2) RISKS**") on the
            // FOLLOWING bullet lines. Take the inline remainder if it's real; otherwise gather the next lines.
            String after = clean(lines[i].replaceFirst("(?i).*risks?\\b", ""));
            if (isNone(after)) return null;
            if (isMeaningful(after)) return trimTo(after, 240);
            StringBuilder sb = new StringBuilder();                       // header style -> collect following lines
            for (int j = i + 1; j < lines.length; j++) {
                String t = clean(lines[j]);
                if (t.isEmpty()) { if (sb.length() > 0) break; else continue; }
                if (t.toLowerCase().matches("^(better|likely outcome|outcome|adjust|suggestion|recommendation)\\b.*")) break;
                if (t.matches("^\\d+[.)].*")) break;                      // hit the next numbered section
                if (isNone(t) && sb.length() == 0) return null;
                if (sb.length() > 0) sb.append(" ");
                sb.append(t);
                if (sb.length() > 240) break;
            }
            String risk = sb.toString().strip();
            return isMeaningful(risk) ? trimTo(risk, 240) : null;
        }
        return null;
    }

    /** strip leading markdown/list punctuation ("**", "-", "*", "1)", ":") and surrounding bold markers. */
    private static String clean(String s) {
        if (s == null) return "";
        return s.strip()
                .replaceFirst("^[\\s:)*_.\\-]+", "")     // leading bullets/colons/markdown
                .replaceFirst("^\\d+[.)]\\s*", "")        // leading "2) " / "2. "
                .replace("**", "").replace("`", "")
                .strip();
    }
    private static boolean isNone(String s) {
        return s != null && s.toLowerCase().matches("(none|none obvious|no obvious risks?|n/?a)[.!]?");
    }
    private static boolean isMeaningful(String s) { return s != null && s.strip().length() >= 6 && !isNone(s); }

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
