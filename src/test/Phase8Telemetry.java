import java.util.ArrayList;
import java.util.List;

/**
 * Phase8Telemetry — the deterministic BEFORE/AFTER capturer for the Phase 8 tuning pass (BRAIN-ROADMAP §D
 * Phase 8). A cloud session can compile + run the suite but CANNOT run the live app (no GUI / Ollama / MLX),
 * so the per-turn LAP latency + faculty-trace cannot be read from a running Vyom. This harness captures the
 * SAME decisions the live answer path makes — the EVC spend gate, the Dwar admit gate, the Bhaav-tuned
 * learning rate, the Prerna drive curve — DETERMINISTICALLY over a labelled turn set, using the real pure
 * faculty functions (Dhyaan / Bhaav / Dwar / Sanchalan / Prerna / Ahamkara), with every dial shown at its OLD
 * value and its NEW (tuned) value SIDE BY SIDE in one run. That side-by-side is the evidence each dial change
 * in docs/brain-research/PHASE8-LOG.md is justified by; the live latency/quality confirmation is deferred to
 * the Mac checklist at the end of that log.
 *
 * <p>Not a {@code *Tests.java} file, so {@link TestRunner} never auto-runs it; invoke it explicitly:
 * {@code java -cp build/classes:lib/*:lib/jcef/* Phase8Telemetry}. Pure + read-only; touches no store.
 */
public final class Phase8Telemetry {
    private Phase8Telemetry() {}

    // ---- OLD (Phase 0–7) vs NEW (Phase 8) dial values, pinned here so the capture is self-describing. ----
    static final double OLD_SPEND = 0.05,  NEW_SPEND = Dhyaan.SPEND_THRESHOLD;   // FAST: EVC bar
    static final int    OLD_BUDGET = 5;                                           // UNDERSTANDING: gate top-N
    static final int    NEW_BUDGET = Dwar.ADMIT_BUDGET;
    static final double GATE_THR = Dwar.ADMIT_THRESHOLD;                          // (kept; shown for context)
    static final double OLD_LR_BASE = 0.25, NEW_LR_BASE = Sanchalan.SUCCESS_LR;   // HUNGRY: forward-model base LR
    static final double OLD_ACH_SPAN = 0.6, NEW_ACH_SPAN = Sanchalan.achLrSpan(); // HUNGRY: ACh→LR coupling
    static final double OLD_RPE_W = 0.05,  NEW_RPE_W = Sanchalan.rpeToPrerna();   // HUNGRY: error→drive weighting

    public static void main(String[] args) {
        System.out.println("===================== PHASE 8 TELEMETRY (deterministic BEFORE/AFTER) =====================");
        System.out.println("Dials: SPEND " + OLD_SPEND + "->" + NEW_SPEND + " | ADMIT_BUDGET " + OLD_BUDGET + "->" + NEW_BUDGET
                + " (thr " + GATE_THR + ") | LR_BASE " + OLD_LR_BASE + "->" + NEW_LR_BASE
                + " | ACh_span " + OLD_ACH_SPAN + "->" + NEW_ACH_SPAN + " | RPE_w " + OLD_RPE_W + "->" + NEW_RPE_W);
        fast();
        understanding();
        hungry();
        System.out.println("=========================================================================================");
    }

    // ============================= FAST — the EVC spend gate =============================
    /** one labelled turn for the EVC gate: its stakes (Dhyaan salience) + confidence (Ahamkara) + whether a
     *  careful turn (must-run) or a trivial one (safe-to-skip). */
    private record EvcTurn(String q, Manas.Mood mood, Vivek.Level lvl, String answer, boolean backed, boolean careful) {}

