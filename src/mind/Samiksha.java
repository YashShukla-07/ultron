/**
 * Samiksha (समीक्षा - "examination / verification") - Vyom's real second opinion. Where {@link Ahamkara} reads
 * an answer's WORDING to guess confidence, Samiksha actually CHECKS the claim: it hands the question and the
 * answer to a DIFFERENT model and asks it to judge - AGREE if the answer is right, DISAGREE (with the correction)
 * if it's wrong. Agreement is earned confidence; a disagreement is a genuine signal the answer may be a confident
 * mistake, so the answer is corrected or flagged. This is calibration by cross-examination, not by hedge-words.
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
    /** a strong LOCAL model to judge with offline - a different reasoner than the fast tier that answered. */
    private static final String JUDGE_LOCAL = "qwen2.5:14b";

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
            if (router.online() && router.cloudEnabled() && !router.clouds().isEmpty())
                second = router.askClouds(prompt, JUDGE_ORDER);
            else if (router.localEnabled())
                second = router.askModel(JUDGE_LOCAL, prompt);   // offline cross-check by a second local model
            else
                return new Check(Verdict.UNSURE, "");
            return parseVerdict(second);
        } catch (Exception e) {
            return new Check(Verdict.UNSURE, "");
        }
    }

    // ---- pure logic (unit-tested without a model) --------------------------------------------------------

    /** the cross-examination prompt: a strict judge decides if the answer is right. Pure + static. */
    static String judgePrompt(String question, String answer) {
        return "A colleague was asked this question:\n\"" + question.strip() + "\"\n\n"
             + "They answered:\n\"" + answer.strip() + "\"\n\n"
             + "Judge it strictly on FACTS. Reply on ONE line beginning with exactly one word:\n"
             + "  AGREE     - the answer is correct and not misleading, or\n"
             + "  DISAGREE  - it is wrong or misleading; then give the correct answer after it, or\n"
             + "  UNSURE    - you genuinely cannot tell.\n"
             + "Do not explain your choice; just the verdict (and, for DISAGREE, the correction).";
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
