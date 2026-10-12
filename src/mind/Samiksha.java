/**
 * Samiksha (समीक्षा - "examination / verification") - Vyom's real second opinion. Where {@link Ahamkara} reads
 * an answer's WORDING to guess confidence, Samiksha actually CHECKS the claim: it gives the question to a
 * DIFFERENT model, has it ANSWER INDEPENDENTLY first, then compare with Vyom's answer and return a verdict -
 * AGREE if they match, DISAGREE (with the correction) if it's confident Vyom's is wrong, UNSURE if it can't tell.
 * Solving first (not just grading the shown answer) makes a disagreement a genuine two-minds-diverged signal
 * rather than lazy agreement; the answer is then corrected or flagged. Calibration by cross-examination, not by
 * hedge-words. UNSURE is the safe default, so an uncertain judge never overrules a possibly-correct answer.
 *
 * Crucially it works OFFLINE too: the judge is a DIFFERENT LOCAL model (Ollama), so even with no cloud a
 * confident answer is checked by a second reasoner instead of trusted blind - two local minds beat one. Online,
 * the judge is a different cloud FAMILY, so it's a real cross-check, not a model grading its own work.
 *
 * The prompt builder and the verdict parser are pure + static (unit-tested without a model); only the actual
 * second-opinion call needs a live model, and it degrades to UNSURE (no change) on any failure.
 */
public class Samiksha {

    public enum Verdict { AGREE, DISAGREE, UNSURE }

    /** the outcome of a check: the verdict, plus the judge's correction when it DISAGREED (else ""). */
    public static final class Check {
        public final Verdict verdict;
        public final String correction;
        public Check(Verdict verdict, String correction) {
            this.verdict = verdict;
            this.correction = correction == null ? "" : correction.strip();
        }
    }

    /** a different cloud FAMILY to judge with online (not the proposer's lineup), so it's a genuine cross-check. */
    private static final java.util.List<String> JUDGE_ORDER =
        java.util.List.of("or-qwen", "gemini-3.1-pro", "magistral", "groq", "mistral-medium");
    /** a strong LOCAL model to judge with offline - a different reasoner than the fast tier that answered: the heavy
     *  30B, or VYOM_LOCAL_CHAIR_MODEL (the same answer-role setting as the local debate's chair). */
    static String judgeLocal() { return OllamaModels.localChairModel(); }

    private final AiRouter router;

    public Samiksha(AiRouter router) { this.router = router; }

    /**
     * Cross-examine an answer with a second opinion. Online -> a different cloud family judges; offline -> a
     * different local model judges. Returns UNSURE (no change) on any failure or when no judge is reachable, so a
     * failed check never harms a good answer.
     */
    public Check verify(String question, String answer) {
        if (router == null || question == null || answer == null || answer.isBlank())
            return new Check(Verdict.UNSURE, "");
        String prompt = judgePrompt(question, answer);
        try {
            String second;
            // FAST-FAIL (§A1.1 #6): only take the cloud cross-check path when at least one judge is actually
            // reachable — if the whole JUDGE_ORDER panel is down/429/402, don't pretend-verify in 0.4 s. A dead
            // cloud panel then falls through to the LOCAL judge (AUTO) or to UNSURE/no-change (ONLINE pin).
            if (router.online() && router.cloudEnabled() && !router.clouds().isEmpty() && router.anyAvailable(JUDGE_ORDER))
                // RACE the judge families (parallel) instead of asking them one-by-one. This check runs AFTER the
                // answer already streamed, so a slow head-of-line judge is pure tail latency the user waits through
                // before the turn finishes. Any of JUDGE_ORDER's top families is a valid different-family cross-check,
                // so racing preserves the feature (an independent second opinion) and only cuts the wait.
                second = router.askCloudsRace(prompt, JUDGE_ORDER);
            else if (router.localEnabled())
                second = router.askModel(judgeLocal(), prompt);   // offline cross-check by a second local model
            else
                return new Check(Verdict.UNSURE, "");
            return parseVerdict(second);
        } catch (Exception e) {
            return new Check(Verdict.UNSURE, "");
        }
    }

    /**
     * Grounded check for a WEB-GROUNDED answer, on two axes at once: FAITHFUL (does it follow from the fetched
     * data, or did the model misread a table / invent a figure?) AND COMPLETE (did it answer every part the data
     * can, or silently leave half the question out?). A DIFFERENT check from {@link #verify} - the judge uses ONLY
     * the supplied data, never its own memory (the data is fresher than any training), so it's the safest kind of
     * verification: the ground truth is in hand. DISAGREE carries a corrected answer that is faithful AND complete.
     * Fail-safe: UNSURE (no change) offline or on any error.
     */
    public Check faithful(String dataQuestion, String answer) {
        if (router == null || dataQuestion == null || answer == null || answer.isBlank())
            return new Check(Verdict.UNSURE, "");
        String prompt = faithfulPrompt(dataQuestion, answer);
        try {
            String second;
            if (router.online() && router.cloudEnabled() && !router.clouds().isEmpty() && router.anyAvailable(JUDGE_ORDER))
                second = router.askCloudsRace(prompt, JUDGE_ORDER);   // race the judges (parallel) - see verify()
            else if (router.localEnabled())
                second = router.askModel(judgeLocal(), prompt);
            else
                return new Check(Verdict.UNSURE, "");
            return parseVerdict(second);
        } catch (Exception e) {
            Fault.note("samiksha.faithful", e);   // grounded cross-check failed - say so; the answer stands
            return new Check(Verdict.UNSURE, "");
        }
    }

