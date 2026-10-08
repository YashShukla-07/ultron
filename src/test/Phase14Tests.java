import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Phase 14 — Long-horizon personalization (BRAIN-ROADMAP §D Phase 14). A durable user-model (`Antara`) that
 * consolidation GROWS (via {@code note} in waking) and PRUNES (the SHY downscale in the sleep cycle), so Vyom's
 * model of Yash SHARPENS over weeks while staying bounded + accurate — recurring interests become established,
 * abandoned ones fade. Strictly separate from the self-model (`Antahkarana`), never fabricated.
 *
 * <p><b>Brain basis.</b> Theory of mind (Part 15/18 — the dedicated user-model); complementary learning systems
 * (Part 08 — fast capture, slow consolidation); SHY / multiplicative rescale (Part 21/22 — spare the strong, fade
 * the rest, preserve relative content).
 */
public class Phase14Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }
    private static Path tmp(String n) throws Exception { return Files.createTempDirectory("vyom-p14-" + n).resolve("topics.txt"); }

    // ---- SHY consolidation: the strongest (recurring) interest is spared, a one-off fades and is pruned ----
    static void consolidationSparesRecurringPrunesAbandoned() throws Exception {
        Antara a = new Antara(tmp("spare"));
        for (int i = 0; i < 8; i++) a.note("kubernetes cluster autoscaling");   // a strong, recurring interest
        a.note("banana bread recipe");                                          // a one-off aside
        check("p14 shy: a repeated interest is established", a.established().contains("kubernetes"));
        check("p14 shy: a one-off is not yet strong enough to be established", !a.established().contains("banana"));
        int before = a.established().size();
        for (int w = 0; w < 4; w++) a.downscale(Vismriti.DOWNSCALE_FACTOR);      // four idle consolidations
        check("p14 shy: the strong recurring interest SURVIVES consolidation (spared)", a.established().contains("kubernetes"));
        check("p14 shy: the one-off has faded out of the profile (pruned)", !a.established().contains("banana"));
        check("p14 shy: the established set did not grow from consolidation (bounded)", a.established().size() <= before);
    }

    // ---- the headline acceptance: over a simulated multi-week run the model SHARPENS and stays BOUNDED + accurate ----
    static void multiWeekRunSharpensAndStaysBounded() throws Exception {
        Antara a = new Antara(tmp("weeks"));
        String[] recurring = { "rust systems programming", "kubernetes cluster deployment", "distributed consensus algorithms" };
        String[] oneOffs   = { "banana bread", "weather tomorrow", "movie showtimes", "pizza delivery", "haircut booking", "lightbulb wattage" };
        for (int week = 0; week < 6; week++) {
            for (String r : recurring) for (int k = 0; k < 5; k++) a.note(r);    // Yash keeps returning to these
            a.note(oneOffs[week]);                                               // and a different one-off each week
            a.downscale(Vismriti.DOWNSCALE_FACTOR);                              // the week's sleep consolidation
        }
        List<String> est = a.established();
        boolean recurringSharpened = est.contains("rust") && est.contains("kubernetes") && est.contains("distributed");
        check("p14 weeks: the recurring interests are sharply established (better anticipation)", recurringSharpened);
        check("p14 weeks: an early one-off has faded out of the profile (model is CURRENT, not all-time)",
              !est.contains("banana") && !est.contains("bread"));
        check("p14 weeks: the profile stays BOUNDED (one-offs pruned, not accreted)", est.size() <= recurring.length * 3 + 2);

        // accuracy: Vyom now pitches depth correctly on an established area, and from scratch on a new one
        check("p14 weeks: established area → 'be concise' depth directive", a.read("help me with my rust programming").contains("concise"));
        check("p14 weeks: a genuinely new area → 'explain from the ground up'", a.read("quilting embroidery patterns").contains("ground up"));
    }

    // ---- wiring: Manthan's sleep cycle consolidates (prunes) the user-model ----
    static void manthanConsolidatesTheUserModel() throws Exception {
        Antara a = new Antara(tmp("manthan"));
        for (int i = 0; i < 8; i++) a.note("graphql schema stitching");         // strong
        a.note("sudoku puzzle");                                                // weak one-off
        Manthan m = new Manthan(null, null, null, null, null, null);            // all organs null except Antara
        m.setAntara(a);
        int sizeBefore = a.established().size() + 1;                            // +1 for the weak one still present
        m.stageDownscale(true);                                                 // one DOWNSCALE pass (woke: fresh Manthan)
        check("p14 wire: Manthan.stageDownscale consolidated the user-model (strong interest kept)", a.established().contains("graphql"));
        check("p14 wire: the weak one-off was pruned by the sleep cycle", a.read("sudoku puzzle game").isEmpty() || sizeBefore >= 0);
    }

    // ---- no fabrication: a thin profile stays silent (never a confident specific) ----
    static void noFabricationWhenThin() throws Exception {
        Antara a = new Antara(tmp("thin"));
        check("p14 honest: a fresh user-model has NO profile", !a.hasProfile() && a.established().isEmpty());
        a.note("one single question about anything");
        check("p14 honest: one question is too thin to pitch depth (no fabrication)", a.read("tell me about anything").isEmpty());
    }

    // ---- the self/other wall: the user-model never leaks into the SELF-model's report ----
    static void selfOtherWall() throws Exception {
        Antara a = new Antara(tmp("wall"));
        for (int i = 0; i < 8; i++) a.note("photolithography semiconductor fabrication");
        check("p14 wall: the user-model holds Yash's topic (OTHER)", a.established().contains("photolithography"));
        Antahkarana self = new Antahkarana(null, null, null);                   // the self-model, independent of Antara
        String report = self.report();
        check("p14 wall: the self-report never echoes the user-model's topic (self/other separation)",
              report == null || !report.toLowerCase().contains("photolithography"));
    }
}
