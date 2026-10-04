/**
 * Phase 7 — Integration: one global state + honest self-report + the mode switch (the steering wheel, completed).
 * (docs/BRAIN-ROADMAP.md §D Phase 7, §E.1 invariants, §E.4 "thrash in the mode switch"; docs/brain-research/
 * 23-consciousness.md §10/§11 ignition + reportable self-model, 18-default-mode-network.md §11 the internal mode /
 * self-hub / anticorrelation, 19-brain-networks-switching.md §10/§11 the salience switch + stuck/thrash failures,
 * 00-synthesis.md P10 "one global state broadcasts the single winner; ignition keeps routine local; a reportable
 * self-model", P13 self-monitor.)
 *
 * <p><b>Research anchors pinned here.</b> Ignition is all-or-none: routine (sub-threshold) content stays LOCAL,
 * only a bottleneck winner is broadcast, one coherent winner at a time (Part 23). The mode switch is transient +
 * anticorrelated with HYSTERESIS (engage fast, disengage slow), and its stuck/thrash failures are observable
 * (Part 18/19, §E.4). The self-report is assembled from the REAL state with no fabrication and no leakage from the
 * user-model (P10/P12/P13).
 *
 * <p><b>Verify-first (§E.1/§E.3).</b> The ignition threshold, the self-report assembler, and the whole mode switch
 * (hysteresis + the thrash/stuck detectors) are pinned DETERMINISTICALLY here — no model, no live loop, a
 * controllable clock for the stateful arbiter — BEFORE any of it is relied on live. Routine-turn PARITY (the
 * common path stays local, unchanged) is proven explicitly.
 */