    // ---- pure logic (unit-tested without a model) --------------------------------------------------------

    /**
     * The grounded-check prompt: judge the answer against the SUPPLIED DATA ONLY, on BOTH axes at once (one call,
     * no extra latency) - faithfulness (every claim follows from the data) AND coverage (the answer actually
     * addresses every part of the question the data can answer). A web synthesis fails either way: by stating
     * something the page didn't say, OR by silently leaving half the question unanswered. Pure + static.
     */
    static String faithfulPrompt(String dataQuestion, String answer) {
        return "Below is a request that includes SOURCE DATA fetched from the web, then an answer someone gave "
             + "from it.\n\n=== REQUEST + SOURCE DATA ===\n" + dataQuestion.strip()
             + "\n\n=== ANSWER GIVEN ===\n" + answer.strip()
             + "\n\nJudge the answer against the SOURCE DATA ONLY - not your own knowledge (the data is more "
             + "current than anything you remember), on BOTH: (1) FAITHFUL - does every factual claim follow from "
             + "the data? and (2) COMPLETE - does it address every part of the request the data can answer, at the "
             + "depth asked, without leaving parts out? Reply on ONE line beginning with exactly one word:\n"
             + "  AGREE     - faithful AND complete, or\n"
             + "  DISAGREE  - a claim is unsupported/misread/invented, OR part of the request was left unanswered; "
             + "then give a corrected answer that is complete and uses ONLY the data, or\n"
             + "  UNSURE    - the data doesn't clearly settle it.\n"
             + "Do not pad a genuinely complete answer. Do not explain; reply with just the verdict (and, for "
             + "DISAGREE, the corrected answer).";
    }

    /**
     * The cross-examination prompt: the judge ANSWERS THE QUESTION ITSELF FIRST (an independent solve), then
     * compares its own answer with the colleague's and returns a verdict. Independent-solve-then-compare is a
     * stronger check than "grade this answer" - the latter anchors the judge to the answer it's shown and drifts
     * toward lazy agreement, whereas solving first makes disagreement mean two reasoners genuinely diverged. The
     * UNSURE rung is deliberately the safe default: a judge that isn't confident must NOT overrule a possibly-
     * correct answer (this is what stops a stale/uncertain judge from "correcting" a right answer to a wrong one).
     * Pure + static.
     */
    static String judgePrompt(String question, String answer) {
        return "First, answer this question YOURSELF, using only facts you are genuinely sure of:\n\""
             + question.strip() + "\"\n\n"
             + "A colleague answered the same question:\n\"" + answer.strip() + "\"\n\n"
             + "Now compare your own answer with theirs, judging strictly on FACTS. Reply on ONE line beginning "
             + "with exactly one word:\n"
             + "  AGREE     - your answer matches theirs (they are correct and not misleading), or\n"
             + "  DISAGREE  - your answer differs AND you are confident theirs is wrong or misleading; then give "
             + "the correct answer after it, or\n"
             + "  UNSURE    - you cannot be confident either way. If you are not sure, choose UNSURE rather than "
             + "overruling a possibly-correct answer.\n"
             + "Do not show your working or explain your choice; reply with just the verdict (and, for DISAGREE, "
             + "the correction).";
    }

    /** parse a judge's reply into a verdict + any correction. Pure + static; defaults to UNSURE (no change). */
    static Check parseVerdict(String reply) {
        if (reply == null || reply.isBlank()) return new Check(Verdict.UNSURE, "");
        String s = reply.strip();
        String up = s.toUpperCase();
        if (up.startsWith("DISAGREE")) {
            String corr = s.substring("DISAGREE".length()).replaceFirst("^[\\s:,.\\-–—]+", "").strip();
            return new Check(Verdict.DISAGREE, corr);
        }
        if (up.startsWith("AGREE"))  return new Check(Verdict.AGREE, "");
        if (up.startsWith("UNSURE")) return new Check(Verdict.UNSURE, "");
        // no clean leading verdict - fall back to the first one that appears, else UNSURE
        int d = up.indexOf("DISAGREE"), a = up.indexOf("AGREE");
        if (d >= 0 && (a < 0 || d <= a)) {
            String corr = s.substring(d + "DISAGREE".length()).replaceFirst("^[\\s:,.\\-–—]+", "").strip();
            return new Check(Verdict.DISAGREE, corr);
        }
        if (a >= 0) return new Check(Verdict.AGREE, "");
        return new Check(Verdict.UNSURE, "");
    }
}
