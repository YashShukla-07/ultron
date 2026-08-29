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

    /** Forget the most recent turn - the GUI calls this when it "rewinds" the last command. */
    public void undoLastTurn() { conversation.removeLast(); }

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

        core.prahari.setLog(this::status);   // watchdog state changes -> HUD activity feed (fail loud)
        Kavach.I.setLog(this::status);       // security shield: blocked requests -> HUD activity feed
        status("vyom ready - " + registry.all().size() + " tools");
    }

    /** compact health summary for the HUD, e.g. "clouds 3/4 · ollama up". */
    public String healthSummary(){ return core.prahari.summary(); }

    /** Netra (vision agent) status for the HUD, e.g. "netra gemini" / "netra no vision". */
    public String netraSummary(){ return core.netra.summary(); }
    public boolean netraOk(){ return core.netra.ok(); }

    /** Prahari instance, so the voice front-end (which owns the STT/TTS executors) can wire Vaani. */
    public Prahari prahari(){ return core.prahari; }
    public boolean prahariOk(){ return core.prahari.ok(); }
    public Netra netra(){ return core.netra; }   // for the detail view's read-only accessors

    // Vaani (voice agent) lives with the STT/TTS executors in the GUI; set here for the HUD.
    private Vaani vaani;
    public void setVaani(Vaani v){ this.vaani = v; if (v != null) v.setLog(this::status); }
    public String vaaniSummary(){ return vaani != null ? vaani.summary() : "vaani …"; }
    public boolean vaaniOk(){ return vaani == null || vaani.ok(); }
    public Vaani vaani(){ return vaani; }   // for the detail view's read-only accessors

    public int toolCount(){ return registry.all().size(); }

    private boolean lastFastPath = false;      // did the last run skip planning via the fast path?
    private volatile boolean lastTurnCloud = false;

    /** true if the most recent run answered via a cloud model (vs local ollama). */
    public boolean lastUsedCloud(){ return lastTurnCloud; }

    /** true if the most recent run took the deterministic fast path (no planning LLM call). */
    public boolean lastUsedFastPath(){ return lastFastPath; }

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

        String winnerBefore = core.router.lastCloudWinner();   // to detect if a cloud answered this turn

        // ULTRA-FAST PATH: obvious requests (open/close an app, time/date, a greeting or a
        // simple concept question) become steps deterministically - NO planning LLM round-trip.
        // Validated against the live registry so a rule can never run an unknown tool.
        List<Step> plan = FastRouter.fastPlan(goal);
        if (plan != null && registry.get(plan.get(0).tool()) != null) {
            status("fast path (" + plan.get(0).tool() + ") - no planning needed");
            lastFastPath = true;
        } else {
            lastFastPath = false;
            plan = planCache.get(goal);
            if (plan == null) {
                plan = planner.plan(goal);
                if (!plan.isEmpty() && !planner.lastPlanUsedCloud()) planCache.put(goal, plan);
            } else {
                status("(using remembered plan)");
            }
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

        // cloud vs local for the HUD: fast path -> did a cloud actually answer this turn;
        // planned path -> keep the existing signal (which model produced the plan).
        String winnerAfter = core.router.lastCloudWinner();
        boolean cloudAnswered = !winnerAfter.isBlank() && !winnerAfter.equals(winnerBefore);
        lastTurnCloud = lastFastPath ? cloudAnswered : planner.lastPlanUsedCloud();

        String lastOutput = journal.doneOutputs().values().stream()
                .reduce((a, b) -> b).orElse("");
        // if a step stopped the plan, surface WHY (e.g. the screen-recording hint) instead of a bare "plan stopped"
        if (lastOutput.isEmpty() && !done && !engine.lastError().isBlank())
            lastOutput = engine.lastError();

        conversation.add(goal, lastOutput);
        phase("idle");
        return lastOutput.isEmpty() ? (done ? "plan complete" : "plan stopped") : lastOutput;
    }
}
