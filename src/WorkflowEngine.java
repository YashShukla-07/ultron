import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class WorkflowEngine{

    private final Registry registry;
    private final Gate gate;

    public WorkflowEngine(Registry registry, Gate gate) {
        this.registry = registry;
        this.gate = gate;
    }

    private String lastError = "";
    /** why the most recent run() stopped (empty if it completed). */
    public String lastError() { return lastError; }

    public boolean run(List<Step> steps, Journal journal) {

        lastError = "";
        Map<Integer, String> results = journal.doneOutputs();
        int n = 0;

        for (Step step : steps) {
            n++;

            if (results.containsKey(n)) {
                System.out.println("  step " + n + " skipped - already done");
                continue;
            }

            Tool tool = registry.get(step.tool());

            if (tool == null) {
                lastError = "unknown tool: " + step.tool();
                journal.record(n, step.tool(), "FAILED", null);
                System.out.println("  step " + n + " FAILED - " + lastError);
                return false;
            }

            Step filled = fill(step, results);

            if (!gate.approve(tool, filled)) {
                lastError = "you declined " + tool.name();
                journal.record(n, tool.name(), "DECLINED", null);
                System.out.println("  step " + n + " DECLINED by user");
                return false;
            }

            ToolResult result = tool.run(filled.args());

            if (!result.ok()) {
                lastError = result.error() == null ? "" : result.error();
                journal.record(n, tool.name(), "FAILED", null);
                System.out.println("  step " + n + " FAILED - " + result.error());
                return false;
            }

            results.put(n, result.output());
            journal.record(n, tool.name(), "DONE", result.output());
            System.out.println("  step " + n + " ok - " + result.output());
        }

        return true;
    }

    private static Step fill(Step step, Map<Integer, String> results) {
        Map<String, Object> args = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : step.args().entrySet()) {
            String v = String.valueOf(e.getValue());
            for (Map.Entry<Integer, String> r : results.entrySet()) {
                v = v.replace("${" + r.getKey() + "}", r.getValue());
            }
            args.put(e.getKey(), v);
        }
        return new Step(step.tool(), args);
    }
}