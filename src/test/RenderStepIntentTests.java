/**
 * Root fix for "a joke went to the debate panel": a plan step that PRESENTS earlier results ("Tell the user the joke:
 * ${1}") is classified by its INTENT — the engine hands AskTool the unfilled wording — not by the raw payload pasted
 * into it. The old text heuristic (hasPluginPayload) is now only a fallback for callers that bypass the engine.
 * No lambdas; helpers take parameters.
 */
public class RenderStepIntentTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void the_engine_hands_ask_its_unfilled_wording() {
        java.util.Map<String, Object> a = new java.util.LinkedHashMap<>();
        a.put("question", "Tell the user the joke: ${1}");
        java.util.Map<Integer, String> results = new java.util.HashMap<>();
        results.put(1, "HTTP 200\n{\"setup\":\"S\",\"punchline\":\"P\"}");
        Step filled = WorkflowEngine.fill(new Step("ask", a), results);
        check("render: the question is filled with the earlier result", String.valueOf(filled.args().get("question")).contains("\"punchline\""));
        check("render: …and carries the plan's unfilled wording", "Tell the user the joke: ${1}".equals(filled.args().get(WorkflowEngine.TEMPLATE_ARG)));
        java.util.Map<String, Object> b = new java.util.LinkedHashMap<>();
        b.put("question", "what is 2+2");
        check("render: a step with nothing substituted gets no template", !WorkflowEngine.fill(new Step("ask", b), results).args().containsKey(WorkflowEngine.TEMPLATE_ARG));
        java.util.Map<String, Object> c = new java.util.LinkedHashMap<>();
        c.put("path", "${1}");
        check("render: only `ask` steps get a template (other tools' args unchanged)", !WorkflowEngine.fill(new Step("file.read", c), results).args().containsKey(WorkflowEngine.TEMPLATE_ARG));
    }

    public static void difficulty_is_judged_on_intent_not_payload() {
        String filled = "Tell the user the joke: HTTP 200\n{\"type\":\"general\",\"setup\":\"Why?\",\"punchline\":\"Because.\",\"id\":304}";
        check("intent: a presenting step inherits the user's message", AskTool.intentOf(filled, "Tell the user the joke: ${1}", "tell me a joke").equals("tell me a joke"));
        check("intent: 'tell me a joke' is a SIMPLE turn", Vivek.effective("tell me a joke") == Vivek.Level.SIMPLE);
        check("intent: a DEEP user request keeps its depth through its presenting step",
                Vivek.effective(AskTool.intentOf("Explain: def f(x): return x*2", "Explain: ${1}",
                        "explain in detail how this sorting code works, step by step, and analyse its time and space complexity")) != Vivek.Level.SIMPLE);
        check("intent: no turn in progress → the unfilled wording, slots removed",
                AskTool.intentOf(filled, "Tell the user the joke: ${1}", "").equals("Tell the user the joke:"));
        check("intent: a direct question (no template) is judged as itself", AskTool.intentOf("what is CAP", null, "anything").equals("what is CAP"));
    }

    public static void a_presenting_step_is_framed_around_the_users_message() {
        String q = AskTool.presentingQuestion("Tell the user the joke: {\"setup\":\"S\",\"punchline\":\"P\"}", "tell me a joke");
        check("present: the user's own message leads the question", q.startsWith("The user asked: \"tell me a joke\""));
        check("present: the fetched result is carried", q.contains("\"punchline\":\"P\""));
        check("present: the model is told to deliver it, not react to it", q.contains("deliver it") && q.contains("Don't react"));
        check("present: no turn in progress → the instruction unchanged", AskTool.presentingQuestion("X: ${1}", "").equals("X: ${1}"));
    }
}
