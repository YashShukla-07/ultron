import java.nio.file.Files;
import java.nio.file.Path;

/**
 * BRAIN-AUDIT residual <b>R3</b> (LOW) — a stale comment contradicted shipped code. {@code Dhyaan.expectedValueOfControl}'s
 * javadoc still said <i>"Phase 2 is a seam only … neuromodulation is NOT wired yet … the live answer path does not yet
 * consult it"</i>, but Phase 5 shipped exactly that: {@code AskTool} gates the Samiksha cross-check on
 * {@code Dhyaan.worthSpending(stakes, conf, Dhyaan.spendThreshold())}, and {@code spendThreshold()} reads the live
 * {@link Bhaav} bus (ACh lowers the bar). A reader trusting the comment would conclude the EVC gate is inert.
 *
 * <p>Two parts: (1) a doc-truth guard — the javadoc must no longer assert the false "not wired" claim; (2) a
 * DETERMINISTIC INTEGRATION check that the corrected claim is TRUE, through the real global {@link Bhaav#I} bus, the
 * real {@link Dhyaan#spendThreshold()} the live gate reads, and the live gate's own composition (stakes = Dhyaan
 * salience of a real question, decision = {@link Dhyaan#worthSpending}): the SAME turn is skipped at neutral and
 * RUN once ACh rises — neuromodulation is wired into a live decision.
 */
public class AuditR3EvcCommentTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void r3_dhyaan_evc_comment_no_longer_claims_it_is_unwired() {
        String src;
        try { src = Files.readString(Path.of("src", "mind", "Dhyaan.java")); }
        catch (Exception e) { check("r3: Dhyaan.java readable (" + e + ")", false); return; }
        int at = src.indexOf("public static double expectedValueOfControl(");
        int doc = src.lastIndexOf("/**", at);
        String javadoc = (at > 0 && doc >= 0) ? src.substring(doc, at) : "";
        check("r3: found the expectedValueOfControl javadoc", !javadoc.isEmpty());
        check("r3: the javadoc no longer claims neuromodulation is NOT wired",
                !javadoc.contains("NOT wired") && !javadoc.contains("not wired"));
        check("r3: the javadoc no longer claims the live answer path does not consult it",
                !javadoc.contains("does not yet consult") && !javadoc.contains("doing nothing live"));
        check("r3: the javadoc names its real live consumer (the AskTool Samiksha gate via worthSpending)",
                javadoc.contains("AskTool") && javadoc.contains("worthSpending"));
    }

    public static void r3_the_corrected_claim_holds_neuromodulation_moves_a_live_evc_decision() {
        try {
            Bhaav.I.reset();
            String q = "what year did the berlin wall fall";
            Manas.Mood mood = Manas.read(q);
            Vivek.Level lvl = Vivek.classify(q);
            double stakes = Dhyaan.salience(q, mood, lvl);          // the live gate's stakes input
            double thrNeutral = Dhyaan.spendThreshold();             // the live gate's bar, resting bus
            Bhaav.I.set(Bhaav.Signal.turn(0.0, -1, 1.0));           // ACh ↑ (novelty / a prediction-error spike)
            double thrAch = Dhyaan.spendThreshold();
            check("r3: the live spend bar is read from the Bhaav bus (ACh↑ lowers it: "
                    + String.format("%.4f → %.4f", thrNeutral, thrAch) + ")", thrAch < thrNeutral);

            // a confidence that puts this turn's EVC between the two bars: below the resting bar, above the ACh bar
            double mid = (thrNeutral + thrAch) / 2.0;
            double conf = 1.0 - mid / stakes;
            Bhaav.I.reset();
            boolean runNeutral = Dhyaan.worthSpending(stakes, conf, Dhyaan.spendThreshold());
            Bhaav.I.set(Bhaav.Signal.turn(0.0, -1, 1.0));
            boolean runAch = Dhyaan.worthSpending(stakes, conf, Dhyaan.spendThreshold());
            check("r3: the SAME turn is skipped at the resting level and RUN under ACh↑ (EVC gate is live-modulated)",
                    !runNeutral && runAch);
        } finally { Bhaav.I.reset(); }
    }
}