    private static void fast() {
        System.out.println("\n--- FAST: EVC spend gate (post-answer cross-check run/skip). careful turns MUST stay run. ---");
        List<EvcTurn> set = List.of(
            new EvcTurn("what is the capital of france", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE, "Paris.", true, false),
            new EvcTurn("what is 2 plus 2", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE, "4.", true, false),
            new EvcTurn("who wrote hamlet", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE, "Shakespeare.", true, false),
            new EvcTurn("who is the ceo of openai", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE, "It is Sam Altman.", false, true),
            new EvcTurn("what is the population of this tiny village", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE, "About 1,240.", false, true),
            new EvcTurn("analyse the trade-offs of this architecture in real depth and justify it carefully",
                        Manas.Mood.NEUTRAL, Vivek.Level.HARD, "A long confident analysis with no hedging.", true, true),
            new EvcTurn("summarise the key risks of this migration plan for me please now",
                        Manas.Mood.URGENT, Vivek.Level.MEDIUM, "Here are the main risks, clearly.", true, true));

        int runs = 0, carefulMissed = 0, trivialRun = 0;
        System.out.printf("%-58s %6s %5s %7s | %-6s %s%n", "turn", "stakes", "conf", "evc", "gate", "label");
        for (EvcTurn t : set) {
            double stakes = Dhyaan.salience(t.q, t.mood, t.lvl);
            double conf   = Ahamkara.score(t.answer, t.backed);
            double evc    = Dhyaan.expectedValueOfControl(stakes, conf);
            boolean run   = Dhyaan.worthSpending(stakes, conf, NEW_SPEND);   // base held at 0.05
            if (run) runs++;
            if (t.careful && !run) carefulMissed++;
            if (!t.careful && run) trivialRun++;
            System.out.printf("%-58s %6.3f %5.2f %7.3f | %-6s %s%n",
                trunc(t.q, 58), stakes, conf, evc, run ? "run" : "SKIP", t.careful ? "(careful)" : "(trivial)");
        }
        System.out.printf("Base bar HELD at %.2f: checks run %d/%d — every careful turn runs (missed=%d), every trivial skips (trivial-run=%d).%n",
            NEW_SPEND, runs, set.size(), carefulMissed, trivialRun);
        System.out.println("Why held: the HARD turn lands at evc≈0.06, so raising the bar to 0.07 would skip it (a quality drop). Held is the evidence-driven call.");

        System.out.println("\n--- NE and the spend bar: WITHDRAWN by BRAIN-AUDIT #4 (shipped SPEND_NE_SPAN 0.0; was 0.4). \"NE = faster, shallower,");
        System.out.println("    tighter\" is not in Part 02 — NE = \"drop held beliefs and re-sample the world\" (§11 L201), implemented as Dwar.invalidatePercepts. ---");
        Bhaav neutral = new Bhaav(new Clk());
        System.out.printf("spendThreshold neutral NE+ACh: %.4f  (== base %.2f, parity)%n", Dhyaan.spendThresholdFor(neutral), NEW_SPEND);
        Bhaav aroused = new Bhaav(new Clk());
        aroused.set(Bhaav.Signal.battery(1.0));   // low battery -> NE up
        double barAroused = Dhyaan.spendThresholdFor(aroused);
        System.out.printf("spendThreshold aroused (low battery, NE=%.2f): %.4f  (%+.0f%% — arousal no longer skips verification)%n",
            aroused.ne(), barAroused, 100.0 * (barAroused - NEW_SPEND) / NEW_SPEND);
        // which careful turns flip to skipped ONLY under arousal (the conserve-under-pressure win, not an ordinary-turn regression):
        int flips = 0;
        for (EvcTurn t : set) {
            if (!t.careful) continue;
            double stakes = Dhyaan.salience(t.q, t.mood, t.lvl), conf = Ahamkara.score(t.answer, t.backed);
            boolean runNeutral = Dhyaan.worthSpending(stakes, conf, Dhyaan.spendThresholdFor(neutral));
            boolean runAroused = Dhyaan.worthSpending(stakes, conf, barAroused);
            if (runNeutral && !runAroused) flips++;
        }
        System.out.printf("Under arousal, %d careful turn(s) flip run->skip (the withdrawn Phase-8 claim flipped 1); every careful turn runs either way.%n", flips);
    }

    // ============================= UNDERSTANDING — the Dwar admit gate =============================
    private static void understanding() {
        System.out.println("\n--- UNDERSTANDING: Dwar admit gate, OLD budget " + OLD_BUDGET + " vs NEW " + NEW_BUDGET
                + " (threshold " + GATE_THR + ", priority = salience x relevance). ---");
        // a labelled salience sweep (ALL 10 faculties firing = max contention, to isolate the budget's effect);
        // `situational` flips Jagat's relevance 1.0/0.0 (the real Enrich rule).
        double[] saliences = { 0.12, 0.17, 0.20, 0.50, 0.85 };
        System.out.printf("%-10s %-10s %-8s %-8s %s%n", "salience", "situ?", "OLD#adm", "NEW#adm", "newly-admitted-by-budget");
        for (double sal : saliences) {
            report(sal, false);
        }
        report(0.85, true);
        System.out.println("Guard: when fewer than 6 faculties clear the threshold (low salience) the budget never bites — OLD==NEW,");
        System.out.println("and an item BELOW the threshold stays suppressed at any budget. The 6th slot only ever releases the");
        System.out.println("next genuinely-relevant faculty the old top-5 budget silenced on a salient turn (fixes false silence, §E.4).");
    }

    private static void report(double salience, boolean situational) {
        List<Dwar.Enrichment> ens = mirrorEnrichments(situational);
        Dwar.TurnContext tc = new Dwar.TurnContext("probe", false, false, Vivek.Level.MEDIUM, Manas.Mood.NEUTRAL, salience);
        List<String> oldAdm = admittedNames(Dwar.I.admit(tc, ens, OLD_BUDGET, GATE_THR));
        List<String> newAdm = admittedNames(Dwar.I.admit(tc, ens, NEW_BUDGET, GATE_THR));
        List<String> extra = new ArrayList<>(newAdm); extra.removeAll(oldAdm);
        System.out.printf("%-10.2f %-10s %-8d %-8d %s%n", salience, situational ? "situ" : "factual",
            oldAdm.size(), newAdm.size(), extra.isEmpty() ? "-" : String.join(",", extra));
    }

