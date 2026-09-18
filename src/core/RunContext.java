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
    public record Executed(String tool, Map<String, Object> args, boolean ok, String text) {}

    public void record(String tool, Map<String, Object> args, boolean ok, String text) {
        trace.add(new Executed(tool, args, ok, text == null ? "" : text));
    }

    /** compact, model-facing summary of what has happened so far this task (for nextAction's context). */
    public String renderTrace() {
        if (trace.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nSteps done so far this task (tool -> result):\n");
        int i = 1;
        for (Executed e : trace) {
            String t = e.text() == null ? "" : e.text().strip();
            if (t.length() > 20000) t = t.substring(0, 20000) + "\n… [TRUNCATED - output too large]";
            sb.append(i++).append(". ").append(e.tool())
              .append(e.ok() ? " ->\n" : " -> FAILED:\n").append(t).append("\n\n");
        }
        return sb.toString();
    }
}
