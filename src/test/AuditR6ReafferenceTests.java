import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * BRAIN-AUDIT residual <b>R6 (reafference)</b> (LOW) — {@code Sanchalan.compare} cancelled EVERY successful self-caused
 * step ({@code reaff = selfCaused && ok}), even one the forward model had predicted would FAIL. A predicted self-effect
 * is never surprising anyway (its error is small), so the cancellation only ever changed the outcome in the DEVIATING
 * case — exactly the one the research says to flag: synthesis §2 L15 "cancel self-effects but flag deviations from
 * them"; Part 13 §10 L103 "Subtract the predicted consequences of your own actions, and flag deviations"; Part 13 §11
 * L129 "Self-caused changes are suppressed unless they deviate from expectation".
 *
 * <p>A DETERMINISTIC INTEGRATION test: the real {@link WorkflowEngine} running a self-causing tool ({@code app.open})
 * with the real {@link Sanchalan} attached — the tool fails until the forward model EXPECTS failure, then succeeds. The
 * per-step SANCHALAN trace and the real {@link Dwar} circuit-breaker (armed by a surprise) are observed.
 */
public class AuditR6ReafferenceTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void r6_an_unexpected_self_effect_is_flagged_not_cancelled() throws Exception {
        Path d = Files.createTempDirectory("vyom-r6-reaff");
        final java.util.ArrayDeque<Boolean> next = new java.util.ArrayDeque<>();
        Registry reg = new Registry();
        reg.register(new Tool() {
            public String name() { return "app.open"; }
            public String description() { return "scripted"; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of(); }
            public ToolResult run(Map<String, Object> a) {
                Boolean ok = next.isEmpty() ? Boolean.TRUE : next.poll();
                return ok ? ToolResult.ok("opened") : ToolResult.fail("app not found");
            }
        });
        Sanchalan s = new Sanchalan(null, null, d.resolve("sanchalan"));
        List<String> trace = new ArrayList<>();
        s.setTraceSink(trace::add);
        WorkflowEngine eng = new WorkflowEngine(reg, new Gate(new java.util.Scanner(""), d.resolve("allow.txt")));
        eng.setSanchalan(s);
        List<Step> plan = List.of(new Step("app.open", Map.<String, Object>of("name", "Figma")));
        try {
            // the hands keep failing to open the app → the forward model learns to EXPECT failure
            for (int i = 0; i < 8; i++) { next.add(false); eng.run(plan, new Journal(d.resolve("j"), "fail" + i)); }
            check("r6: the forward model now expects app.open to fail (rate " + s.successRate("app.open") + ")",
                    s.successRate("app.open") < 0.3);
            Dwar.I.consumeBreak(List.of("app.open"));         // clear the breaker the early failures armed

            // … then it unexpectedly WORKS: a self-caused effect that deviates from the prediction
            next.add(true);
            eng.run(plan, new Journal(d.resolve("j"), "ok"));
            String last = trace.isEmpty() ? "" : trace.get(trace.size() - 1);
            check("r6: the deviating self-effect is NOT reafference-cancelled — got: " + last,
                    last.contains("got=OK") && !last.contains("REAFFERENT"));
            check("r6: … it is FLAGGED as a better-than-predicted surprise (REORIENT)",
                    last.contains("REORIENT") && last.contains("better-than-predicted"));
            check("r6: … and reaches the real gate: the circuit-breaker is armed for app.open",
                    Dwar.I.breakArmed("app.open"));
        } finally { Dwar.I.consumeBreak(List.of("app.open")); }

        // parity: a PREDICTED self-effect is still cancelled (the fresh model's 0.80 prior expects the open to work)
        Sanchalan fresh = new Sanchalan(null, null, d.resolve("sanchalan-fresh"));
        Sanchalan.Error e = fresh.compare(fresh.predict(new Step("app.open", Map.of()), null), true, 5);
        check("r6: a predicted self-caused success is still reafference-cancelled and not surprising",
                e.reafferenceCancelled && !e.surprising);
    }
}
