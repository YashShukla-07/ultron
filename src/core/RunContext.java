import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * RunContext - the shared state across the steps of ONE goal. It carries three things the agentic loop
 * needs and the classic path already used implicitly:
 *   - results : prior step outputs keyed by index, for ${n} substitution (as before).
 *   - trace   : an ORDERED record of what actually ran and what came back, so the planner can OBSERVE
 *               results and decide the next action (the missing piece for ReAct). See JARVIS-ROADMAP.md.
 *   - budget  : the step/time rail (StepBudget).
 *
 * The classic WorkflowEngine.run() builds one of these internally with an unlimited budget, so behavior
 * is unchanged; the agentic loop will build one with a real budget and read the trace between steps.
 */
public class RunContext {

    private final Map<Integer, String> results;
    private final StepBudget budget;
    private final List<Executed> trace = new ArrayList<>();

    public RunContext(Map<Integer, String> results, StepBudget budget) {
        this.results = (results == null) ? new LinkedHashMap<>() : results;
        this.budget  = (budget == null) ? StepBudget.unlimited() : budget;
    }

    public Map<Integer, String> results() { return results; }
    public StepBudget budget() { return budget; }
    public List<Executed> trace() { return trace; }

    /** the next execution-order index (1-based) - used to key results when the loop appends a step. */
    public int nextIndex() { return trace.size() + 1; }

    /** one executed step and its outcome. */
    /** One executed step. {@code data}: the tool declared its output raw machine content (see ToolResult#data). */
    public record Executed(String tool, Map<String, Object> args, boolean ok, String text, boolean data) {
        public Executed(String tool, Map<String, Object> args, boolean ok, String text) { this(tool, args, ok, text, false); }
    }

    public void record(String tool, Map<String, Object> args, boolean ok, String text) {
        record(tool, args, ok, text, false);
    }

    public void record(String tool, Map<String, Object> args, boolean ok, String text, boolean data) {
        trace.add(new Executed(tool, args, ok, text == null ? "" : text, data));
    }

    /**
     * Compact, model-facing summary of what has happened so far this task (for nextAction + synthesizeAnswer).
     * Each line carries the tool AND its arguments (query, path, command, …), not just the tool name: the
     * loop's next-step reasoner is a fresh prompt each iteration, so without the inputs it can't tell what it
     * already tried - it would blindly re-search the same query or re-read the same file. Showing "what I did
     * (with which inputs) -> what came back" is what lets it observe its OWN history and build on it instead of
     * thrashing. Values are clipped so a giant text/${n} arg can't blow up the prompt. Pure + unit-testable.
     */
    public String renderTrace() {
        if (trace.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nSteps done so far this task (tool + inputs -> result):\n");
        int i = 1;
        for (Executed e : trace) {
            String t = e.text() == null ? "" : e.text().strip();
            if (t.length() > 20000) t = t.substring(0, 20000) + "\n… [TRUNCATED - output too large]";
            String a = renderArgs(e.args());
            sb.append(i++).append(". ").append(e.tool());
            if (!a.isEmpty()) sb.append(" | ").append(a);
            sb.append(e.ok() ? " ->\n" : " -> FAILED:\n").append(t).append("\n\n");
        }
        return sb.toString();
    }

    /** the step's args as "key=value | key=value", each value clipped, empties skipped. Pure + static. */
    static String renderArgs(Map<String, Object> args) {
        if (args == null || args.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> en : args.entrySet()) {
            String v = en.getValue() == null ? "" : en.getValue().toString().replaceAll("\\s+", " ").strip();
            if (v.isEmpty()) continue;
            if (v.length() > 200) v = v.substring(0, 200) + "…";
            if (sb.length() > 0) sb.append(" | ");
            sb.append(en.getKey()).append("=").append(v);
        }
        return sb.toString();
    }
}
