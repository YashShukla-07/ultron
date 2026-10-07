import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Phase 4 — Prediction: the {@link Sanchalan} cerebellar forward model (docs/BRAIN-ROADMAP.md §C.2, §D Phase 4,
 * §E.1/§E.3; docs/brain-research/07-cerebellum.md).
 *
 * <p>Research anchors pinned here: <b>P1</b> "predict → compare → send only the error" (00-synthesis §1);
 * Part 07 (forward model: predict the outcome of every action, compare, learn from the error; reafference
 * cancellation; learned timing; one-shot foresight is the simplification mistake); Part 20 (the prediction
 * error <i>is</i> the reward-prediction-error); Part 06 (skill automation driven by low error, not raw count);
 * Part 15 (a large error is salient → reorient on the one priority field).
 *
 * <p><b>Verify-first (§E.1/§E.3):</b> predict/compare/correct, reafference cancellation, the error→salience
 * reorient, and the Playbook low-error confidence rise are pinned deterministically HERE, before Sanchalan is
 * wired into the live tool loop. Every acceptance criterion in §D Phase 4 has a test below.
 */
public class Phase4Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    private static Path tmp(String tag) {
        try { return Files.createTempDirectory("vyom-sanchalan-" + tag); }
        catch (Exception e) { throw new RuntimeException(e); }
    }
    /** a one-arg step for a tool (args content doesn't matter for the per-tool model). */
    private static Step step(String tool) { return new Step(tool, java.util.Map.of("x", "y")); }

    // ---------------------------------------------------------------------------------------------------
    // 1. predict() is cheap, deterministic, prior-seeded, and degrades to a no-op — never blocks a step.
    // ---------------------------------------------------------------------------------------------------

    public static void predict_prior_and_degradation() {
        Sanchalan s = new Sanchalan(null, null, tmp("predict"));
        // unseen tool → mild-optimism prior, low confidence, no timing model (P1: always predict, cheaply).
        Sanchalan.Prediction p = s.predict(step("fs.read"), null);
        check("phase4: predict is made for an unseen tool (prior)", p.predicted && Math.abs(p.expectedSuccess - Sanchalan.PRIOR_SUCCESS) < 1e-9);
        check("phase4: an unseen tool has low confidence", p.confidence <= 0.2 && p.expectedLatencyMs == 0);
        // a null step / blank tool → no prediction (no-op), so the step can run exactly as today (§E.1).
        check("phase4: a null step yields no prediction (no-op)", !s.predict(null, null).predicted);
        check("phase4: a blank tool yields no prediction (no-op)", !s.predict(new Step("  ", java.util.Map.of()), null).predicted);
        // disabled → predict is a pure no-op (offline/degradation path).
        s.setEnabled(false);
        check("phase4: disabled Sanchalan predicts nothing (degrades to today)", !s.predict(step("fs.read"), null).predicted);
        s.setEnabled(true);
        // predict carries the shared Kalpana/Seema risk read (deferral, no new autonomy).
        check("phase4: a grave step's prediction carries its risk (Seema via Kalpana)",
              s.predict(step("fs.delete"), null).risk == Kalpana.Risk.GRAVE);
    }

    // ---------------------------------------------------------------------------------------------------
    // 2. compare() produces a GRADED, SIGNED reward-prediction-error (Part 20), not pass/fail.
    // ---------------------------------------------------------------------------------------------------

    public static void compare_signed_graded_rpe() {
        Sanchalan s = new Sanchalan(null, null, tmp("compare"));
        Sanchalan.Prediction p = s.predict(step("web.search"), null);   // prior 0.80 → predictedReward +0.60
        // predicted success, GOT FAILURE → large negative RPE, surprising (acceptance #2 core).
        Sanchalan.Error fail = s.compare(p, false, 5);
        check("phase4: predicted-success→failure is a large NEGATIVE rpe", fail.signedRpe < -1.0);
        check("phase4: that failure is surprising (≥ threshold)", fail.surprising && fail.magnitude >= Sanchalan.SURPRISE_THRESHOLD);
        // predicted success, GOT SUCCESS at the prior → small POSITIVE rpe, not surprising.
        Sanchalan.Error ok = s.compare(p, true, 5);
        check("phase4: an at-prior success is a small positive rpe, not surprising", ok.signedRpe > 0 && !ok.surprising);
        // graded: a success the model was SURE of (expectedSuccess≈1) earns ≈0 rpe (habituation to a predicted reward).
        Sanchalan.Prediction sure = new Sanchalan.Prediction("t", Kalpana.Risk.SAFE, 1.0, 1.0, 0, 0, false, true, System.nanoTime());
        check("phase4: a fully-predicted success earns ≈0 rpe (RPE habituates)", Math.abs(s.compare(sure, true, 1).signedRpe) < 1e-9);
        // a failure the model EXPECTED (expectedSuccess≈0) is NOT surprising — self-correcting after repeats.
        Sanchalan.Prediction doomed = new Sanchalan.Prediction("t", Kalpana.Risk.SAFE, 0.05, 1.0, 0, 0, false, true, System.nanoTime());
        check("phase4: an expected failure is not surprising", !s.compare(doomed, false, 1).surprising);
    }

    // ---------------------------------------------------------------------------------------------------
    // 3. Reafference cancellation — a self-caused, EXPECTED change is NOT flagged surprising (acceptance #3).
    // ---------------------------------------------------------------------------------------------------

    public static void reafference_cancellation() {
        Sanchalan s = new Sanchalan(null, null, tmp("reaff"));
        // app.open is self-causing: Vyom opens an app → the front app changes. That success is reafferent.
        check("phase4: app.open is classified self-causing", Sanchalan.isSelfCausing("app.open"));
        check("phase4: a plain read (fs.read) is NOT self-causing", !Sanchalan.isSelfCausing("fs.read"));
        Sanchalan.Prediction open = s.predict(step("app.open"), null);
        Sanchalan.Error e = s.compare(open, true, 5);
        check("phase4: a successful self-caused step is reafference-cancelled", e.reafferenceCancelled && !e.surprising);
        // the Fresh.changedFrom reafference primitive: a change WE caused is cancelled; one we didn't is news.
        Fresh<String> before = Fresh.now("Finder", "frontApp", 1.0);
        Fresh<String> after  = Fresh.now("Safari", "frontApp", 1.0);
        check("phase4: a self-caused front-app change is reafferent (cancelled)", Sanchalan.reafferent(before, after, true));
        check("phase4: the SAME change not caused by us is exafferent (news)", !Sanchalan.reafferent(before, after, false));
        check("phase4: no change at all is never a surprise", !Sanchalan.reafferent(before, Fresh.now("Finder", "frontApp", 1.0), true));
    }

    // ---------------------------------------------------------------------------------------------------
    // 4. A LARGE error raises salience and surfaces as a reorient — published to the Dwar gate (acceptance #2).
    // ---------------------------------------------------------------------------------------------------

    public static void large_error_raises_salient_reorient() {
        Sanchalan s = new Sanchalan(null, null, tmp("reorient"));
        // surprise salience is monotone in magnitude and lands on Dhyaan's field (relevance 1.0).
        check("phase4: a bigger error raises more salience", Sanchalan.surpriseSalience(0.9) > Sanchalan.surpriseSalience(0.2));
        check("phase4: surprise salience is a real reorient (> baseline)", Sanchalan.surpriseSalience(0.8) >= 0.5);
        // correct() on a surprising error publishes a reorient to the Dwar gate (the efferent, §C.2).
        Dwar.I.publish(Sanchalan.SURPRISE_CHANNEL, Fresh.<String>none(Sanchalan.SURPRISE_CHANNEL));   // clear
        Sanchalan.Prediction p = s.predict(step("fs.read"), null);
        Sanchalan.Error surprise = s.compare(p, false, 5);   // predicted success, got failure
        s.correct(surprise);
        check("phase4: a surprise is remembered as lastSurprise", s.lastSurprise() != null && s.lastSurprise().surprising);
        Fresh<String> ch = Dwar.I.read(Sanchalan.SURPRISE_CHANNEL, 60_000);
        check("phase4: the reorient is published to the Dwar gate", ch.present() && ch.value().contains("fs.read"));
        // an as-predicted (non-surprising) outcome publishes no reorient.
        Dwar.I.publish(Sanchalan.SURPRISE_CHANNEL, Fresh.<String>none(Sanchalan.SURPRISE_CHANNEL));
        s.correct(s.compare(s.predict(step("web.search"), null), true, 5));
        check("phase4: an as-predicted outcome raises no reorient", !Dwar.I.read(Sanchalan.SURPRISE_CHANNEL, 60_000).present());
    }

    // ---------------------------------------------------------------------------------------------------
    // 5. The forward model LEARNS: repeated failures stop being surprising; success raises the estimate.
    // ---------------------------------------------------------------------------------------------------

    public static void model_learns_from_error() {
        Sanchalan s = new Sanchalan(null, null, tmp("learn"));
        // first failure on a fresh tool is surprising (prior said it should work)...
        Sanchalan.Error first = s.observe(s.predict(step("fs.read"), null), 1, false, "missing file");
        check("phase4: the FIRST unexpected failure is surprising", first != null && first.surprising);
        // ...but after the model learns this tool keeps failing, a later failure is no longer surprising.
        for (int i = 0; i < 8; i++) s.observe(s.predict(step("fs.read"), null), i + 2, false, "missing file");
        check("phase4: the learned success rate falls toward 0", s.successRate("fs.read") < 0.3);
        Sanchalan.Error later = s.compare(s.predict(step("fs.read"), null), false, 5);
        check("phase4: a now-expected failure is no longer surprising (self-correcting)", !later.surprising);
        // a success RAISES the estimate (the two-rate fast adapter reacting).
        double before = s.successRate("fs.read");
        s.observe(s.predict(step("fs.read"), null), 99, true, null);
        check("phase4: a success raises the learned estimate", s.successRate("fs.read") > before);
        check("phase4: samples count up with observation", s.samples("fs.read") >= 9);
    }

    // ---------------------------------------------------------------------------------------------------
    // 6. Playbook skill confidence rises on LOW error, not raw count (acceptance #4); the error routes to it.
    // ---------------------------------------------------------------------------------------------------

    public static void playbook_confidence_driven_by_low_error() {
        Path db = tmp("pb").resolve("pb.db");
        Playbook pb = new Playbook(db);
        double start = pb.confidence("fs.read");
        check("phase4: an unseen skill sits at the prior", Math.abs(start - Playbook.PRIOR_CONFIDENCE) < 1e-9);
        // repeated LOW-error reinforcement climbs confidence toward 1.
        for (int i = 0; i < 10; i++) pb.reinforce("fs.read", 0.0);
        double high = pb.confidence("fs.read");
        check("phase4: repeated low-error runs raise confidence", high > 0.9);
        // a HIGH-error run pulls it back DOWN even after many reps — driven by error, NOT raw count.
        pb.reinforce("fs.read", 1.0);
        check("phase4: a surprising run lowers confidence despite the long low-error history (not count)", pb.confidence("fs.read") < high);
        // a DIFFERENT skill reinforced the SAME number of times but with HIGH error stays low — count ≠ confidence.
        for (int i = 0; i < 10; i++) pb.reinforce("flaky.tool", 0.9);
        check("phase4: a high-error skill stays low-confidence no matter the count", pb.confidence("flaky.tool") < 0.3);
        check("phase4: low-error skill ends far more confident than the high-error one (same count)",
              pb.confidence("fs.read") > pb.confidence("flaky.tool") + 0.4);

        // and the full correct() path routes a LOW-error (reafferent, self-caused success) step into a rise.
        Sanchalan s = new Sanchalan(null, pb, tmp("pbroute"));
        double b = pb.confidence("app.open");
        for (int i = 0; i < 6; i++) s.correct(s.compare(s.predict(step("app.open"), null), true, 3));
        check("phase4: Sanchalan routes low-error steps into rising Playbook confidence", pb.confidence("app.open") > b);
    }

    // ---------------------------------------------------------------------------------------------------
    // 7. The error routes to Prerna as the RPE (Part 20): a surprising failure moves momentum negative.
    // ---------------------------------------------------------------------------------------------------

    public static void error_routes_to_prerna_as_rpe() {
        Prerna pr = new Prerna(tmp("prerna").resolve("prerna"));
        double m0 = pr.momentum();
        Sanchalan s = new Sanchalan(pr, null, tmp("rperoute"));
        // a run of surprising failures is a negative reward-prediction-error → momentum falls.
        for (int i = 0; i < 5; i++) s.correct(s.compare(s.predict(step("web.search"), null), false, 5));
        check("phase4: surprising failures push Prerna momentum negative (RPE)", pr.momentum() < m0);
        // a fully-predicted success contributes ≈0 (no reward inflation on routine, predicted wins).
        Prerna pr2 = new Prerna(tmp("prerna2").resolve("prerna"));
        Sanchalan s2 = new Sanchalan(pr2, null, tmp("rperoute2"));
        Sanchalan.Prediction sure = new Sanchalan.Prediction("t", Kalpana.Risk.SAFE, 1.0, 1.0, 0, 0, false, true, System.nanoTime());
        double before = pr2.momentum();
        s2.correct(s2.compare(sure, true, 1));
        check("phase4: a fully-predicted success does not inflate momentum (noise floor)", Math.abs(pr2.momentum() - before) < 1e-9);
    }

    // ---------------------------------------------------------------------------------------------------
    // 8. Persistence — the learned model survives a reload (the slow adapter / savings).
    // ---------------------------------------------------------------------------------------------------

    public static void model_persists_and_reloads() {
        Path dir = tmp("persist");
        Sanchalan s = new Sanchalan(null, null, dir);
        for (int i = 0; i < 4; i++) s.observe(s.predict(step("git"), null), i + 1, true, null);
        double fast = s.successRate("git"); int n = s.samples("git");
        s.flush();   // BRAIN-AUDIT R5: the model is written on a debounce — persist at the boundary (the app's shutdown hook)
        Sanchalan reloaded = new Sanchalan(null, null, dir);
        double savings = reloaded.successRate("git");
        // BRAIN-AUDIT #5 (Part 07 §8): the two-rate learner persists the SLOW adapter — the one that
        // "learns weakly but retains". On a reload the fast adapter re-initialises to that retained
        // value, so the reloaded estimate carries real *savings*: it sits ABOVE the naive prior
        // (knowledge was retained across the break) yet BELOW the pre-reload fast estimate (the fast
        // adapter, which "forgets quickly", did not survive). The sample count persists exactly.
        check("phase4: the learned model persists + reloads (slow-adapter savings)",
            reloaded.samples("git") == n
            && savings > Sanchalan.PRIOR_SUCCESS + 1e-9
            && savings < fast - 1e-9);
    }

    // ---------------------------------------------------------------------------------------------------
    // 9. observe() never throws and no-ops a none() prediction (the loop is never broken, §E.1).
    // ---------------------------------------------------------------------------------------------------

    public static void observe_is_a_safe_noop_when_unpredicted() {
        Sanchalan s = new Sanchalan(null, null, tmp("noop"));
        check("phase4: observe(none) is a no-op", s.observe(Sanchalan.Prediction.none(), 1, true, null) == null);
        check("phase4: observe(null) is a no-op", s.observe(null, 1, false, "x") == null);
        // a live prediction observed still returns an error and never throws.
        check("phase4: observe of a real prediction returns an error", s.observe(s.predict(step("fs.read"), null), 1, true, null) != null);
    }
}
