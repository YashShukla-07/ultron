import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Online routing correctness (§A1.1 V2–V4 + the "draw" misroute). Online = cloud only: the planner's local-action
 * branch plans in the cloud, the planner's local fallback and Gyan's local distil never load a local model where the
 * rule forbids it, and a text question is never raced on the vision models because "drawbacks" contains "draw".
 * Offline behaviour is unchanged; VYOM_ONLINE_ROUTING=0 restores the old routing.
 */
public class OnlineRoutingTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** A router whose network/clouds are scripted and which RECORDS every local-model call. */
    static final class StubRouter extends AiRouter {
        final boolean net;
        final String cloudReply;
        final List<String> localCalls = new ArrayList<>();
        StubRouter(Path brainFile, Brain brain, boolean net, String cloudReply) {
            super(brainFile);
            setBrain(brain);
            this.net = net;
            this.cloudReply = cloudReply;
        }
        @Override public boolean online() { return net; }
        @Override public List<CloudModel> clouds() { return List.of(CloudModel.groq()); }
        @Override public String askClouds(String prompt, List<String> order) { return cloudEnabled() && net ? cloudReply : ""; }
        @Override public String askWithTools(String prompt, String toolsJson, List<String> order) { return ""; }
        @Override public String askModel(String model, String prompt) { localCalls.add(model); return ""; }
    }

    static StubRouter router(AiRouter.Brain brain, boolean net, String cloudReply) throws Exception {
        Path f = Files.createTempFile("vyom-brain", ".txt");
        Files.delete(f);
        f.toFile().deleteOnExit();
        return new StubRouter(f, brain, net, cloudReply);
    }

    static AiPlanner planner(AiRouter r) throws Exception {
        Registry reg = new Registry();
        reg.register(new AskTool(r));
        reg.register(new Tool() {
            public String name() { return "fs.find"; }
            public String description() { return "Find a file by name."; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of("name"); }
            public ToolResult run(java.util.Map<String, Object> a) { return ToolResult.ok(""); }
        });
        Path pb = Files.createTempFile("vyom-playbook", ".txt");
        pb.toFile().deleteOnExit();
        java.lang.reflect.Constructor<Playbook> pc = Playbook.class.getDeclaredConstructor(Path.class);
        pc.setAccessible(true);
        return new AiPlanner(reg, new Memory(), new Lessons(), pc.newInstance(pb), r, new Conversation());
    }

    static void plannerOrderFollowsTheRule() {
        System.clearProperty("VYOM_ONLINE_ROUTING");
        check("route: ONLINE pin, local action -> the cloud chain only (no local 7B)",
                OnlineRouting.plannerOrder(true, true, false, false).equals(List.of("__CLOUDS__")));
        check("route: AUTO online, local action -> cloud first, 7B only as the fallback",
                OnlineRouting.plannerOrder(true, true, true, false).equals(List.of("__CLOUDS__", "qwen2.5:7b")));
        check("route: ONLINE pin, ordinary goal -> no local fallback when every cloud fails",
                OnlineRouting.plannerOrder(true, false, false, false).equals(List.of("__CLOUDS__")));
        check("route: offline local action is unchanged (7B, 7B)",
                OnlineRouting.plannerOrder(false, true, true, false).equals(List.of("qwen2.5:7b", "qwen2.5:7b")));
        check("route: offline COMPLEX is unchanged (30B, 7B)",
                OnlineRouting.plannerOrder(false, false, true, true).equals(List.of("vyom-think:30b", "qwen2.5:7b")));
        check("route: pinned ONLINE with no reachable cloud loads no local model",
                OnlineRouting.plannerOrder(false, true, false, false).isEmpty());
        System.setProperty("VYOM_ONLINE_ROUTING", "0");
        try {
            check("route off: VYOM_ONLINE_ROUTING=0 restores the old local-first order online",
                    OnlineRouting.plannerOrder(true, true, false, false).equals(List.of("qwen2.5:7b", "qwen2.5:7b")));
        } finally { System.clearProperty("VYOM_ONLINE_ROUTING"); }
    }

    static void onlineLocalActionPlansInTheCloud() throws Exception {
        System.clearProperty("VYOM_ONLINE_ROUTING");
        for (AiRouter.Brain b : new AiRouter.Brain[]{AiRouter.Brain.ONLINE, AiRouter.Brain.AUTO}) {
            StubRouter r = router(b, true, "fs.find | name=budget");
            List<Step> plan = planner(r).plan("find my file named budget");
            check("planner " + b + ": 'find my file' is planned by the cloud (fs.find)",
                    !plan.isEmpty() && plan.get(0).tool().equals("fs.find"));
            check("planner " + b + ": no local model was called", r.localCalls.isEmpty());
        }
    }

    static void plannerFallbackHonoursLocalEnabled() throws Exception {
        System.clearProperty("VYOM_ONLINE_ROUTING");
        StubRouter on = router(AiRouter.Brain.ONLINE, true, "");          // every planning cloud fails
        List<Step> plan = planner(on).plan("find my file named budget");
        check("planner ONLINE, clouds all fail: no local model is loaded (V4)", on.localCalls.isEmpty());
        check("planner ONLINE, clouds all fail: degrades to a conversational ask, not a dead end",
                !plan.isEmpty() && plan.get(0).tool().equals("ask"));
        StubRouter off = router(AiRouter.Brain.AUTO, false, "");          // offline
        planner(off).plan("find my file named budget");
        check("planner OFFLINE: still plans on the local 7B (unchanged)", off.localCalls.contains("qwen2.5:7b"));
    }

    static String distill(Gyan g) throws Exception {
        Method m = Gyan.class.getDeclaredMethod("distill", String.class);
        m.setAccessible(true);
        return (String) m.invoke(g, "distil this");
    }

    static void gyanDefersOnline() throws Exception {
        System.clearProperty("VYOM_ONLINE_ROUTING");
        for (AiRouter.Brain b : new AiRouter.Brain[]{AiRouter.Brain.ONLINE, AiRouter.Brain.AUTO}) {
            StubRouter r = router(b, true, "");                            // every distil cloud fails
            String out = distill(new Gyan(new Registry(), r, null));
            check("gyan " + b + ": clouds exhausted -> defers, no local model loaded (V3)", r.localCalls.isEmpty() && out.isEmpty());
        }
        StubRouter local = router(AiRouter.Brain.LOCAL, true, "");
        distill(new Gyan(new Registry(), local, null));
        check("gyan LOCAL pin: still distils on the local model (unchanged)", !local.localCalls.isEmpty());
        check("gyan rule: background may use local only when local is the chosen brain",
                !OnlineRouting.backgroundMayUseLocal(true, true) && !OnlineRouting.backgroundMayUseLocal(true, false)
                && OnlineRouting.backgroundMayUseLocal(false, true));
    }

    static final List<String> VISION_LEAD = List.of("gemini", "gemma4", "or-ling-vl");

    static boolean vision(String goal) { return CloudPicker.order(goal).subList(0, 3).equals(VISION_LEAD); }

    static void drawbacksIsNotAVisionQuestion() {
        System.clearProperty("VYOM_ONLINE_ROUTING");
        check("vision: 'advantages and drawbacks' -> text models", !vision("what are the advantages and drawbacks of nuclear power"));
        check("vision: 'withdraw' -> text models", !vision("how do I withdraw money from an ATM"));
        check("vision: 'drawn' -> text models", !vision("why was the match drawn"));
        check("vision: 'draw a cat' with no image -> text models (this path sends text)", !vision("draw a cat"));
        check("vision: a real image path -> vision models", vision("describe this image /Users/your-user/Desktop/cat.png"));
        check("vision: an image URL -> vision models", vision("what is in this picture https://x.org/a/photo.JPG"));
        check("vision: plural 'images' with attached images -> vision models",
                vision("compare these images\n\nAttached file(s):\n- /Users/your-user/a.jpeg\n- /Users/your-user/b.webp"));
        check("vision: 'photography tips' (no image) -> text models", !vision("photography tips for beginners"));
        System.setProperty("VYOM_ONLINE_ROUTING", "0");
        try {
            check("vision off: VYOM_ONLINE_ROUTING=0 restores the old substring match ('drawbacks' -> vision)",
                    vision("what are the advantages and drawbacks of nuclear power"));
        } finally { System.clearProperty("VYOM_ONLINE_ROUTING"); }
    }
}
