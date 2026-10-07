import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * BRAIN-AUDIT residual <b>R6 (Sanchalan scope)</b> (LOW) — the forward model covers PLAN steps (the WorkflowEngine path,
 * sequential + parallel) but not the tool calls faculties make directly ({@code Grounding.web}, {@code Bodh}'s evidence
 * search, {@code Gyan}'s background gathering) — while {@code Sanchalan}'s javadoc and {@code VyomCore}'s wiring comment
 * both claimed it "wraps every tool step". The scope is deliberate (see BRAIN-AUDIT R6c: Part 07 §11 L157 context
 * smearing + global efferents); the false claim is not.
 *
 * <p>Two parts: (1) a doc-truth guard — neither comment may claim "every tool step" without naming the plan-step scope
 * and the faculties that bypass it; (2) a DETERMINISTIC INTEGRATION pin of the real scope, through one real
 * {@link Registry}: a planned {@code web.search} step run by the real {@link WorkflowEngine} feeds the real
 * {@link Sanchalan}; the same tool called by the real {@link Grounding#web} does not.
 */
public class AuditR6SanchalanScopeTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void r6_sanchalan_scope_comments_are_true() throws Exception {
        String san = Files.readString(Path.of("src", "mind", "Sanchalan.java"));
        String classDoc = san.substring(0, san.indexOf("public final class Sanchalan"));
        check("r6: Sanchalan's javadoc no longer claims it wraps EVERY tool/action step",
                !classDoc.contains("It wraps every tool/action step"));
        check("r6: … it names the plan-step scope and the faculties that bypass it (Grounding, Bodh, Gyan)",
                classDoc.contains("WorkflowEngine") && classDoc.contains("Grounding") && classDoc.contains("Bodh")
                && classDoc.contains("Gyan"));
        String core = Files.readString(Path.of("src", "core", "VyomCore.java"));
        check("r6: VyomCore's wiring comment no longer claims Sanchalan wraps every tool step",
                !core.contains("It wraps every tool step"));
    }

    public static void r6_plan_steps_are_forward_modeled_faculty_lookups_are_not() throws Exception {
        Path d = Files.createTempDirectory("vyom-r6-scope");
        Registry reg = new Registry();
        reg.register(new Tool() {
            public String name() { return "web.search"; }
            public String description() { return "scripted"; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of("query"); }
            public ToolResult run(Map<String, Object> a) { return ToolResult.ok("result for " + a.get("query")); }
        });
        Sanchalan s = new Sanchalan(null, null, d.resolve("sanchalan"));
        WorkflowEngine eng = new WorkflowEngine(reg, new Gate(new java.util.Scanner(""), d.resolve("allow.txt")));
        eng.setSanchalan(s);

        String grounded = Grounding.web(reg, "latest rust release", true);   // a faculty's direct lookup
        check("r6: the faculty-internal lookup really ran through the registry", grounded.contains("result for"));
        check("r6: … and is NOT forward-modeled (documented scope: no smearing into the plan-step context)",
                s.samples("web.search") == 0);

        eng.run(List.of(new Step("web.search", Map.<String, Object>of("query", "latest rust release"))),
                new Journal(d.resolve("j"), "r6"));
        check("r6: the same tool as a PLAN step IS forward-modeled (predict → compare → correct)",
                s.samples("web.search") == 1);
    }
}
