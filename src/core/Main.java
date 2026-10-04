import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {

        Scanner in = new Scanner(System.in);
        VyomCore core = new VyomCore(in, name -> System.out.println("  plugin loaded: " + name));

        Memory memory = core.memory;
        Registry registry = core.registry;
        WorkflowEngine engine = core.engine;
        Conversation conversation = core.conversation;
        AiPlanner planner = core.planner;
        PlanCache planCache = core.planCache;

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

            // Phase 7 — the reportable self-model: "what are you doing / how sure are you?" is answered instantly
            // from the REAL state (model-free), mirroring the built-in reflex in VyomEngine.runInner (the GUI path).
            Antahkarana selfModel = core.mastak.buddhi.antahkarana;
            if (selfModel != null && Antahkarana.isStateQuestion(goal)) {
                String self = selfModel.report();
                if (self != null && !self.isBlank()) { System.out.println(self); conversation.add(goal, self); continue; }
            }

            List<Step> plan = planCache.get(goal);
            boolean fromCache = false;
            if (plan != null) {
                fromCache = true;
                System.out.println("(using remembered plan - instant)");
            } else {
                // learn the plan only if it works (reinforced after a successful run below), never before.
                plan = planner.plan(goal);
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

            // self-learning: a plan that worked is promoted (remembered for instant replay); a remembered
            // plan that failed is demoted and eventually evicted. Fresh cloud plans stay uncached, as before.
            if (done) {
                if (fromCache || !planner.lastPlanUsedCloud()) planCache.reinforce(goal, plan);
            } else if (fromCache) {
                planCache.penalize(goal);
            }

            String lastOutput = journal.doneOutputs().values().stream()
                    .reduce((a, b) -> b).orElse("");
            conversation.add(goal, lastOutput);
        }

        System.out.println("bye");
    }
}
