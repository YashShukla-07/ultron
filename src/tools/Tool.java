import java.util.List;
import java.util.Map;

public interface Tool {
    enum Risk { SAFE, WRITE, DANGEROUS }
    String name();
    String description();
    Risk risk();
    List<String> argNames();
    default List<String> requiredArgs() { return argNames(); }
    ToolResult run(Map<String, Object> args);

    /**
     * OPTIONAL one-line planner hint: "when should the model reach for me, and what should it NOT confuse me
     * with?". Empty by default. The planner folds every non-blank hint into the prompt automatically, so a
     * tool registered at runtime - a plugin, an MCP tool, or a self-authored tool.create - carries its OWN
     * usage guidance into planning without anyone editing AiPlanner. This is what lets the planner adapt to
     * FUTURE tools: description() says what the tool is, planHint() says when to choose it. Keep it to one
     * short sentence, no newlines.
     */
    default String planHint() { return ""; }
}
