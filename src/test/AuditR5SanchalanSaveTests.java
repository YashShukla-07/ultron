import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * BRAIN-AUDIT residual <b>R5</b> (LOW) — {@code Sanchalan.save()} rewrote {@code model.tsv} on EVERY tool step, inside
 * {@code updateModel}, i.e. synchronously on the step's own thread: hot-path disk I/O the latency invariant (§E.1
 * "anything that would add hot-path I/O is pushed behind a precondition") asks to avoid — N steps, N atomic rewrites.
 *
 * <p>A DETERMINISTIC INTEGRATION test: the real {@link WorkflowEngine} running a real multi-step plan with the real
 * {@link Sanchalan} attached (predict → run → observe → updateModel), and a scripted tool that LOOKS AT THE DISK from
 * inside each step — so it observes directly whether an earlier step's thread wrote the model file mid-run.
 */
public class AuditR5SanchalanSaveTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** per-step snapshot of model.tsv taken from INSIDE the running plan (null = file absent at that moment). */
    private static List<String> runPlan(Sanchalan s, Path dir, int steps) throws Exception {
        Path model = dir.resolve("sanchalan").resolve("model.tsv");
        List<String> seen = new ArrayList<>();
        Registry reg = new Registry();
        reg.register(new Tool() {
            public String name() { return "fs.list"; }
            public String description() { return "scripted"; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of(); }
            public ToolResult run(Map<String, Object> a) {
                try { seen.add(Files.exists(model) ? Files.readString(model) : null); } catch (Exception e) { seen.add("?"); }
                return ToolResult.ok("ok");
            }
        });
        WorkflowEngine eng = new WorkflowEngine(reg, new Gate(new java.util.Scanner(""), dir.resolve("allow.txt")));
        eng.setSanchalan(s);
        List<Step> plan = new ArrayList<>();
        for (int i = 0; i < steps; i++) plan.add(new Step("fs.list", Map.<String, Object>of("n", i)));
        eng.run(plan, new Journal(dir.resolve("j"), "r5"));
        return seen;
    }

    public static void r5_no_model_write_on_the_step_thread_during_a_plan() throws Exception {
        Path d = Files.createTempDirectory("vyom-r5");
        Sanchalan s = new Sanchalan(null, null, d.resolve("sanchalan"));
        List<String> seen = runPlan(s, d, 5);
        long midRunWrites = seen.stream().filter(x -> x != null).count();
        check("r5: the plan ran all 5 steps through the real engine + forward model", seen.size() == 5 && s.samples("fs.list") == 5);
        check("r5: NO model.tsv write landed on the step thread mid-plan (saw a written model at "
                + midRunWrites + " of the 5 steps)", midRunWrites == 0);

        // the persistence boundary: one flush writes the whole window ONCE, and a reload gets the learned slow adapter
        // EXACTLY (5 successes from the 0.80 prior at the slow rate 0.05 → 1 − 0.2·0.95⁵) — not merely "close to".
        s.flush();
        check("r5: one batched write for the whole 5-step plan (writes=" + s.writes() + ", was 5)", s.writes() == 1);
        s.flush();
        check("r5: a flush with nothing new to save writes nothing", s.writes() == 1);
        Sanchalan reloaded = new Sanchalan(null, null, d.resolve("sanchalan"));
        double expect = 1.0 - 0.2 * Math.pow(0.95, 5);
        check("r5: the reload holds all 5 observations (samples=" + reloaded.samples("fs.list") + ")",
                reloaded.samples("fs.list") == 5);
        check("r5: the reload holds the learned slow adapter exactly (" + reloaded.successRate("fs.list") + ")",
                Math.abs(reloaded.successRate("fs.list") - expect) < 1e-9);
    }

    public static void r5_the_debounce_timer_persists_without_an_explicit_flush() throws Exception {
        Path d = Files.createTempDirectory("vyom-r5-timer");
        Sanchalan s = new Sanchalan(null, null, d.resolve("sanchalan"));
        s.setSaveDebounceForTest(150);
        runPlan(s, d, 5);
        Path model = d.resolve("sanchalan").resolve("model.tsv");
        long deadline = System.currentTimeMillis() + 5_000;
        Sanchalan reloaded = null;
        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(model)) {
                reloaded = new Sanchalan(null, null, d.resolve("sanchalan"));
                if (reloaded.samples("fs.list") == 5) break;
            }
            Thread.sleep(25);
        }
        check("r5: the background debounce wrote the full model on its own (no flush called)",
                reloaded != null && reloaded.samples("fs.list") == 5);
        check("r5: … in far fewer writes than steps (writes=" + s.writes() + " for 5 steps)", s.writes() >= 1 && s.writes() < 5);
    }

    public static void r5_reversible_legacy_write_every_step() throws Exception {
        Path d = Files.createTempDirectory("vyom-r5-legacy");
        Sanchalan s = new Sanchalan(null, null, d.resolve("sanchalan"));
        s.setSaveDebounceForTest(0);                          // VYOM_SANCHALAN_SAVE_MS=0
        List<String> seen = runPlan(s, d, 5);
        check("r5: debounce 0 restores the legacy per-step write (writes=" + s.writes() + ", mid-plan sightings="
                + seen.stream().filter(x -> x != null).count() + ")",
                s.writes() == 5 && seen.stream().filter(x -> x != null).count() == 4);
    }
}
