import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * WorkflowEngine - executes tool steps. Two entry points share one primitive:
 *   - run(List, Journal)          : the classic one-shot path - run a fixed plan to completion (unchanged).
 *   - runStep(Step, RunContext..) : the SINGLE-STEP primitive both paths use; the agentic loop drives this
 *                                   one step at a time, observing each result before choosing the next.
 * See docs/JARVIS-ROADMAP.md (#1 agentic loop).
 */
public class WorkflowEngine {

    private final Registry registry;
    private final Gate gate;

    public WorkflowEngine(Registry registry, Gate gate) {
        this.registry = registry;
        this.gate = gate;
    }

    private String lastError = "";
    /** why the most recent step stopped (empty if it completed). */
    public String lastError() { return lastError; }

    /** JARVIS self-correct hook: given a failed step + its error, return ONE alternative step to try
     *  (same tool with fixed args, or a better tool), or null to give up. Set by VyomEngine. */
    public interface Recovery {
        Step recover(Step failed, String error, Map<Integer, String> resultsSoFar, int stepIndex);
    }
    private Recovery recovery;
    public void setRecovery(Recovery r) { this.recovery = r; }

    /** outcome of a single executed step. */
    public enum StepStatus { OK, SKIPPED, FAILED, DECLINED, STOPPED }

    /** Classic entry point: run a fixed plan to completion. Behavior identical to before the refactor. */
    public boolean run(List<Step> steps, Journal journal) {
        lastError = "";
        RunContext ctx = new RunContext(journal.doneOutputs(), StepBudget.unlimited());
        int n = 0;
        for (Step step : steps) {
            n++;
            StepStatus s = runStep(step, ctx, journal, n);
            if (s == StepStatus.OK || s == StepStatus.SKIPPED) continue;
            return false;   // FAILED, DECLINED, or STOPPED - lastError already set
        }
        return true;
    }

    /**
     * Execute ONE step against the shared RunContext: skip-if-already-done, resolve ${n}, gate, run,
     * self-correct on failure (one alternative), and record to the journal + the observable trace.
     * Sets lastError on FAILED/DECLINED. This is the single primitive the agentic loop is built on.
     */
    public StepStatus runStep(Step step, RunContext ctx, Journal journal, int n) {
        Map<Integer, String> results = ctx.results();

        if (SpeakStream.cancelled()) {
            lastError = "stopped";
            return StepStatus.STOPPED;
        }

        if (results.containsKey(n)) {
            System.out.println("  step " + n + " skipped - already done");
            return StepStatus.SKIPPED;
        }

        Tool tool = registry.get(step.tool());
        if (tool == null) {
            lastError = "unknown tool: " + step.tool();
            journal.record(n, step.tool(), "FAILED", null);
            ctx.record(step.tool(), step.args(), false, lastError);
            System.out.println("  step " + n + " FAILED - " + lastError);
            return StepStatus.FAILED;
        }

        Step filled = fill(step, results);

        if (!gate.approve(tool, filled)) {
            lastError = "you declined " + tool.name();
            journal.record(n, tool.name(), "DECLINED", null);
            ctx.record(tool.name(), filled.args(), false, lastError);
            System.out.println("  step " + n + " DECLINED by user");
            return StepStatus.DECLINED;
        }

        ctx.budget().tick();
        ToolResult result = tool.run(filled.args());

        if (SpeakStream.cancelled()) {
            lastError = "stopped";
            if (result != null && result.ok()) {
                results.put(n, result.output());
                journal.record(n, tool.name(), "DONE", result.output());
                ctx.record(tool.name(), filled.args(), true, result.output());
            }
            return StepStatus.STOPPED;
        }

        if (!result.ok()) {
            String err = result.error() == null ? "" : result.error();
            if ("stopped".equals(err)) {
                lastError = "stopped";
                return StepStatus.STOPPED;
            }
            // JARVIS self-correct: try ONE alternative for this step before giving up.
            if (recovery != null && !SpeakStream.cancelled()) {
                Step alt = null;
                try { alt = recovery.recover(filled, err, results, n); } catch (Exception ignored) {}
                Tool altTool = (alt == null) ? null : registry.get(alt.tool());
                if (altTool != null) {
                    Step altFilled = fill(alt, results);
                    System.out.println("  step " + n + " failed - trying recovery: " + alt.tool());
                    if (gate.approve(altTool, altFilled)) {
                        ctx.budget().tick();
                        ToolResult r2 = altTool.run(altFilled.args());
                        if (r2.ok()) {
                            results.put(n, r2.output());
                            journal.record(n, altTool.name(), "DONE", r2.output());
                            ctx.record(altTool.name(), altFilled.args(), true, r2.output());
                            System.out.println("  step " + n + " recovered via " + altTool.name());
                            return StepStatus.OK;
                        }
                        if (r2.error() != null && !r2.error().isBlank()) err = r2.error();
                    }
                }
            }
            lastError = err;
            journal.record(n, tool.name(), "FAILED", null);
            ctx.record(tool.name(), filled.args(), false, err);
            System.out.println("  step " + n + " FAILED - " + err);
            return StepStatus.FAILED;
        }

        results.put(n, result.output());
        journal.record(n, tool.name(), "DONE", result.output());
        ctx.record(tool.name(), filled.args(), true, result.output());
        System.out.println("  step " + n + " ok - " + result.output());
        return StepStatus.OK;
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
