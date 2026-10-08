import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Phase 13 — Action mastery: forward-modeled tool & desktop control (BRAIN-ROADMAP §D Phase 13). The hands get the
 * mind's forward model: every outward Kara/cua ACTION is predicted → compared → corrected, exactly as a plan
 * tool-step is (Phase 4), so an action RPE builds this verb's skill confidence and a large action-surprise reorients.
 *
 * <p><b>Brain basis.</b> Motor system + cerebellar forward models for action (Parts 14/07); basal-ganglia skill
 * automation driven by LOW error, not raw count (Part 06); a large error is salient → reorient (Part 15).
 *
 * <p><b>Verify-first.</b> The live cua driver needs a daemon + OS grants (not available here), so these drive the
 * SAME forward model {@code Kara.perform} invokes — {@code Sanchalan.predict(Step(verb)) → observe(ok)} — on real
 * action verbs, pinning the acceptance deterministically. {@code Kara.perform} is the thin live wrapper that wires
 * this around {@code CuaDriver.call} (the Seema/DesktopSafety gate + confirm-once run in the caller, unchanged).
 */
public class Phase13Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }
    private static Path tmp(String n) throws Exception { return Files.createTempDirectory("vyom-p13-" + n); }
    private static Step act(String verb) { return new Step(verb, java.util.Map.of()); }

    // ---- an action is PREDICTED before it runs, then COMPARED (predicted vs actual, a signed error) ----
    static void actionIsPredictedComparedCorrected() throws Exception {
        Sanchalan s = new Sanchalan(null, new Playbook(tmp("pc").resolve("pb.db")), tmp("san"));
        Sanchalan.Prediction p = s.predict(act("click"), null);
        check("p13 action: an action is predicted before it runs (efference copy)", p.predicted);
        Sanchalan.Error okE = s.observe(p, 0, true, null);
        check("p13 action: a run yields a signed error (predicted vs actual)", okE != null);
        check("p13 action: an at-prior success is a small positive rpe, not surprising", okE.signedRpe > 0 && !okE.surprising);
    }

    // ---- a FAILED action spikes the error, is surprising, raises reorient salience, and ARMS the reorient breaker ----
    static void failedActionSpikesErrorAndReorients() throws Exception {
        Dwar.I.setClock(System::currentTimeMillis);
        Dwar.I.resetMode();                                   // clean breaker state, real clock
        try {
            Sanchalan s = new Sanchalan(null, new Playbook(tmp("pcf").resolve("pb.db")), tmp("sanf"));
            Sanchalan.Prediction p = s.predict(act("type_text"), null);   // prior 0.80 → expects success
            Sanchalan.Error e = s.observe(p, 0, false, "driver error");   // but it FAILED
            check("p13 action: a failed action is surprising (large negative signed error)",
                  e != null && e.surprising && e.signedRpe < 0);
            check("p13 action: a large action-surprise raises reorient salience", e.reorientSalience > 0);
            check("p13 action: and it arms the Dwar reorient breaker for that verb", Dwar.I.breakArmed("type_text"));
        } finally { Dwar.I.resetMode(); }
    }

    // ---- repeated SUCCESS raises this verb's skill confidence (driven by LOW error, Part 06 — not raw count) ----
    static void repeatedSuccessRaisesSkillConfidence() throws Exception {
        Playbook pb = new Playbook(tmp("pcs").resolve("pb.db"));
        Sanchalan s = new Sanchalan(null, pb, tmp("sans"));
        double before = pb.confidence("scroll");
        for (int i = 0; i < 10; i++) { Sanchalan.Prediction p = s.predict(act("scroll"), null); s.observe(p, i, true, null); }
        double after = pb.confidence("scroll");
        check("p13 action: repeated successful actions raise the verb's skill confidence", after > before);
        check("p13 action: confidence stays bounded (≤ 1.0)", after <= 1.0 && after >= 0.0);
    }

    // ---- an action the model has LEARNED to expect to fail is no longer surprising (self-correcting after repeats) ----
    static void repeatedFailureStopsSurprising() throws Exception {
        Sanchalan s = new Sanchalan(null, new Playbook(tmp("pcr").resolve("pb.db")), tmp("sanr"));
        boolean firstSurprising = false, lastSurprising = true;
        for (int i = 0; i < 12; i++) {
            Sanchalan.Prediction p = s.predict(act("drag_broken"), null);
            Sanchalan.Error e = s.observe(p, i, false, "always fails");
            if (i == 0) firstSurprising = e != null && e.surprising;
            if (i == 11) lastSurprising = e != null && e.surprising;
        }
        check("p13 action: the first failure of an action is surprising", firstSurprising);
        check("p13 action: after repeats the model EXPECTS the failure → no longer surprising", !lastSurprising);
    }
}
