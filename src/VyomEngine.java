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

    private final FileAccess access;
    private final Memory memory;
    private final Backends backends;
    private final Registry registry;
    private final WorkflowEngine engine;
    private final AiRouter router;
    private final Conversation conversation;
    private final AiPlanner planner;
    private final PlanCache planCache;

    private Listener listener;
    public void setListener(Listener l) { this.listener = l; }
    private void status(String s){ if (listener!=null) listener.onStatus(s); }
    private void phase(String p){ if (listener!=null) listener.onPhase(p); }

    public VyomEngine(java.util.Scanner sharedIn) {
        // ---- identical setup to Main.java ----
        access = new FileAccess();
        memory = new Memory();
        backends = new Backends();
        backends.add(new LocalBackend());
        backends.add(new DockerBackend("docker"));
        backends.add(new KaliBackend());
        backends.add(new PhoneBackend());

        registry = new Registry();
        registry.register(new ClockTool());
        registry.register(new WriteTool(access));
        registry.register(new ReadTool(access));
        registry.register(new ListTool(access));
        registry.register(new ShellTool(backends));
        registry.register(new AskTool());
        registry.register(new FindTool(access));
        registry.register(new OpenAppTool(backends));
        registry.register(new WebSearchTool());
        registry.register(new MoveTool(access));
        registry.register(new DeleteTool(access));
        registry.register(new WebFetchTool());
        registry.register(new ImageTool());
        registry.register(new VisionTool(access));

        for (PluginTool p : PluginLoader.load(backends)) {
            registry.register(p);
            status("plugin loaded: " + p.name());
        }

        engine = new WorkflowEngine(registry, new Gate(sharedIn));
        router = new AiRouter()
                .addCloud(CloudModel.groq())
                .addCloud(CloudModel.mistral())
                .addCloud(CloudModel.openrouterSuper())
                .addCloud(CloudModel.openrouterUltra())
                .addCloud(CloudModel.openrouterGemma())
                .addCloud(CloudModel.geminiPro())
                .addCloud(CloudModel.gemini());

        conversation = new Conversation();
        planner = new AiPlanner(registry, memory, router, conversation);
        planCache = new PlanCache();

        status("vyom ready - " + registry.all().size() + " tools");
    }

    public int toolCount(){ return registry.all().size(); }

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
