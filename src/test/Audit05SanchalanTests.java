import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * BRAIN-AUDIT finding #5 (HIGH, research) — Sanchalan claims a "two-rate learner" but had ONE rate,
 * and its first observation overwrote the 0.80 prior (one failure → 0.00).
 *
 * <p>What Part 07 really says (re-read for this fix): §8 "Two learners running at once: a fast
 * process that learns strongly but forgets quickly; a slow process that learns weakly but retains."
 * §11 lists "One learning rate... catastrophic overwrite" as mistake #3.
 *
 * <p>A DETERMINISTIC INTEGRATION test. We run the Sanchalan observe/predict loop directly to test
 * the learning model, verifying that a single transient failure does NOT drop the expected success to 0,
 * and that it genuinely runs two rates.
 */
public class Audit05SanchalanTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    public static void a05_genuine_two_rate_learner_and_no_prior_wipe() throws Exception {
        Path d = Files.createTempDirectory("vyom-a05-sanchalan");
        Sanchalan s = new Sanchalan(null, null, d);

        // A brand new context
        Sanchalan.Prediction p1 = s.predict(new Step("web.search", Map.of()), null);
        check("a05: prior is 0.80", Math.abs(p1.expectedSuccess - Sanchalan.PRIOR_SUCCESS) < 1e-9);

        // One transient failure
        s.observe(p1, 1, false, null);

        // Verify it did not drop to 0.00 (the prior wipe bug)
        double fastRateAfter1Fail = s.successRate("web.search");
        check("a05: ONE transient failure does NOT drop the rate to 0.00", fastRateAfter1Fail > 0.1 && fastRateAfter1Fail < 0.8);

        // Verify that the rate dropped appropriately based on the learning rate
        // (0.80 + 0.30 * (0 - 0.80) = 0.56)
        check("a05: fast rate drops from 0.80 towards 0 (approx 0.56)", Math.abs(fastRateAfter1Fail - 0.56) < 0.1);

        // A subsequent success
        Sanchalan.Prediction p2 = s.predict(new Step("web.search", Map.of()), null);
        Sanchalan.Error e2 = s.observe(p2, 2, true, null);

        // In the buggy version, successRate was 0.00, so a success had RPE +2.00, which was "surprising".
        // Now it should be ~0.56, so RPE is around 1 - (2*0.56 - 1) = 0.88, which is < SURPRISE_THRESHOLD.
        // Wait, predictedReward = 2*0.56-1 = 0.12. actual = 1.0. RPE = 0.88. mag = 0.44.
        // SURPRISE_THRESHOLD is 0.50. So it should NOT be surprising!
        check("a05: next ordinary success is NOT surprising because the prior wasn't wiped", !e2.surprising);

        // Let's reload and verify the slow adapter survives while the fast adapter forgets (reverts to slow).
        // BRAIN-AUDIT R5: model.tsv is now written on a debounce, so flush at the persistence boundary first (the live
        // app's shutdown hook does this) — without it the reload reads no file and sees the 0.80 prior, which the old
        // ±0.05 tolerance silently accepted. The tolerance is tightened so this genuinely tests persistence.
        s.flush();
        Sanchalan sReloaded = new Sanchalan(null, null, d);
        double reloadedRate = sReloaded.successRate("web.search");

        // The slow rate should have been: 0.8 + 0.05 * (0 - 0.8) = 0.76 (after 1st fail)
        // Then: 0.76 + 0.05 * (1 - 0.76) = 0.772 (after 2nd success)
        // Fast rate was 0.56 -> 0.56 + 0.3 * (1 - 0.56) = 0.692
        // Reloaded rate (fastRate) should be equal to the slowRate (~0.772), forgetting the fast deviation.
        check("a05: slow adapter survives reload, fast adapter forgets (rate reverts to slow)", Math.abs(reloadedRate - 0.772) < 0.001);
    }
}
