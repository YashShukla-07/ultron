/**
 * Phase 5 — Neuromodulation: {@link Bhaav} (NE / 5-HT / ACh) + the EVC seams
 * (docs/BRAIN-ROADMAP.md §C.3, §D Phase 5, §B.2, §E.1, §E.4; docs/brain-research/02-neurotransmitters-
 * neuromodulators.md §3/§8/§10/§11, 03-brainstem-ras.md, 00-synthesis.md P4/P11/P13).
 *
 * <p><b>Research anchors pinned here.</b> Part 02: NE = arousal → faster/shallower/tighter; 5-HT = patience →
 * deeper deliberation (no tone: §11 mistake #2, BRAIN-AUDIT #1); ACh = attention/learning-rate → sample more/learn faster; §11 "separate decay constants,
 * actively cleared — a surprise still set three turns later is a bug"; §10.7 "broadcast, then local gating".
 * P13 EVC "spend control where it pays". §E.4 mitigation: neutral-gain default, bounded ranges, per-consumer
 * opt-in — Bhaav is additive, never a single point of failure.
 *
 * <p><b>Verify-first (§E.1/§E.3).</b> The bus (set/ne/sht/ach), each consumer's gain read, and the EVC gate are
 * pinned deterministically HERE before anything is wired live, and NEUTRAL Bhaav is proven to equal today's
 * behaviour (parity) for every consumer. A clock seam makes the decay math deterministic without sleeping.
 */
