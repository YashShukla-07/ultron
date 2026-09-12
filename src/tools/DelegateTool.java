import java.util.List;
import java.util.Map;

/**
 * agent.run - delegate a self-contained SUB-TASK to a focused worker (docs/JARVIS-ROADMAP.md #7). The
 * worker plans the sub-task and carries it out on its own ISOLATED engine (its own error state), then
 * returns the result. Delegation can't nest (a recursion guard), and every risky sub-step still passes
 * through the shared Gate - so a delegated task is exactly as safe as a normal one.
 */
public class DelegateTool implements Tool {

    private final AiPlanner planner;
    private final Registry registry;
    private final Gate gate;
    private final Checkpoints checkpoints;   // shared undo net, so a worker's file edits are snapshotted too
    private static final ThreadLocal<Boolean> INSIDE = ThreadLocal.withInitial(() -> false);

    public DelegateTool(AiPlanner planner, Registry registry, Gate gate, Checkpoints checkpoints) {
        this.planner = planner; this.registry = registry; this.gate = gate; this.checkpoints = checkpoints;
    }

    public String name() { return "agent.run"; }
    public String description() {
        return "Delegate a self-contained SUB-TASK to a focused worker: it plans and carries out the sub-task "
             + "on its own and returns the result. Use for a chunk of work worth handling on its own (e.g. "
             + "'research X and summarise it', a multi-step side errand). Arg: task (a clear, complete description).";
    }
    public List<String> argNames() { return List.of("task"); }
    public Risk risk() { return Risk.SAFE; }   // the sub-steps themselves are gated individually

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        Object t = args.get("task");
        if (t == null || t.toString().isBlank()) return ToolResult.fail("missing arg: task");
        if (INSIDE.get()) return ToolResult.fail("delegation can't be nested");
        String task = t.toString().strip();

        INSIDE.set(true);
        try {
            List<Step> plan = planner.plan(task);
            if (plan.isEmpty()) return ToolResult.fail("the worker couldn't plan that sub-task");
            WorkflowEngine sub = new WorkflowEngine(registry, gate);   // isolated: its own lastError
            sub.setCheckpoints(checkpoints);                           // but the same undo net
            String runId = "sub-" + System.currentTimeMillis();
            Journal journal = new Journal(runId);
            journal.savePlan(plan);
            boolean done = sub.run(plan, journal);
            String out = journal.doneOutputs().values().stream().reduce((a, b) -> b).orElse("");
            if (!done && out.isBlank()) return ToolResult.fail("sub-task stopped: " + sub.lastError());
            return ToolResult.ok(out.isBlank() ? "sub-task done" : out);
        } catch (Exception e) {
            return ToolResult.fail("sub-task error: " + e.getMessage());
        } finally {
            INSIDE.set(false);
        }
    }
}