public class Phase7Tests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    // =====================================================================================================
    // 1. Chetana — the ignition threshold + single-winner broadcast (Part 23 / P10).
    // =====================================================================================================
    public static void ignition_is_all_or_none_at_the_threshold() {
        // pure decision: below the line stays LOCAL, at/above it ignites (all-or-none, Part 23 §2).
        check("phase7: below ignition stays local", !Chetana.ignites(Chetana.IGNITION - 0.01));
        check("phase7: exactly at ignition crosses", Chetana.ignites(Chetana.IGNITION));
        check("phase7: well above ignition crosses", Chetana.ignites(0.95));
        check("phase7: zero salience never ignites", !Chetana.ignites(0.0));
    }

    public static void routine_turn_stays_local_no_broadcast_PARITY() {
        // A routine turn (low salience, e.g. a greeting) must NOT broadcast — the common path is unchanged.
        Chetana c = new Chetana();
        c.attend("hii", Manas.Mood.HAPPY, Vivek.Level.SIMPLE);
        c.weigh(0.30);                                  // sub-threshold
        boolean ignited = c.igniteNow();
        check("phase7: routine turn does NOT ignite (parity)", !ignited);
        check("phase7: routine turn leaves the bus quiet (no winner)", c.broadcast() == null);
        check("phase7: routine turn logs no ignition", c.ignitionCount() == 0L);
        check("phase7: ignitionTrace reads 'local' below threshold", c.ignitionTrace().equals("local"));
    }

    public static void salient_turn_ignites_as_the_single_winner() {
        Chetana c = new Chetana();
        c.attend("a hard, urgent problem", Manas.Mood.URGENT, Vivek.Level.HARD);
        c.weigh(0.90);                                  // above threshold — bottleneck content
        boolean ignited = c.igniteNow();
        check("phase7: salient turn ignites (goes global)", ignited);
        check("phase7: the winner is the current focus", c.broadcast() != null && c.broadcast().goal.equals("a hard, urgent problem"));
        check("phase7: ignition counted", c.ignitionCount() == 1L);
        check("phase7: ignitionTrace reports a broadcast", c.ignitionTrace().startsWith("broadcast("));
    }

    public static void broadcast_holds_ONE_coherent_winner() {
        // integration + differentiation (Part 23 §10.4): a new ignition REPLACES the prior — never two winners at once.
        Chetana c = new Chetana();
        c.attend("first salient thing", Manas.Mood.FRUSTRATED, Vivek.Level.HARD); c.weigh(0.8); c.igniteNow();
        c.attend("second salient thing", Manas.Mood.URGENT, Vivek.Level.HARD);    c.weigh(0.9); c.igniteNow();
        check("phase7: the single winner is the LATEST ignited", c.broadcast().goal.equals("second salient thing"));
        check("phase7: two ignitions counted, one winner held", c.ignitionCount() == 2L);
        // a subsequent routine turn does NOT clear or replace the standing winner (it just stays local).
        c.attend("ok thanks", Manas.Mood.GRATEFUL, Vivek.Level.SIMPLE); c.weigh(0.25);
        check("phase7: a later routine turn does not disturb the winner", !c.igniteNow()
            && c.broadcast().goal.equals("second salient thing"));
    }

    // =====================================================================================================
    // 2. Dhyaan — the mode switch logic: hysteresis + anticorrelation + stuck/thrash detectors (pure, Part 18/19).
    // =====================================================================================================
    public static void modeswitch_engages_task_fast_from_any_mode() {
        // user active → TASK immediately, from any mode (responsiveness; "idle→active flips internal→task").
        check("phase7: internal + active → task (the acceptance flip)",
            Dhyaan.nextMode(Dhyaan.Mode.INTERNAL, true, false, 0) == Dhyaan.Mode.TASK);
        check("phase7: reorient + active → task",
            Dhyaan.nextMode(Dhyaan.Mode.REORIENT, true, false, 0) == Dhyaan.Mode.TASK);
        check("phase7: task + active → task (stays)",
            Dhyaan.nextMode(Dhyaan.Mode.TASK, true, false, 999) == Dhyaan.Mode.TASK);
    }

    public static void modeswitch_disengages_slow_HYSTERESIS() {
        // user idle + quiet → the default mode re-engages, but ONLY after the dwell (the thrash mitigation, §E.4).
        check("phase7: task→internal is HELD below the dwell (hysteresis)",
            Dhyaan.nextMode(Dhyaan.Mode.TASK, false, false, Dhyaan.MIN_DWELL_MS - 1) == Dhyaan.Mode.TASK);
        check("phase7: task→internal once the dwell has passed",
            Dhyaan.nextMode(Dhyaan.Mode.TASK, false, false, Dhyaan.MIN_DWELL_MS) == Dhyaan.Mode.INTERNAL);
        check("phase7: internal + idle + quiet stays internal",
            Dhyaan.nextMode(Dhyaan.Mode.INTERNAL, false, false, 10) == Dhyaan.Mode.INTERNAL);
    }

    public static void modeswitch_reorients_instantly_on_a_salient_interrupt() {
        // a salient external event while idle grabs attention at once — the default mode yields instantly (Part 18).
        check("phase7: internal + salient interrupt → reorient (bypasses dwell)",
            Dhyaan.nextMode(Dhyaan.Mode.INTERNAL, false, true, 0) == Dhyaan.Mode.REORIENT);
        check("phase7: a salient interrupt never beats an active user (task wins)",
            Dhyaan.nextMode(Dhyaan.Mode.INTERNAL, true, true, 0) == Dhyaan.Mode.TASK);
        check("phase7: already reorienting, a further interrupt holds reorient",
            Dhyaan.nextMode(Dhyaan.Mode.REORIENT, false, true, 0) == Dhyaan.Mode.REORIENT);
    }

    public static void modes_are_anticorrelated() {
        // task vs internal are mutually exclusive (DMN↔CEN, Fox 2005) — structurally (one enum) and by the helper.
        check("phase7: task/internal are anticorrelated", Dhyaan.anticorrelated(Dhyaan.Mode.TASK, Dhyaan.Mode.INTERNAL));
        check("phase7: internal/task are anticorrelated", Dhyaan.anticorrelated(Dhyaan.Mode.INTERNAL, Dhyaan.Mode.TASK));
        check("phase7: task/task is not anticorrelation", !Dhyaan.anticorrelated(Dhyaan.Mode.TASK, Dhyaan.Mode.TASK));
        check("phase7: reorient is not the anticorrelated pair", !Dhyaan.anticorrelated(Dhyaan.Mode.TASK, Dhyaan.Mode.REORIENT));
    }

    public static void thrash_and_stuck_detectors_are_observable() {
        long now = 100_000;
        // thrash: more than THRASH_MAX switches inside the window = over-switching (anxiety-like, Part 19).
        long[] many = { now-1, now-2, now-3, now-4, now-5, now-6, now-7 };   // 7 recent switches
        check("phase7: a burst of switches in-window is thrash", Dhyaan.thrashing(many, now, 10_000, 5));
        long[] few = { now-1, now-2 };
        check("phase7: a couple of switches is NOT thrash", !Dhyaan.thrashing(few, now, 10_000, 5));
        long[] old = { now-50_000, now-60_000 };                            // outside the window
        check("phase7: old switches don't count as thrash", !Dhyaan.thrashing(old, now, 10_000, 5));
        check("phase7: null switch log is never thrash", !Dhyaan.thrashing(null, now, 10_000, 5));
        // stuck: a mode frozen past the ceiling = rumination/missed-task failure (Part 19).
        check("phase7: a mode past the stuck ceiling is stuck", Dhyaan.stuck(20 * 60_000, 15 * 60_000));
        check("phase7: a mode within the ceiling is not stuck", !Dhyaan.stuck(60_000, 15 * 60_000));
    }

    // =====================================================================================================
    // 3. Dwar.I — the STATEFUL arbiter: transient switching on a controllable clock (deterministic, §E.3).
    // =====================================================================================================
    public static void arbiter_flips_internal_to_task_and_back_with_hysteresis() {
        Dwar d = Dwar.I;
        final long[] t = { 1_000_000 };
        d.setClock(() -> t[0]);
        d.resetMode();                                  // resting default = INTERNAL (Part 18)
        check("phase7: arbiter rests in internal (the default mode)", d.mode() == Dhyaan.Mode.INTERNAL);

        // a user turn arrives → TASK immediately (idle→active flip).
        d.arbitrate(true, false);
        check("phase7: arbiter flips internal→task on a live turn", d.mode() == Dhyaan.Mode.TASK);
        long switchesAfterTask = d.switchCount();
        check("phase7: that was one real switch", switchesAfterTask == 1L);

        // idle, but still inside the dwell → HELD in task (hysteresis — no premature drop into consolidation).
        t[0] += Dhyaan.MIN_DWELL_MS - 100;
        d.arbitrate(false, false);
        check("phase7: idle within the dwell holds task (hysteresis)", d.mode() == Dhyaan.Mode.TASK);

        // idle past the dwell → the default mode re-engages.
        t[0] += 200;
        d.arbitrate(false, false);
        check("phase7: idle past the dwell drops task→internal", d.mode() == Dhyaan.Mode.INTERNAL);

        // a fresh turn flips straight back to task.
        d.arbitrate(true, false);
        check("phase7: a new turn flips internal→task again", d.mode() == Dhyaan.Mode.TASK);

        d.setClock(System::currentTimeMillis);          // restore the live clock so nothing else is affected
        d.resetMode();
    }

    public static void arbiter_reorients_on_a_salient_idle_event() {
        Dwar d = Dwar.I;
        final long[] t = { 2_000_000 };
        d.setClock(() -> t[0]);
        d.resetMode();                                  // INTERNAL
        d.arbitrate(false, true);                       // a salient event lands while idle
        check("phase7: arbiter reorients on a salient idle event", d.mode() == Dhyaan.Mode.REORIENT);
        check("phase7: a reorient read-out is a transient mode", d.modeTrace().startsWith("reorient@"));
        d.setClock(System::currentTimeMillis);
        d.resetMode();
    }

    public static void arbiter_surfaces_thrash_and_is_healthy_by_default() {
        Dwar d = Dwar.I;
        final long[] t = { 3_000_000 };
        d.setClock(() -> t[0]);
        d.resetMode();
        check("phase7: a fresh arbiter is healthy (ok)", d.modeHealth().equals("ok"));
        check("phase7: a healthy modeTrace carries no flag", !d.modeTrace().contains("!"));

        // force an oscillation: alternate active/idle-past-dwell many times within the thrash window.
        for (int i = 0; i < 8; i++) {
            d.arbitrate(true, false);                   // → task
            t[0] += Dhyaan.MIN_DWELL_MS + 1;            // let the dwell pass so the next idle actually switches
            d.arbitrate(false, false);                  // → internal
            t[0] += 1;                                  // keep them all inside the 10 s window
        }
        check("phase7: rapid oscillation is detected as thrash", d.modeThrashing());
        check("phase7: thrash shows in the health read-out", d.modeHealth().equals("thrash"));
        check("phase7: thrash is visible in the LAP mode read-out (acceptance #3)", d.modeTrace().contains("!thrash"));

        d.setClock(System::currentTimeMillis);
        d.resetMode();
        check("phase7: reset returns the arbiter to a healthy default", d.modeHealth().equals("ok") && d.mode() == Dhyaan.Mode.INTERNAL);
    }

    // =====================================================================================================
    // 4. Antahkarana — the reportable self-model: honest, from real state, self/other separated (P10/P12/P13).
    // =====================================================================================================
    public static void state_question_is_recognised_identity_is_not_hijacked() {
        check("phase7: 'what are you doing' is a state question", Antahkarana.isStateQuestion("what are you doing right now?"));
        check("phase7: 'how sure are you' is a state question", Antahkarana.isStateQuestion("how sure are you about that"));
        check("phase7: 'what's on your mind' is a state question", Antahkarana.isStateQuestion("what's on your mind?"));
        // an IDENTITY question ("who are you") is NOT a state question — Atma owns that, not the self-report reflex.
        check("phase7: 'who are you' is NOT a state question (Atma owns it)", !Antahkarana.isStateQuestion("who are you?"));
        check("phase7: a plain factual question is NOT a state question", !Antahkarana.isStateQuestion("what is the capital of France?"));
    }

    public static void report_is_assembled_honestly_from_real_state() {
        // TASK mode, a known winner with HIGH confidence, a calibration line + gaps → every clause present, honest.
        Chetana c = new Chetana();
        c.attend("optimise the powertrain", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        Chetana.Focus winner = c.now();
        winner.confidence = Ahamkara.Confidence.HIGH;
        String r = Antahkarana.assembleReport("I am Vyom.", Dhyaan.Mode.TASK, winner,
                "self: sure 4 · hedged 1 · unsure 2", 2, null);
        check("phase7: report leads with the real identity", r.startsWith("I am Vyom."));
        check("phase7: report states the task mode honestly", r.contains("focused on what you're asking me"));
        check("phase7: report names the real winner", r.contains("optimise the powertrain"));
        check("phase7: report folds in the real confidence", r.contains("confident"));
        check("phase7: report folds in the real calibration", r.contains("sure 4"));
        check("phase7: report folds in the real gap count", r.contains("2 things"));
    }

    public static void report_never_fabricates_absent_state() {
        // INTERNAL mode, nothing ignited, no calibration, no gaps, no mull → honest emptiness, nothing invented.
        String r = Antahkarana.assembleReport(null, Dhyaan.Mode.INTERNAL, null, null, 0, null);
        check("phase7: idle report admits nothing is in front of it", r.contains("Nothing's in front of me"));
        check("phase7: idle report invents no winner", !r.contains("The last thing that really had my attention"));
        check("phase7: idle report invents no gaps", !r.contains("unsure about"));
        check("phase7: idle report invents no calibration", !r.contains("Overall"));
        // a single gap reads in the singular (honest wording, not a templated plural).
        String one = Antahkarana.assembleReport(null, Dhyaan.Mode.INTERNAL, null, null, 1, null);
        check("phase7: one gap reads in the singular", one.contains("is 1 thing"));
        // a mull target is reported when idle, honestly.
        String mulling = Antahkarana.assembleReport(null, Dhyaan.Mode.INTERNAL, null, null, 0, "the routing question");
        check("phase7: an idle mull is reported", mulling.contains("still mulling \"the routing question\""));
    }

    public static void report_keeps_self_and_other_separated() {
        // The assembler takes ONLY self-state — there is no parameter through which the user-model (Antara) or the
        // user's own words could enter. Prove it never echoes the incoming question as "what you said": we feed a
        // winner that is Vyom's OWN focus, and the report frames it as HIS attention, never as the user's utterance.
        Chetana c = new Chetana();
        c.attend("the deployment plan", Manas.Mood.NEUTRAL, Vivek.Level.MEDIUM);
        String r = Antahkarana.assembleReport("I am Vyom.", Dhyaan.Mode.TASK, c.now(), null, 0, null);
        check("phase7: the report speaks in the first person (self-hub)", r.contains("I'm") || r.contains("I am") || r.contains("my attention"));
        check("phase7: the report never says 'you said' (self/other wall)", !r.toLowerCase().contains("you said") && !r.toLowerCase().contains("you just"));
        check("phase7: the report never assumes the user sees Vyom's internals",
            !r.toLowerCase().contains("as you can see") && !r.toLowerCase().contains("you can see"));
    }

    public static void report_degrades_safely_when_mode_is_null() {
        // a null mode must not throw and must not fabricate — it falls to the neutral internal line.
        String r = Antahkarana.assembleReport("I am Vyom.", null, null, null, 0, null);
        check("phase7: a null mode degrades to the internal default, no throw", r.contains("Nothing's in front of me"));
    }
}