public class Phase5Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    private static boolean near(double a, double b) { return Math.abs(a - b) < 1e-9; }

    // a controllable clock so decay is deterministic (no Thread.sleep in a test).
    private static final class Clk implements java.util.function.LongSupplier {
        long t = 1_000_000L;
        public long getAsLong() { return t; }
        void advance(long ms) { t += ms; }
    }

    // ---------------------------------------------------------------------------------------------------
    // 1. NEUTRAL is the resting state, and a disabled Bhaav is pinned there (§E.4 neutral-gain default).
    // ---------------------------------------------------------------------------------------------------
    public static void neutral_is_the_resting_state() {
        Bhaav b = new Bhaav(new Clk());
        check("phase5: an untouched Bhaav reads neutral NE", near(b.ne(), Bhaav.NEUTRAL));
        check("phase5: an untouched Bhaav reads neutral 5-HT", near(b.sht(), Bhaav.NEUTRAL));
        check("phase5: an untouched Bhaav reads neutral ACh", near(b.ach(), Bhaav.NEUTRAL));
        check("phase5: neutral is not 'aroused' / 'calm' / 'alert' (deadband)", !b.aroused() && !b.calm() && !b.alert());
        // a strong signal into a DISABLED bus moves nothing — it stays pinned at neutral (degrade to today).
        b.setEnabled(false);
        b.set(Bhaav.Signal.battery(1.0));
        b.set(Bhaav.Signal.error(1.0));
        check("phase5: a disabled Bhaav ignores signals and stays neutral",
              near(b.ne(), Bhaav.NEUTRAL) && near(b.ach(), Bhaav.NEUTRAL) && near(b.sht(), Bhaav.NEUTRAL));
    }

    // ---------------------------------------------------------------------------------------------------
    // 2. The gain contract is neutral-parity BY CONSTRUCTION: gain(0.5, span) == 1.0 exactly, for any span.
    //    This is what guarantees every consumer gets its OLD constant back at neutral (§E.4 per-consumer opt-in).
    // ---------------------------------------------------------------------------------------------------
    public static void gain_is_exactly_one_at_neutral() {
        for (double span : new double[]{0.0, 0.3, 0.6, 1.0, -0.5, -0.4}) {
            check("phase5: gain(neutral," + span + ") == 1.0 exactly (parity)", Bhaav.gain(Bhaav.NEUTRAL, span) == 1.0);
        }
        // direction + bound: span>0 rises with the level, span<0 falls; both bounded by |span|.
        check("phase5: gain rises with the level for span>0", Bhaav.gain(1.0, 0.6) == 1.6 && Bhaav.gain(0.0, 0.6) == 0.4);
        check("phase5: gain falls with the level for span<0", Bhaav.gain(1.0, -0.5) == 0.5 && Bhaav.gain(0.0, -0.5) == 1.5);
        // lerp maps neutral→mid EXACTLY (the consumer's own constant), ends to lo/hi.
        check("phase5: lerp(neutral) == mid exactly (parity)", Bhaav.lerp(Bhaav.NEUTRAL, 0.1, 0.25, 0.4) == 0.25);
        check("phase5: lerp ends map to lo/hi", near(Bhaav.lerp(1.0, 0.1, 0.25, 0.4), 0.4) && near(Bhaav.lerp(0.0, 0.1, 0.25, 0.4), 0.1));
    }

    // ---------------------------------------------------------------------------------------------------
    // 3. set() drives the RIGHT modulators in the RIGHT direction (Part 02 §3 / §C.3 afferents), and every
    //    level stays bounded in [0,1] even under an extreme signal (§E.4 bounded ranges).
    // ---------------------------------------------------------------------------------------------------
    public static void set_drives_the_right_modulators() {
        // low battery / urgency / resource → NE up (arousal), nothing else forced up.
        Bhaav b = new Bhaav(new Clk());
        b.set(Bhaav.Signal.battery(1.0));
        check("phase5: low battery raises NE", b.ne() > Bhaav.NEUTRAL + 0.1);
        check("phase5: low battery does not raise 5-HT", b.sht() <= Bhaav.NEUTRAL + 1e-9);

        // a prediction-error spike → NE AND ACh up, 5-HT down (stress) — the surprise broadcast (Part 02 §3).
        Bhaav e = new Bhaav(new Clk());
        e.set(Bhaav.Signal.error(1.0));
        check("phase5: an error spike raises ACh (learn faster on surprise)", e.ach() > Bhaav.NEUTRAL + 0.1);
        check("phase5: an error spike raises NE (arousal)", e.ne() > Bhaav.NEUTRAL + 0.1);
        check("phase5: an error spike lowers 5-HT (stress lowers patience)", e.sht() < Bhaav.NEUTRAL);

        // calm, high momentum, not urgent → 5-HT up (patience); urgency cancels the calm push.
        Bhaav c = new Bhaav(new Clk());
        c.set(Bhaav.Signal.turn(0.0, 0.9, 0.0));
        check("phase5: calm high-momentum raises 5-HT", c.sht() > Bhaav.NEUTRAL + 0.1);
        Bhaav u = new Bhaav(new Clk());
        u.set(Bhaav.Signal.turn(0.9, 0.9, 0.0));   // urgent: calm push is cancelled, NE up, 5-HT not raised
        check("phase5: urgency cancels the calm 5-HT push", u.sht() <= Bhaav.NEUTRAL + 1e-9 && u.ne() > Bhaav.NEUTRAL);

        // novelty → ACh up.
        Bhaav n = new Bhaav(new Clk());
        n.set(Bhaav.Signal.turn(0.0, -1, 0.9));
        check("phase5: novelty raises ACh", n.ach() > Bhaav.NEUTRAL + 0.1);

        // BOUNDED: hammering the strongest signal many times never leaves [0,1] (no single consumer can be
        // driven to a broken state — §E.4).
        Bhaav x = new Bhaav(new Clk());
        for (int i = 0; i < 50; i++) { x.set(Bhaav.Signal.error(1.0)); }
        check("phase5: NE saturates inside [0,1]", x.ne() <= 1.0 && x.ne() >= 0.0);
        check("phase5: ACh saturates inside [0,1]", x.ach() <= 1.0 && x.ach() >= 0.0 && x.ach() <= Bhaav.NEUTRAL + Bhaav.MAX_DEV + 1e-9);
        check("phase5: 5-HT saturates inside [0,1] under repeated stress", x.sht() >= 0.0 && x.sht() <= 1.0);
    }

    // ---------------------------------------------------------------------------------------------------
    // 4. A signal is ACTIVELY CLEARED: it decays back toward neutral over time, fast for NE, slow for 5-HT
    //    (Part 02 §11 "separate decay constants; a surprise still set three turns later is a bug").
    // ---------------------------------------------------------------------------------------------------
    public static void signals_are_actively_cleared() {
        Clk clk = new Clk();
        Bhaav b = new Bhaav(clk);
        b.set(Bhaav.Signal.error(1.0));          // spikes NE (fast) and ACh (medium)
        double ne0 = b.ne(), ach0 = b.ach();
        check("phase5: an error spike is present immediately", ne0 > Bhaav.NEUTRAL + 0.1 && ach0 > Bhaav.NEUTRAL + 0.1);
        clk.advance(Bhaav.NE_HALFLIFE_MS);        // one NE half-life passes
        double ne1 = b.ne();
        check("phase5: NE decays ~halfway over one NE half-life (actively cleared)",
              near(ne1 - Bhaav.NEUTRAL, (ne0 - Bhaav.NEUTRAL) / 2.0));
        clk.advance(10L * Bhaav.NE_HALFLIFE_MS);  // long enough that NE is essentially back to neutral
        check("phase5: NE returns to ~neutral (the spike does not latch)", b.ne() < Bhaav.NEUTRAL + 0.02);
        // 5-HT's half-life is far longer than NE's, so a slow modulator is still near neutral where NE has cleared
        // — the separate-decay-constants point. (5-HT was pushed DOWN by the error's stress term.)
        check("phase5: the decay constants differ per modulator (5-HT slower than NE)",
              Bhaav.SHT_HALFLIFE_MS > Bhaav.NE_HALFLIFE_MS && Bhaav.ACH_HALFLIFE_MS > Bhaav.NE_HALFLIFE_MS);
    }

    // ---------------------------------------------------------------------------------------------------
    // 5. The singleton Bhaav.I is neutral at rest, so the WHOLE suite runs at parity unless a test drives it.
    //    (Guards the invariant that wiring Bhaav into live consumers changes nothing until a signal fires.)
    // ---------------------------------------------------------------------------------------------------
    public static void singleton_is_neutral_at_rest() {
        Bhaav.I.reset();
        check("phase5: Bhaav.I rests at neutral (suite-wide parity)",
              near(Bhaav.I.ne(), Bhaav.NEUTRAL) && near(Bhaav.I.sht(), Bhaav.NEUTRAL) && near(Bhaav.I.ach(), Bhaav.NEUTRAL));
    }

    // ===================================================================================================
    // CONSUMER 1 — Sanchalan learning rate from ACh (acceptance #3 "higher learning rate"). Neutral ⇒ SUCCESS_LR.
    // ===================================================================================================
    public static void sanchalan_learning_rate_from_ach() {
        java.nio.file.Path dir;
        try { dir = java.nio.file.Files.createTempDirectory("vyom-bhaav-lr"); }
        catch (Exception e) { throw new RuntimeException(e); }
        Bhaav neutral = new Bhaav(new Clk());
        Sanchalan sNeutral = new Sanchalan(null, null, dir, neutral);
        check("phase5: neutral ACh ⇒ learning rate is SUCCESS_LR exactly (parity)",
              sNeutral.effectiveSuccessLr() == Sanchalan.SUCCESS_LR);
        Bhaav alert = new Bhaav(new Clk());
        alert.set(Bhaav.Signal.error(1.0));     // ACh ↑ (surprise)
        Sanchalan sAlert = new Sanchalan(null, null, dir, alert);
        check("phase5: high ACh ⇒ a FASTER learning rate (learn more from surprise, Part 02 §8)",
              sAlert.effectiveSuccessLr() > Sanchalan.SUCCESS_LR);
        Bhaav dull = new Bhaav(new Clk());
        dull.set(Bhaav.Signal.turn(0.0, 0.9, 0.0));  // calm, no novelty → ACh stays low-ish; use a direct low read
        // drive ACh down by never raising it and confirm the gain is bounded (never below the floor).
        check("phase5: the learning rate is bounded (never below the floor)",
              sNeutral.effectiveSuccessLr() >= 0.05 && sAlert.effectiveSuccessLr() <= 0.6);
    }

    // ===================================================================================================
    // CONSUMER 2 — Nirnay escalation threshold from Bhaav (ACh↑ lowers → investigate; NE no effect, BRAIN-AUDIT #4).
    //   Neutral ⇒ 0.15 exactly (the Phase-3 seam constant), so the Phase-3 seam test still holds.
    // ===================================================================================================
    public static void nirnay_escalation_threshold_from_bhaav() {
        try {
            Bhaav.I.reset();
            check("phase5: neutral Bhaav ⇒ escalationThreshold == 0.15 exactly (Phase-3 parity)",
                  Nirnay.escalationThreshold() == Nirnay.ESCALATION_THRESHOLD);
            Bhaav.I.set(Bhaav.Signal.battery(1.0));   // NE ↑ (arousal)
            // BRAIN-AUDIT #4: NE no longer raises the bar — "NE = faster/shallower/tighter" is not in Part 02 (§3 L85
            // high-tonic NE = exploration; §11 L201 NE = re-sample the world). Pin the corrected claim.
            check("phase5: NE↑ does NOT move the escalation bar (no 'conserve' efferent; BRAIN-AUDIT #4)",
                  Nirnay.escalationThreshold() == Nirnay.ESCALATION_THRESHOLD);
            Bhaav.I.reset();
            Bhaav.I.set(Bhaav.Signal.turn(0.0, -1, 1.0));   // ACh ↑ (novelty), NE untouched
            check("phase5: ACh↑ LOWERS the escalation bar (investigate novelty, §C.3)",
                  Nirnay.escalationThreshold() < Nirnay.ESCALATION_THRESHOLD);
        } finally { Bhaav.I.reset(); }   // never leak a non-neutral bus to the rest of the suite
    }

    // ===================================================================================================
    // CONSUMER 3 — the EVC gate on Samiksha (acceptance #4): skipped on TRIVIAL, runs on HARD / low-confidence,
    //   cutting average latency vs Phase 2 WITH NO QUALITY REGRESSION. Pure decision (Dhyaan), model-free.
    // ===================================================================================================
    public static void evc_gate_skips_trivial_runs_hard() {
        double thr = Dhyaan.SPEND_THRESHOLD;   // the neutral spend bar (0.05)
        // A TRIVIAL turn: a confident, BACKED factual quip (low salience, little doubt) → SKIP (the latency win).
        double trivialStakes = Dhyaan.salience("what is the capital of France", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        double trivialConf   = Ahamkara.score("Paris.", true);   // HIGH + backed → 0.9
        check("phase5: a trivial confident+backed turn is SKIPPED by the EVC gate (latency win)",
              !Dhyaan.worthSpending(trivialStakes, trivialConf, thr));
        // NO REGRESSION — a confident but UNBACKED claim (the shared-blind-spot danger) still RUNS on a real turn:
        double unbStakes = Dhyaan.salience("who is the ceo of openai", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
        double unbConf   = Ahamkara.score("It is Sam Altman.", false);   // HIGH words, NO backing → capped MEDIUM 0.6
        check("phase5: a confident-but-UNBACKED claim still RUNS (no quality regression on hallucination-risk)",
              Dhyaan.worthSpending(unbStakes, unbConf, thr));
        // A HARD / high-stakes turn RUNS even when well-backed (spend where it pays).
        double hardStakes = Dhyaan.salience("analyse the trade-offs of this architecture in real depth and then justify it carefully",
                                            Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        double hardConf   = Ahamkara.score("A long confident analysis with no hedging.", true);  // HIGH + backed 0.9
        check("phase5: a HARD high-stakes turn RUNS the check (stakes high → worth it)",
              Dhyaan.worthSpending(hardStakes, hardConf, thr));
        // A low-confidence (hedged) turn RUNS regardless of stakes (doubt makes the check pay).
        double hedgedConf = Ahamkara.score("I think it might possibly be around that, not sure.", false); // LOW → 0.2
        check("phase5: a low-confidence (doubtful) turn RUNS the check (doubt → worth it)",
              Dhyaan.worthSpending(trivialStakes, hedgedConf, thr));
        // THE WIN vs PHASE 2: Phase 2 ran the check on EVERY confidentCheckable turn; the EVC gate skips at least
        // the trivial one — so average checks-run strictly drops, with the hard/unbacked/doubtful ones preserved.
        int phase2Runs = 4, phase5Runs = 0;
        if (Dhyaan.worthSpending(trivialStakes, trivialConf, thr)) phase5Runs++;
        if (Dhyaan.worthSpending(unbStakes, unbConf, thr))         phase5Runs++;
        if (Dhyaan.worthSpending(hardStakes, hardConf, thr))       phase5Runs++;
        if (Dhyaan.worthSpending(trivialStakes, hedgedConf, thr))  phase5Runs++;
        check("phase5: EVC cuts average checks-run vs Phase 2 (fewer runs, hard ones preserved)",
              phase5Runs < phase2Runs && phase5Runs == 3);
    }

    // the ACh-tuned spend bar: novelty lowers it (sample/check more), neutral ⇒ the constant.
    public static void spend_threshold_from_ach() {
        try {
            Bhaav.I.reset();
            check("phase5: neutral ⇒ spendThreshold == SPEND_THRESHOLD exactly (parity)",
                  Dhyaan.spendThreshold() == Dhyaan.SPEND_THRESHOLD);
            Bhaav.I.set(Bhaav.Signal.turn(0.0, -1, 1.0));   // ACh ↑
            check("phase5: ACh↑ LOWERS the spend bar (sample/check more under novelty)",
                  Dhyaan.spendThreshold() < Dhyaan.SPEND_THRESHOLD);
        } finally { Bhaav.I.reset(); }
    }

    // ===================================================================================================
    // CONSUMER 4 — tier modulation (#2 5-HT→deeper; the NE→shallower half withdrawn by BRAIN-AUDIT #4). Pure; neutral ⇒ unchanged.
    // ===================================================================================================
    public static void modulate_tier_ne_shallower_sht_deeper() {
        Bhaav neutral = new Bhaav(new Clk());
        for (Vivek.Level l : Vivek.Level.values())
            check("phase5: neutral Bhaav leaves the tier unchanged (" + l + ") — parity",
                  AskTool.modulateTier(l, neutral) == l);
        Bhaav aroused = new Bhaav(new Clk());
        aroused.set(Bhaav.Signal.battery(1.0));   // NE ↑
        // BRAIN-AUDIT #4: NE no longer trims HARD→MEDIUM — going shallow under a catecholamine flood is a FAILURE mode
        // (Part 02 §7 L154), not a design; NE's supported efferent is the percept re-sample (Dwar.invalidatePercepts).
        check("phase5: NE↑ does NOT trim a HARD turn (no 'shallower' efferent; BRAIN-AUDIT #4)",
              AskTool.modulateTier(Vivek.Level.HARD, aroused) == Vivek.Level.HARD);
        check("phase5: NE↑ never pushes a normal MEDIUM/SIMPLE turn down (no degradation)",
              AskTool.modulateTier(Vivek.Level.MEDIUM, aroused) == Vivek.Level.MEDIUM
           && AskTool.modulateTier(Vivek.Level.SIMPLE, aroused) == Vivek.Level.SIMPLE);
        Bhaav calm = new Bhaav(new Clk());
        calm.set(Bhaav.Signal.turn(0.0, 0.95, 0.0));   // 5-HT ↑ (calm, high momentum)
        check("phase5: 5-HT↑ lifts MEDIUM→HARD (deeper deliberation, #2)",
              AskTool.modulateTier(Vivek.Level.MEDIUM, calm) == Vivek.Level.HARD);
        check("phase5: 5-HT↑ never debates a SIMPLE greeting",
              AskTool.modulateTier(Vivek.Level.SIMPLE, calm) == Vivek.Level.SIMPLE);
    }

    // ===================================================================================================
    // CONSUMER 5 — tone directive. Neutral ⇒ "" (byte-identical prompt); 5-HT adds NO tone (BRAIN-AUDIT #1).
    // ===================================================================================================
    public static void tone_directive_calm_warm_aroused_crisp() {
        Bhaav neutral = new Bhaav(new Clk());
        check("phase5: neutral Bhaav adds NO tone directive (prompt parity)", neutral.toneDirective().isEmpty());
        Bhaav calm = new Bhaav(new Clk());
        calm.set(Bhaav.Signal.turn(0.0, 0.95, 0.0));   // 5-HT ↑
        check("phase5: calm 5-HT adds NO tone (5-HT ≠ happiness, Part 02 §11 mistake #2; BRAIN-AUDIT #1)",
              calm.calm() && calm.toneDirective().isEmpty());
        Bhaav aroused = new Bhaav(new Clk());
        aroused.set(Bhaav.Signal.battery(1.0));   // NE ↑
        check("phase5: aroused NE adds NO tone ('tighter' is not in Part 02; BRAIN-AUDIT #4)",
              aroused.aroused() && aroused.toneDirective().isEmpty());
        check("phase5: a disabled Bhaav adds no tone (degrade to today)",
              neutralDisabled().toneDirective().isEmpty());
    }
    private static Bhaav neutralDisabled() { Bhaav b = new Bhaav(new Clk()); b.set(Bhaav.Signal.battery(1.0)); b.setEnabled(false); return b; }

    // ===================================================================================================
    // SOURCE — battery pressure feeds NE only when the level is genuinely LOW, and never while charging (parity).
    // ===================================================================================================
    public static void battery_pressure_only_when_low() {
        check("phase5: a comfortable battery is no pressure (parity)", AskTool.batteryPressure("82%") == 0);
        check("phase5: a charging battery is never pressure (plugged in ≠ arousal)",
              AskTool.batteryPressure("12% (charging)") == 0);
        check("phase5: a low battery is real pressure (→ NE)", AskTool.batteryPressure("8%") > 0.5);
        check("phase5: a blank / unparseable battery is no pressure", AskTool.batteryPressure("") == 0 && AskTool.batteryPressure(null) == 0);
        // the pressure actually drives NE through the bus (end-to-end source check on an isolated Bhaav).
        Bhaav b = new Bhaav(new Clk());
        b.set(Bhaav.Signal.battery(AskTool.batteryPressure("5%")));
        check("phase5: a 5% battery drives NE into the aroused band", b.aroused());
    }
}
