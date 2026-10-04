import java.util.ArrayList;
import java.util.List;

/**
 * Phase 8 — Tuning (BRAIN-ROADMAP §D Phase 8): the dials the Phase 0–7 systems expose, turned for three
 * qualities — FAST output, better UNDERSTANDING, HUNGRY to learn — each change bounded, reversible (a
 * {@code VYOM_*} env dial with its OLD value documented), and GUARDED against its own failure mode
 * (over-fast / over-gating / over-learning). This file PINS the shipped Phase-8 defaults and the
 * no-regression invariants so a later edit that silently moved a dial, or broke parity, fails the suite.
 * The deterministic before/after evidence each change rests on is captured by {@link Phase8Telemetry}
 * (a cloud session cannot run the live app); the live latency/quality confirmation is the Mac checklist
 * in docs/brain-research/PHASE8-LOG.md.
 *
 * <p>Runs with no {@code VYOM_*} set, so these assert the shipped defaults; a user who overrides a dial is
 * opting into their own configuration.
 */
public class Phase8Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    private static final class Clk implements java.util.function.LongSupplier {
        long t = 1_000_000L; public long getAsLong() { return t; }
    }

    // ===================================================================================================
    // FAST — the EVC spend gate. Base HELD at 0.05 (raising it would skip the hard turn, evc≈0.06); the FAST
    //   win is NE urgency raising the bar under arousal. Neutral is byte-parity, and no ordinary turn regresses.
    // ===================================================================================================
    public static void fast_spend_bar_held_and_ne_urgency() {
        check("phase8: SPEND_THRESHOLD held at 0.05 (shipped; env VYOM_SPEND_THRESHOLD)", near(Dhyaan.SPEND_THRESHOLD, 0.05));
        Bhaav neutral = new Bhaav(new Clk());
        check("phase8: neutral NE+ACh ⇒ spend bar == SPEND_THRESHOLD exactly (parity)",
              Dhyaan.spendThresholdFor(neutral) == Dhyaan.SPEND_THRESHOLD);
        // BRAIN-AUDIT #4: the Phase-8 "NE urgency raises the bar → skip verification" is WITHDRAWN (SPEND_NE_SPAN 0.4 →
        // 0): it cited "Part 02 §3 NE = faster, shallower, tighter", which the dossier does not say (§11 L201 NE = "drop
        // held beliefs and re-sample the world" points the other way). Arousal no longer skips any check.
        Bhaav aroused = new Bhaav(new Clk());
        aroused.set(Bhaav.Signal.battery(1.0));
        check("phase8: NE arousal no longer moves the spend bar (verification never skipped for arousal; BRAIN-AUDIT #4)",
              aroused.aroused() && Dhyaan.spendThresholdFor(aroused) == Dhyaan.SPEND_THRESHOLD);
        // bounded both ways (no single signal can slam it out of a sane band).
        Bhaav ach = new Bhaav(new Clk());
        ach.set(Bhaav.Signal.turn(0.0, -1, 1.0));   // ACh ↑ lowers the bar
        check("phase8: the spend bar stays bounded in [0.02, 0.25]",
              Dhyaan.spendThresholdFor(aroused) <= 0.25 && Dhyaan.spendThresholdFor(ach) >= 0.02);
        // OVER-FAST GUARD: at the resting level EVERY careful turn still runs its cross-check (no quality drop
        // on an ordinary turn); only a genuinely TRIVIAL confident+backed turn is skipped.
        double thr = Dhyaan.spendThresholdFor(neutral);
        check("phase8 GUARD(over-fast): a HARD high-stakes turn still RUNS the check at the resting bar",
              Dhyaan.worthSpending(Dhyaan.salience("analyse the trade-offs of this architecture in real depth and then justify it carefully",
                      Manas.Mood.NEUTRAL, Vivek.Level.HARD), Ahamkara.score("A long confident analysis.", true), thr));
        check("phase8 GUARD(over-fast): a confident-but-UNBACKED claim still RUNS (hallucination-risk preserved)",
              Dhyaan.worthSpending(Dhyaan.salience("who is the ceo of openai", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE),
                      Ahamkara.score("It is Sam Altman.", false), thr));
        check("phase8: a trivial confident+backed quip is SKIPPED (the only latency win at rest)",
              !Dhyaan.worthSpending(Dhyaan.salience("what is the capital of france", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE),
                      Ahamkara.score("Paris.", true), thr));
    }

    // ===================================================================================================
    // UNDERSTANDING — the Dwar admit budget 5→6: releases a 6th genuinely-relevant faculty that the old top-5
    //   budget SILENCED on a salient turn (false silence, §E.4), WITHOUT admitting any below-threshold filler
    //   and WITHOUT changing a low-salience turn (where fewer than 6 clear the threshold, so the budget is moot).
    // ===================================================================================================
    public static void understanding_admit_budget_fixes_false_silence() {
        check("phase8: ADMIT_BUDGET raised to 6 (shipped; env VYOM_ADMIT_BUDGET; was 5)", Dwar.ADMIT_BUDGET >= 6);
        check("phase8: ADMIT_THRESHOLD held at 0.08 (shipped; env VYOM_ADMIT_THRESHOLD)", near(Dwar.ADMIT_THRESHOLD, 0.08));

        // all 10 real-relevance faculties firing (max contention) on a SALIENT turn → budget 6 admits one more.
        List<Dwar.Enrichment> ens = mirror(false);   // factual: jagat relevance 0
        Dwar.TurnContext salient = tc(0.50);
        List<String> b5 = admitted(Dwar.I.admit(salient, ens, 5, Dwar.ADMIT_THRESHOLD));
        List<String> b6 = admitted(Dwar.I.admit(salient, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD));
        check("phase8: on a salient turn the top-5 budget admits 5 but 6 admits 6 (the silenced 6th is released)",
              b5.size() == 5 && b6.size() == 6 && b6.containsAll(b5));
        List<String> extra = new ArrayList<>(b6); extra.removeAll(b5);
        check("phase8: the newly-released item is a genuinely-relevant faculty, not filler (antahkarana, rel 0.45)",
              extra.size() == 1 && extra.get(0).equals("antahkarana"));

        // OVER-GATING / under-gating GUARDS:
        // (a) a below-threshold item (jagat on a factual turn, relevance 0 → priority 0) stays suppressed at budget 6.
        check("phase8 GUARD: a below-threshold item stays suppressed even with the larger budget (no filler admitted)",
              !admitted(Dwar.I.admit(salient, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD)).contains("jagat"));
        // (b) a LOW-salience turn where fewer than 6 clear the threshold is UNCHANGED (budget never bites).
        Dwar.TurnContext flat = tc(0.12);
        List<String> f5 = admitted(Dwar.I.admit(flat, ens, 5, Dwar.ADMIT_THRESHOLD));
        List<String> f6 = admitted(Dwar.I.admit(flat, ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD));
        check("phase8 GUARD(not over-admitting): a low-salience turn is unchanged by the bigger budget (OLD==NEW)",
              f5.size() == f6.size() && f5.size() < 6);
    }

    // ===================================================================================================
    // HUNGRY — Sanchalan forward-model learning turned up (base LR 0.25→0.30, ACh→LR span 0.6→0.8, error→drive
    //   0.05→0.08) so learning COMPOUNDS over use. Neutral-parity preserved, bounded ≤0.6 (over-learning guard),
    //   convergence monotone (no oscillation). Prerna drive unchanged in shape; the Gyan coupling is turned up.
    // ===================================================================================================
    public static void hungry_learning_compounds_bounded_and_monotone() {
        check("phase8: SUCCESS_LR turned up to 0.30 (shipped; env VYOM_SUCCESS_LR; was 0.25)", Sanchalan.SUCCESS_LR >= 0.30);
        check("phase8: ACh→LR span turned up to 0.8 (shipped; env VYOM_ACH_LR_SPAN; was 0.6)", near(Sanchalan.achLrSpan(), 0.8));
        check("phase8: error→drive weight turned up to 0.08 (shipped; env VYOM_RPE_TO_PRERNA; was 0.05)", near(Sanchalan.rpeToPrerna(), 0.08));

        java.nio.file.Path dir;
        try { dir = java.nio.file.Files.createTempDirectory("vyom-phase8-lr"); }
        catch (Exception e) { throw new RuntimeException(e); }
        // PARITY: neutral ACh ⇒ effective rate is SUCCESS_LR exactly (the span only scales the deviation from neutral).
        Sanchalan sNeutral = new Sanchalan(null, null, dir, new Bhaav(new Clk()));
        check("phase8: neutral ACh ⇒ effectiveSuccessLr == SUCCESS_LR exactly (parity)",
              sNeutral.effectiveSuccessLr() == Sanchalan.SUCCESS_LR);
        // HUNGRIER: a surprise (ACh↑) raises the rate above the base...
        Bhaav alert = new Bhaav(new Clk()); alert.set(Bhaav.Signal.error(1.0));
        Sanchalan sAlert = new Sanchalan(null, null, dir, alert);
        check("phase8: a surprise (ACh↑) raises the learning rate above the base (learn faster on surprise)",
              sAlert.effectiveSuccessLr() > Sanchalan.SUCCESS_LR);
        // OVER-LEARNING GUARD: the rate is bounded ≤ 0.6 even under a maximal ACh spike.
        Bhaav maxAch = new Bhaav(new Clk());
        for (int i = 0; i < 50; i++) maxAch.set(Bhaav.Signal.error(1.0));
        Sanchalan sMax = new Sanchalan(null, null, dir, maxAch);
        check("phase8 GUARD(over-learning): the learning rate stays bounded ≤ 0.6 under a maximal surprise",
              sMax.effectiveSuccessLr() <= 0.6 + 1e-9 && sMax.effectiveSuccessLr() >= Sanchalan.SUCCESS_LR);

        // COMPOUNDS FASTER + MONOTONE: on the SAME 10 successes the tuned rate climbs the 0.80→1.0 gap faster,
        // and every step moves strictly toward 1.0 (an EMA with rate<1 never overshoots — no oscillation).
        double oldLr = 0.25 * gain(0.8, 0.6), newLr = Sanchalan.SUCCESS_LR * gain(0.8, Sanchalan.achLrSpan());
        oldLr = clampLr(oldLr); newLr = clampLr(newLr);
        double oldRate = Sanchalan.PRIOR_SUCCESS, newRate = Sanchalan.PRIOR_SUCCESS;
        boolean monotone = true;
        for (int n = 0; n < 10; n++) {
            double prevNew = newRate;
            oldRate = oldRate + oldLr * (1.0 - oldRate);
            newRate = newRate + newLr * (1.0 - newRate);
            if (newRate < prevNew || newRate > 1.0 + 1e-9) monotone = false;
        }
        check("phase8: the tuned rate compounds faster (closes more of the prior→1.0 gap over the same uses)", newRate > oldRate);
        check("phase8 GUARD(over-learning): convergence is MONOTONE toward 1.0 (no oscillation/overshoot)", monotone);

        // error→drive: a surprising failure moves momentum MORE than before (0.08 vs 0.05 of the signed RPE).
        check("phase8: a surprising failure folds a larger share of the RPE into drive (hungrier)",
              Math.abs(-1.60 * Sanchalan.rpeToPrerna()) > Math.abs(-1.60 * 0.05) - 1e-9
                  && Math.abs(-1.60 * Sanchalan.rpeToPrerna()) > 0.08 - 1e-9);
    }

    // ---- helpers ----
    private static Dwar.TurnContext tc(double salience) {
        return new Dwar.TurnContext("probe", false, false, Vivek.Level.MEDIUM, Manas.Mood.NEUTRAL, salience);
    }
    /** synthetic enrichments mirroring the REAL relevance table (Enrich.java), so Dwar.admit + Dhyaan.rank are
     *  exercised deterministically without the live stateful singletons. */
    private static List<Dwar.Enrichment> mirror(boolean situational) {
        List<Dwar.Enrichment> es = new ArrayList<>();
        es.add(m("antahkarana", 0.45)); es.add(m("sambandh", 0.35)); es.add(m("sankalp", 0.70));
        es.add(m("jagat", situational ? 1.00 : 0.00)); es.add(m("antara", 0.50)); es.add(m("arc", 0.30));
        es.add(m("prerna", 0.25)); es.add(m("hetu", 0.80)); es.add(m("episodic", 0.60)); es.add(m("atma", 0.70));
        return es;
    }
    private static Dwar.Enrichment m(String name, double rel) {
        return Dwar.enrichment(name, t -> true, t -> rel, t -> Fresh.now("[" + name + "]\n", name, 0.9));
    }
    private static List<String> admitted(Dwar.Admit a) {
        List<String> out = new ArrayList<>();
        for (Dwar.Contribution c : a.contributions) if (c.admitted) out.add(c.faculty);
        return out;
    }
    private static double gain(double level, double span) { return 1.0 + (level - 0.5) * 2.0 * span; }
    private static double clampLr(double lr) { return lr < 0.05 ? 0.05 : (lr > 0.6 ? 0.6 : lr); }
}
