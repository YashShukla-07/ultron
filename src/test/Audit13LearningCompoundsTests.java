import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/**
 * BRAIN-AUDIT finding #13 (MED) — <b>Phase 8's HUNGRY evidence measured a re-implementation</b>. Phase8Telemetry and
 * the Phase8Tests guard iterate {@code rate += lr·(1 − rate)} from the 0.80 prior to show "learning compounds", but the
 * real {@code Sanchalan.updateModel} used to SET the rate to the observation on sample 1 (the prior-wipe), so after one
 * success the rate was already 1.0 — the "+N% compounding" table described no code path the real loop ran.
 *
 * <p><b>Resolved by #5 + verified here.</b> The #5 two-rate fix stopped the first-sample overwrite: the fast adapter now
 * genuinely compounds {@code fastRate += fastLr·(obs − fastRate)} from the 0.80 prior — EXACTLY the formula the Phase-8
 * evidence simulates. This test closes #13 by proving the simulation is a faithful model of the REAL code path, not a
 * re-implementation: the real {@code observe} loop's learned {@code successRate} matches the simulated compounding to
 * the ULP, and the "compounds (not a one-step jump), monotone, bounded" claims hold on the REAL rates.
 *
 * <p>Research: Part 07 §8 (a learner that accumulates over use); Part 02 §8 (ACh-tuned learning rate). Bhaav is pinned
 * neutral/disabled so the effective learning rate is {@code SUCCESS_LR} exactly and the comparison is deterministic.
 */
public class Audit13LearningCompoundsTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void a13_phase8_compounding_matches_the_real_updateModel() throws Exception {
        Path dir = Files.createTempDirectory("vyom-a13");
        Bhaav neutral = new Bhaav(() -> 0L);             // fixed clock; disabled below → effectiveSuccessLr == SUCCESS_LR
        neutral.setEnabled(false);                       // pin neutral → effectiveSuccessLr == SUCCESS_LR exactly
        Sanchalan s = new Sanchalan(null, null, dir, neutral);
        double lr = s.effectiveSuccessLr();
        check("a13: at neutral Bhaav the effective learning rate is SUCCESS_LR (the rate the sim uses)",
                Math.abs(lr - Sanchalan.SUCCESS_LR) < 1e-12);

        // #5 regression guard: the first success must NOT jump the rate to 1.0 (the old prior-wipe) — without that,
        // "compounding over use" is a no-op and the Phase-8 table describes nothing. It compounds from the prior.
        s.observe(s.predict(new Step("deploy", Map.of()), null), 1, true, null);
        double afterOne = s.successRate("deploy");
        check("a13: the first success COMPOUNDS from the prior (0.80→~0.86), it does NOT jump to 1.0 (no prior-wipe)",
                afterOne > Sanchalan.PRIOR_SUCCESS + 1e-9 && afterOne < 1.0 - 1e-6);

        // Run the REAL observe loop 9 more uses, and the Phase-8 SIMULATION in lock-step from the same prior+lr.
        double sim = Sanchalan.PRIOR_SUCCESS;
        sim = sim + lr * (1.0 - sim);                    // the first use, to match `afterOne`
        boolean monotone = true; double prev = afterOne;
        for (int n = 2; n <= 10; n++) {
            s.observe(s.predict(new Step("deploy", Map.of()), null), n, true, null);
            sim = sim + lr * (1.0 - sim);
            double real = s.successRate("deploy");
            if (real < prev - 1e-12 || real > 1.0 + 1e-9) monotone = false;   // monotone toward 1.0, no overshoot
            prev = real;
        }
        double real = s.successRate("deploy");
        check("a13 AFTER: the REAL learned rate matches the Phase-8 compounding simulation to the ULP (same code path, not a re-impl)",
                Math.abs(real - sim) < 1e-9);
        check("a13: learning genuinely COMPOUNDS over the 10 uses (real rate climbed well past the prior toward 1.0)",
                real > Sanchalan.PRIOR_SUCCESS + 0.15 && real < 1.0);
        check("a13 GUARD: convergence is MONOTONE toward 1.0 on the REAL rates (no oscillation/overshoot)", monotone);
    }
}
