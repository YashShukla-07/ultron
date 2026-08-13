import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {

        FileAccess access = new FileAccess();
        Memory memory = new Memory();
        Backends backends = new Backends();
        backends.add(new LocalBackend());
        backends.add(new DockerBackend("docker"));
        backends.add(new KaliBackend());
        backends.add(new PhoneBackend());

        Registry registry = new Registry();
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
            System.out.println("  plugin loaded: " + p.name());
        }

        Scanner in = new Scanner(System.in);

        WorkflowEngine engine = new WorkflowEngine(registry, new Gate(in));
        AiRouter router = new AiRouter()
                .addCloud(CloudModel.groq())
                .addCloud(CloudModel.mistral())
                .addCloud(CloudModel.openrouterSuper())
                .addCloud(CloudModel.openrouterUltra())
                .addCloud(CloudModel.openrouterGemma())
                .addCloud(CloudModel.geminiPro())
                .addCloud(CloudModel.gemini());
                
        Conversation conversation = new Conversation();
        AiPlanner planner = new AiPlanner(registry, memory, router, conversation);
        PlanCache planCache = new PlanCache();

        System.out.println("vyom ready - " + registry.all().size() + " tools, "
                + planCache.size() + " remembered tasks");
        System.out.println("commands: tools | runs | resume <id> | remember <fact> | memory | forget <n> | clear | quit");

        while (true) {

            System.out.print("\ngoal> ");

            if (!in.hasNextLine()) break;
            String goal = in.nextLine().strip();

            if (goal.isEmpty()) continue;
            if (goal.equals("quit") || goal.equals("exit")) break;

            if (goal.equals("clear")) {
                conversation.clear();
                System.out.println("  conversation cleared");
                continue;
            }

            if (goal.equals("tools")) {
                for (Tool t : registry.all())
                    System.out.println("  " + t.name() + "  [" + t.risk() + "]  " + t.description());
                continue;
            }

            if (goal.startsWith("remember ")) {
                String fact = goal.substring(9).strip();
                if (fact.isEmpty()) { System.out.println("  remember what?"); continue; }
                memory.remember(fact);
                System.out.println("  remembered: " + fact);
                continue;
            }

            if (goal.equals("memory")) {
                if (memory.isEmpty()) System.out.println("  nothing remembered yet");
                else {
                    int i = 1;
                    for (String f : memory.all()) System.out.println("  " + (i++) + ". " + f);
                }
                continue;
            }

            if (goal.startsWith("forget ")) {
                try {
                    int n = Integer.parseInt(goal.substring(7).strip());
                    System.out.println(memory.forget(n) ? "  forgotten #" + n : "  no fact #" + n);
                } catch (NumberFormatException e) {
                    System.out.println("  usage: forget <number>");
                }
                continue;
            }

            if (goal.equals("runs")) {
                List<String> runs = Journal.listRuns();
                if (runs.isEmpty()) System.out.println("  no saved runs");
                else runs.forEach(r -> System.out.println("  " + r));
                continue;
            }

            if (goal.startsWith("resume ")) {
                String id = goal.substring(7).strip();
                Journal journal = new Journal(id);
                if (!journal.exists()) {
                    System.out.println("  no such run: " + id);
                    continue;
                }
                List<Step> plan = journal.loadPlan();
                System.out.println("resuming " + id + "  (" + plan.size() + " steps)");
                boolean done = engine.run(plan, journal);
                System.out.println(done ? "plan complete" : "plan stopped");
                continue;
            }

            List<Step> plan = planCache.get(goal);
            if (plan != null) {
                System.out.println("(using remembered plan - instant)");
            } else {
                plan = planner.plan(goal);
                // only cache LOCAL plans (7b/14b), never cloud - cloud answers stay fresh
                if (!plan.isEmpty() && !planner.lastPlanUsedCloud()) {
                    planCache.put(goal, plan);
                }
            }

            if (plan.isEmpty()) {
                System.out.println("no steps produced");
                conversation.add(goal, "(couldn't do it)");
                continue;
            }

            String runId = "run-" + System.currentTimeMillis();
            Journal journal = new Journal(runId);
            journal.savePlan(plan);
            System.out.println("running " + plan.size() + " steps  [" + runId + "]");

            boolean done = engine.run(plan, journal);
            System.out.println(done ? "plan complete" : "plan stopped");

            String lastOutput = journal.doneOutputs().values().stream()
                    .reduce((a, b) -> b).orElse("");
            conversation.add(goal, lastOutput);
        }

        System.out.println("bye");
    }
}