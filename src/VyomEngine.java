import java.util.List;

/**
 * VyomEngine - runs the real Vyom engine for the GUI, without the stdin loop.
 *
 * This is your Main.java's setup block, plus a single run(goal) method that does
 * exactly what one iteration of your goal> loop does. Your Main.java is untouched
 * and still works for the terminal.
 *
 * Place this file in ~/ALPHAP/ultron/src/  (same default package as your engine),
 * so it can use FileAccess, Registry, AiPlanner, etc. directly with no imports.
 *
 * The GUI creates one VyomEngine, then calls run("some goal") per command and shows
 * the returned string. Progress callbacks (Listener) let the orb/HUD react.
 */
public class VyomEngine {

    public interface Listener {
        void onStatus(String line);   // status/log line for the HUD
        void onPhase(String phase);   // "thinking" | "unload" | "download" | "speaking" | "idle"
    }

    private final VyomCore core;
    // aliases onto the shared core, so run()/toolCount() below read the same
    private final Memory memory;
    private final Registry registry;
    private final WorkflowEngine engine;
    private final Conversation conversation;
    private final AiPlanner planner;
    private final PlanCache planCache;

    private Listener listener;
    public void setListener(Listener l) { this.listener = l; }

    /** Route approval prompts for risky tools to a custom handler (e.g. a GUI dialog). */
    public void setApprover(Gate.Approver a) { core.gate.setApprover(a); }
    private void status(String s){ if (listener!=null) listener.onStatus(s); }
    private void phase(String p){ if (listener!=null) listener.onPhase(p); }

    public VyomEngine(java.util.Scanner sharedIn) {
        // ---- shared setup, defined once in VyomCore ----
        core = new VyomCore(sharedIn, name -> status("plugin loaded: " + name));
        memory       = core.memory;
        registry     = core.registry;
        engine       = core.engine;
        conversation = core.conversation;
        planner      = core.planner;
        planCache    = core.planCache;

        status("vyom ready - " + registry.all().size() + " tools");
    }

    public int toolCount(){ return registry.all().size(); }

    /** true if the most recent run's plan was produced by a cloud model (vs local ollama). */
    public boolean lastUsedCloud(){ return planner.lastPlanUsedCloud(); }

    /** name of the cloud model that won the most recent race (empty if local/unknown). */
    public String lastCloudWinner(){ return core.router.lastCloudWinner(); }

    /** Run a single goal (one iteration of Main's loop). Returns the final output. */
    public synchronized String run(String goal) {
        goal = goal == null ? "" : goal.strip();
        if (goal.isEmpty()) return "";

        // built-in commands (mirrors Main.java)
        if (goal.equals("memory")) {
            if (memory.isEmpty()) return "nothing remembered yet";
            StringBuilder sb = new StringBuilder();
            int i = 1; for (String f : memory.all()) sb.append(i++).append(". ").append(f).append("\n");
            return sb.toString().strip();
        }
        if (goal.startsWith("remember ")) {
            String fact = goal.substring(9).strip();
            if (fact.isEmpty()) return "remember what?";
            memory.remember(fact); return "remembered: " + fact;
        }
        if (goal.startsWith("forget ")) {
            try { int n = Integer.parseInt(goal.substring(7).strip());
                return memory.forget(n) ? "forgotten #" + n : "no fact #" + n;
            } catch (NumberFormatException e) { return "usage: forget <number>"; }
        }
        if (goal.equals("clear")) { conversation.clear(); return "conversation cleared"; }
        if (goal.equals("tools")) {
            StringBuilder sb = new StringBuilder();
            for (Tool t : registry.all()) sb.append(t.name()).append("  ").append(t.description()).append("\n");
            return sb.toString().strip();
        }

        // ---- normal goal: plan then run (mirrors Main.java) ----
        phase("thinking");
        List<Step> plan = planCache.get(goal);
        if (plan == null) {
            plan = planner.plan(goal);
            if (!plan.isEmpty() && !planner.lastPlanUsedCloud()) planCache.put(goal, plan);
        } else {
            status("(using remembered plan)");
        }

        if (plan.isEmpty()) {
            conversation.add(goal, "(couldn't do it)");
            phase("idle");
            return "no steps produced";
        }

        String runId = "run-" + System.currentTimeMillis();
        Journal journal = new Journal(runId);
        journal.savePlan(plan);
        status("running " + plan.size() + " steps  [" + runId + "]");
        phase("speaking");

        boolean done = engine.run(plan, journal);

        String lastOutput = journal.doneOutputs().values().stream()
                .reduce((a, b) -> b).orElse("");
        conversation.add(goal, lastOutput);
        phase("idle");
        return lastOutput.isEmpty() ? (done ? "plan complete" : "plan stopped") : lastOutput;
    }
}
