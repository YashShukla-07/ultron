import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Council (सभा) - Vyom's multi-model deliberation chamber. Hard questions aren't answered by whichever
 * cloud replies first; they're put to a small council of models that COOPERATE: a proposer drafts an
 * answer, a critic tears it apart, and a chair (the sharpest model) synthesises the final reply in Vyom's
 * voice - correcting whatever the critic caught. Different models lead each seat (via distinct name-orders),
 * so the answer is cross-checked by genuinely different reasoners instead of one model marking its own work.
 *
 * This is the "building where every model talks and cooperates" made concrete. It sits ON TOP of the
 * existing {@link AiRouter} - no new transport - and is a complete no-op when offline or un-keyed
 * ({@link #deliberate} returns null, and the caller falls back to the normal single-model path).
 *
 * The self-upgrade loop: each resolved debate leaves a one-line distilled insight in a queue that
 * {@link Manthan} drains during idle consolidation and folds into the {@link Playbook}, so a hard-won
 * verdict becomes reusable knowledge and Vyom doesn't need the full debate next time. Debates make him
 * permanently smarter, not just smarter for one turn.
 */
public class Council {

    // Distinct seats by DESIGN: each role leads with a different model family, so the debate is a real
    // cross-check instead of one family marking its own work. The chair (CloudPicker.planOrder) leads with
    // Groq's gpt-oss-120b, so the proposer leads with MiniMax-M3 and the critic with GLM-5.2 / Nemotron -
    // three different families in the three seats. Each is just a preference order; askClouds falls through
    // to whatever key is actually available, so the seats degrade gracefully on a thinner keyset.
    private static final List<String> PROPOSE_ORDER  = List.of("or-deepseek", "gemini-2.5-pro", "or-minimax27", "mistral-medium", "or-gemma-flash");
    private static final List<String> CRITIQUE_ORDER = List.of("or-qwen", "magistral", "or-super", "gemini-3.1-pro", "or-lightning");
    // the chair uses the sharpest-first planning order (Claude leads when keyed, else gpt-oss-120b).

    private static final int MAX_INSIGHTS = 20;

    /** words that mark a question worth a full debate even when it's short. */
    private static final List<String> DEBATE_WORDS = List.of(
        "compare", "versus", " vs ", "pros and cons", "trade-off", "tradeoff", "trade off",
        "why ", "how does", "how do", "explain", "analyse", "analyze", "evaluate",
        "difference between", "should i", "which is better", "in depth", "reason");

    private final AiRouter router;
    private final Deque<String> insights = new ArrayDeque<>();   // drained by Manthan into the Playbook

    private volatile String lastTranscript = "";   // for debugging / HUD; the raw proposal+critique

    public Council(AiRouter router) { this.router = router; }

    /**
     * Is this question worth convening the council? Only genuinely hard/analytical questions earn the extra
     * latency of a three-seat debate - greetings, trivia, and quick factual lookups take the normal path.
     * Pure and static so it can be unit-tested without a live model.
     */
    static boolean worthDebating(String goal) {
        if (goal == null) return false;
        String g = goal.toLowerCase().strip();
        if (g.isEmpty()) return false;
        if (g.split("\\s+").length < 4) return false;                 // too short to be a real deliberation
        if (FastRouter.complexity(goal) == FastRouter.Complexity.COMPLEX) return true;
        return DEBATE_WORDS.stream().anyMatch(g::contains);
    }

    /** are there resolved-debate insights waiting to be consolidated? (Manthan asks before a pass.) */
    public synchronized boolean hasInsights() { return !insights.isEmpty(); }

    /** hand Manthan every pending insight and clear the queue (drain-once semantics). */
    public synchronized List<String> drainInsights() {
        List<String> out = new java.util.ArrayList<>(insights);
        insights.clear();
        return out;
    }

    public String lastTranscript() { return lastTranscript; }

    /**
     * Convene the council on a question. Returns the synthesised final answer, or null to signal "no verdict -
     * use the normal path" (offline, un-keyed, cancelled mid-debate, or the proposer produced nothing).
     *
     * @param question the user's question
     * @param flow     recent conversation context to keep continuity (may be empty)
     */
    public String deliberate(String question, String flow) {
        if (question == null || question.isBlank()) return null;
        if (router == null || router.clouds().isEmpty() || !router.online()) return null;   // no-op offline
        if (SpeakStream.cancelled()) return null;
        String ctx = flow == null ? "" : flow;

        // Seat 1 - proposer: a first strong answer with brief reasoning.
        String proposal = router.askClouds(proposePrompt(question, ctx), PROPOSE_ORDER);
        if (proposal == null || proposal.isBlank() || SpeakStream.cancelled()) return null;

        // Seat 2 - critic: a DIFFERENT model attacks the proposal (may be empty -> chair just polishes).
        String critique = router.askClouds(critiquePrompt(question, proposal), CRITIQUE_ORDER);
        if (SpeakStream.cancelled()) return null;

        // Seat 3 - chair: the sharpest model delivers the final answer in Vyom's voice, folding in the critique.
        lastTranscript = "PROPOSAL:\n" + proposal.strip()
                + (critique == null || critique.isBlank() ? "" : "\n\nCRITIQUE:\n" + critique.strip());
        String verdict = router.askClouds(judgePrompt(question, proposal, critique), CloudPicker.planOrder());
        if (verdict == null || verdict.isBlank()) verdict = proposal;   // best effort: fall back to the proposal
        verdict = verdict.strip();

        enqueue(distillInsight(question, verdict));
        return verdict;
    }

    private synchronized void enqueue(String insight) {
        if (insight == null || insight.isBlank()) return;
        insights.remove(insight);
        insights.addLast(insight);
        while (insights.size() > MAX_INSIGHTS) insights.removeFirst();
    }

    // ---- prompts (pure & static so the deliberation logic is unit-testable without a live model) ----

    static String proposePrompt(String question, String flow) {
        return "You are one expert member of a council answering a user's question as accurately as possible.\n"
             + "Give your best answer with brief, honest reasoning. If you are unsure of a fact, say so rather "
             + "than inventing one - the council values truth over confidence."
             + (flow == null || flow.isBlank() ? "" : flow)
             + "\n\nQuestion: " + question + "\n";
    }

    static String critiquePrompt(String question, String proposal) {
        return "You are the CRITIC on an expert council. Another member proposed the answer below to the "
             + "user's question. Your job is to make the final answer better: point out any factual errors, "
             + "flawed reasoning, missing nuance, or a clearer framing. Be specific and concise. If the "
             + "proposal is already fully correct and complete, reply with exactly: SOUND\n\n"
             + "Question: " + question + "\n\n"
             + "Proposed answer:\n" + proposal + "\n";
    }

    static String judgePrompt(String question, String proposal, String critique) {
        String task = "You are the CHAIR of an expert council. A member proposed an answer and a critic "
             + "reviewed it. Produce the FINAL answer for the user: keep what is right, correct whatever the "
             + "critique legitimately caught, and drop anything uncertain. Answer the user directly and "
             + "concisely - do NOT mention the council, the proposal, the critique, or that any review "
             + "happened. Never invent facts; if something genuinely can't be pinned down, say so plainly.\n\n"
             + "Question: " + question + "\n\n"
             + "Proposed answer:\n" + proposal + "\n\n"
             + "Critique:\n" + (critique == null || critique.isBlank() ? "(none)" : critique) + "\n";
        return Personality.voice(question, task);
    }

    /**
     * Distil a resolved debate into one reusable line for the Playbook. Deterministic (no model call): the
     * trimmed question plus the first sentence of the verdict, length-capped. Pure and static for testing.
     */
    static String distillInsight(String question, String answer) {
        if (question == null || answer == null) return "";
        String q = question.strip().replaceAll("\\s+", " ");
        if (q.length() > 90) q = q.substring(0, 90) + "…";
        String a = answer.strip().replaceAll("\\s+", " ");
        int dot = a.indexOf(". ");
        if (dot > 0 && dot < 160) a = a.substring(0, dot + 1);
        if (a.length() > 180) a = a.substring(0, 180) + "…";
        if (q.isEmpty() || a.isEmpty()) return "";
        return "Council settled '" + q + "' -> " + a;
    }
}