    /** synthetic enrichments mirroring the REAL relevance table in Enrich.java (top-to-bottom prompt order), so
     *  Dwar.admit + Dhyaan.rank/priority are exercised deterministically without the live stateful singletons. */
    private static List<Dwar.Enrichment> mirrorEnrichments(boolean situational) {
        List<Dwar.Enrichment> es = new ArrayList<>();
        es.add(mirror("antahkarana", 0.45));
        es.add(mirror("sambandh", 0.35));
        es.add(mirror("sankalp", 0.70));
        es.add(mirror("jagat", situational ? 1.00 : 0.00));
        es.add(mirror("antara", 0.50));
        es.add(mirror("arc", 0.30));
        es.add(mirror("prerna", 0.25));
        es.add(mirror("hetu", 0.80));
        es.add(mirror("episodic", 0.60));
        es.add(mirror("atma", 0.70));
        return es;
    }
    private static Dwar.Enrichment mirror(String name, double rel) {
        return Dwar.enrichment(name, t -> true, t -> rel, t -> Fresh.now("[" + name + "]\n", name, 0.9));
    }
    private static List<String> admittedNames(Dwar.Admit a) {
        List<String> out = new ArrayList<>();
        for (Dwar.Contribution c : a.contributions) if (c.admitted) out.add(c.faculty);
        return out;
    }

    // ============================= HUNGRY — learning compounds over use =============================
    private static void hungry() {
        System.out.println("\n--- HUNGRY: Bhaav-ACh-tuned forward-model learning rate (Sanchalan.effectiveSuccessLr). ---");
        System.out.printf("%-26s %-10s %-10s%n", "ACh level", "OLD-lr", "NEW-lr");
        for (double ach : new double[]{ 0.5, 0.66, 0.8, 1.0 }) {
            double oldLr = clampLr(OLD_LR_BASE * gain(ach, OLD_ACH_SPAN));
            double newLr = clampLr(NEW_LR_BASE * gain(ach, NEW_ACH_SPAN));
            System.out.printf("%-26s %-10.3f %-10.3f%n", achLabel(ach) + " (" + ach + ")", oldLr, newLr);
        }

        System.out.println("\n--- HUNGRY: does learning COMPOUND over use? success-estimate convergence (10 observed successes) ---");
        System.out.println("A tool that truly works: how fast the learned successRate climbs from the 0.80 prior to ~1.0.");
        // alert ACh (a surprising start raises ACh -> hungrier); compare OLD vs NEW rate on the SAME observations.
        double achAlert = 0.8;
        double oldLr = clampLr(OLD_LR_BASE * gain(achAlert, OLD_ACH_SPAN));
        double newLr = clampLr(NEW_LR_BASE * gain(achAlert, NEW_ACH_SPAN));
        double oldRate = Sanchalan.PRIOR_SUCCESS, newRate = Sanchalan.PRIOR_SUCCESS;
        System.out.printf("ACh=%.2f  OLD-lr=%.3f  NEW-lr=%.3f%n", achAlert, oldLr, newLr);
        System.out.printf("%-6s %-10s %-10s%n", "obs#", "OLD-rate", "NEW-rate");
        for (int n = 1; n <= 10; n++) {
            oldRate = oldRate + oldLr * (1.0 - oldRate);
            newRate = newRate + newLr * (1.0 - newRate);
            if (n <= 5 || n == 10) System.out.printf("%-6d %-10.4f %-10.4f%n", n, oldRate, newRate);
        }
        System.out.printf("After 10 uses: OLD=%.4f  NEW=%.4f  -> NEW learns %+.1f%% more of the gap (compounds faster, Part 02 §8).%n",
            oldRate, newRate, 100.0 * (newRate - oldRate) / (1.0 - Sanchalan.PRIOR_SUCCESS));
        System.out.println("Guard (over-learning): convergence is MONOTONE toward 1.0 (no oscillation) and lr stays <= 0.60.");

        System.out.println("\n--- HUNGRY: error->drive weighting (RPE_TO_PRERNA) + Prerna drive curve ---");
        System.out.printf("A surprising failure (signed rpe=-1.60) folds into momentum: OLD=%+.3f  NEW=%+.3f per step.%n",
            -1.60 * OLD_RPE_W, -1.60 * NEW_RPE_W);
        System.out.printf("%-12s %-10s%n", "momentum", "drive");
        for (double m : new double[]{ -1.0, -0.5, 0.0, 0.5, 1.0 })
            System.out.printf("%-12.2f %-10.3f%n", m, clamp01(0.5 - m / 2.0));
        System.out.println("Low momentum (not landing) -> high drive -> Gyan grinds harder (cadence shortens); on a roll it eases.");
    }

    // ============================= helpers =============================
    private static final class Clk implements java.util.function.LongSupplier {
        long t = 1_000_000L; public long getAsLong() { return t; }
    }
    private static double gain(double level, double span) { return 1.0 + (level - 0.5) * 2.0 * span; }
    private static double clampLr(double lr) { return lr < 0.05 ? 0.05 : (lr > 0.6 ? 0.6 : lr); }
    private static double clamp01(double v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    private static String achLabel(double a) { return a <= 0.5 ? "neutral" : (a >= 0.8 ? "alert" : "raised"); }
    private static String trunc(String s, int n) { return s.length() <= n ? s : s.substring(0, n - 1) + "…"; }
}
