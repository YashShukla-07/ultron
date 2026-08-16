import java.util.List;
import java.util.Map;

public class AskTool implements Tool {

    private final Ai ai;

    public AskTool(AiRouter router) { this.ai = new Ai(router); }

    public String name() { return "ask"; }

    public String description() {
        return "Answer a question or explain something using reasoning. Use for questions, explanations, summaries.";
    }

    public List<String> argNames() { return List.of("question"); }

    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object question = args.get("question");
        if (question == null) return ToolResult.fail("missing arg: question");

        // speak as Vyom: warm, capable, honest, occasionally witty
        String prompt = Personality.voice(question.toString(),
                "Answer the following clearly and concisely, in your own voice:\n\nQuestion: " + question);
        String answer = ai.ask(prompt, question.toString());   // route by the actual question

        if (answer == null || answer.isBlank()) return ToolResult.fail("no answer");
        return ToolResult.ok(answer.strip());
    }
}