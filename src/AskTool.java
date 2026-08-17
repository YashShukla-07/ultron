import java.util.List;
import java.util.Map;

public class AskTool implements Tool {

    private final Ai ai;
    private final Conversation conversation;   // recent dialogue, for continuity (may be null)

    public AskTool(AiRouter router) { this(router, null); }
    public AskTool(AiRouter router, Conversation conversation) {
        this.ai = new Ai(router);
        this.conversation = conversation;
    }

    public String name() { return "ask"; }

    public String description() {
        return "Answer a question or explain something using reasoning. Use for questions, explanations, summaries.";
    }

    public List<String> argNames() { return List.of("question"); }

    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object question = args.get("question");
        if (question == null) return ToolResult.fail("missing arg: question");

        // recent dialogue so follow-ups understand the flow ("it", "that", "the last one"),
        // budgeted: sent only when the question actually references it, and capped to 8 turns.
        String flow = conversation != null ? conversation.contextFor(question.toString(), 8) : "";

        // speak as Vyom: warm, capable, honest, occasionally witty
        String prompt = Personality.voice(question.toString(),
                "Answer the following clearly and concisely, in your own voice:" + flow
                + "\n\nQuestion: " + question);
        String answer = ai.ask(prompt, question.toString());   // route by the actual question

        if (answer == null || answer.isBlank()) return ToolResult.fail("no answer");
        return ToolResult.ok(answer.strip());
    }
}