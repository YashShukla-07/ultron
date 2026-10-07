/**
 * Phase 11 — Self-diagnosis & active self-repair (BRAIN-ROADMAP §D Phase 11). Increment 11.1: the PURE self-check
 * core ({@link Chikitsa#diagnose}) + the decaying concern. Brain basis Part 11 (ACC) §11: performance monitoring
 * detects conflict/error/surprise; a healthy turn is SILENT (L131 — the "no false alarms" acceptance); a recorded
 * repair must EXTINGUISH (L129 — the alarm cannot stay stuck "on").
 */
public class Phase11Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static Chikitsa.Signals sig(String modeHealth, boolean stale, boolean down, int faults, boolean surprise) {
        return new Chikitsa.Signals(modeHealth, stale, down, faults, surprise);
    }

    // ---- detection: each malfunction → the right issue + corrective action ----
    static void detectsThrashAndResets() {
        Chikitsa.Diagnosis d = Chikitsa.diagnose(sig("thrash", false, false, 0, false));
        check("p11 detect: thrash is degraded", d.degraded);
        check("p11 detect: thrash → RESET_MODE", d.action == Chikitsa.Action.RESET_MODE);
        check("p11 detect: thrash has an honest report line", d.report != null && !d.report.isBlank());
    }
    static void detectsStuckAndResets() {
        Chikitsa.Diagnosis d = Chikitsa.diagnose(sig("stuck:task", false, false, 0, false));
        check("p11 detect: stuck → degraded + RESET_MODE", d.degraded && d.action == Chikitsa.Action.RESET_MODE);
        check("p11 detect: stuck issue names the mode", d.issue != null && d.issue.contains("task"));
    }
    static void detectsEngineDownAndResamples() {
        check("p11 detect: engine down → RESAMPLE",
              Chikitsa.diagnose(sig("ok", false, true, 0, false)).action == Chikitsa.Action.RESAMPLE);
        check("p11 detect: stale health → RESAMPLE",
              Chikitsa.diagnose(sig("ok", true, false, 0, false)).action == Chikitsa.Action.RESAMPLE);
    }
    static void detectsFaultSpikeAndRaisesCaution() {
        check("p11 detect: fault spike (≥ trip) → RAISE_CAUTION",
              Chikitsa.diagnose(sig("ok", false, false, Chikitsa.FAULT_SPIKE_TRIP, false)).action == Chikitsa.Action.RAISE_CAUTION);
        check("p11 detect: below the trip is NOT a fault-spike concern",
              !Chikitsa.diagnose(sig("ok", false, false, Chikitsa.FAULT_SPIKE_TRIP - 1, false)).degraded);
    }
    static void detectsSurpriseAndRaisesCaution() {
        check("p11 detect: prediction surprise → RAISE_CAUTION",
              Chikitsa.diagnose(sig("ok", false, false, 0, true)).action == Chikitsa.Action.RAISE_CAUTION);
    }

    // ---- the acceptance: a healthy turn is SILENT (no false alarm) ----
    static void healthyTurnIsSilent() {
        Chikitsa.Diagnosis d = Chikitsa.diagnose(sig("ok", false, false, 0, false));
        check("p11 healthy: a nominal signal set is NOT degraded (no false alarm)", !d.degraded);
        check("p11 healthy: a nominal signal set takes no action", d.action == Chikitsa.Action.NONE);
        check("p11 healthy: a nominal signal set has no report line", d.report == null);
        check("p11 healthy: a null signal set is silent", !Chikitsa.diagnose(null).degraded);
    }

    // ---- severity ordering: the acute mode failure wins over a slower-moving channel ----
    static void acuteModeFailureWinsOrdering() {
        Chikitsa.Diagnosis d = Chikitsa.diagnose(sig("thrash", true, true, 9, true));   // everything wrong at once
        check("p11 order: thrash out-ranks stale/down/faults/surprise", d.action == Chikitsa.Action.RESET_MODE);
        check("p11 order: and it is the most-severe", d.severity >= 0.9);
    }

    // ---- 11.2 live wiring: the self-check reads the REAL Dwar.I health, auto-corrects a stuck mode, records it ----
    static void selfCheckDetectsAndResetsAStuckModeLive() {
        Chikitsa.I.clearForTest();
        long[] t = { 2_000_000L };
        try {
            Dwar.I.setClock(() -> t[0]);
            Dwar.I.resetMode();                         // clean start: resting default (INTERNAL)
            Dwar.I.arbitrate(true, false);              // a request arrives → engage TASK (modeSince = t0)
            t[0] += Dwar.STUCK_MS + 1_000;              // freeze the active mode past the stuck ceiling
            check("p11 live: a frozen active mode reads 'stuck' (reproduced)", Dwar.I.modeHealth().startsWith("stuck"));
            Chikitsa.Diagnosis d = Chikitsa.I.selfCheckLive(t[0]);
            check("p11 live: the self-check detects it and calls RESET_MODE", d.degraded && d.action == Chikitsa.Action.RESET_MODE);
            check("p11 live: the mode is AUTO-CORRECTED back to 'ok'", Dwar.I.modeHealth().equals("ok"));
            check("p11 live: the repair is acknowledged by the self-model (within horizon)", Chikitsa.I.activeConcern(t[0]) != null);
        } finally {
            Dwar.I.setClock(System::currentTimeMillis);
            Dwar.I.resetMode();
            Chikitsa.I.clearForTest();
        }
    }

    static void selfCheckIsSilentOnAHealthyTurnLive() {
        Chikitsa.I.clearForTest();
        long[] t = { 3_000_000L };
        try {
            Dwar.I.setClock(() -> t[0]);
            Dwar.I.resetMode();                         // INTERNAL, no switch history → healthy
            Chikitsa.Diagnosis d = Chikitsa.I.selfCheckLive(t[0]);   // mode ok, fault baseline set (spike 0)
            check("p11 live: a healthy turn → no diagnosis (no false alarm)", !d.degraded);
            check("p11 live: a healthy turn records no concern", Chikitsa.I.activeConcern(t[0]) == null);
        } finally {
            Dwar.I.setClock(System::currentTimeMillis);
            Dwar.I.resetMode();
            Chikitsa.I.clearForTest();
        }
    }

    // ---- the alarm extinguishes (§11 L129): a recorded repair is reportable, then decays to silence ----
    static void concernExtinguishesAfterHorizon() {
        Chikitsa c = new Chikitsa();   // isolated instance (not the live singleton)
        long t0 = 1_000_000L;
        c.recordRepair("I re-oriented after a thrash.", t0);
        check("p11 decay: a fresh repair is reportable", c.activeConcern(t0 + 1_000L) != null);
        check("p11 decay: still reportable just inside the horizon", c.activeConcern(t0 + Chikitsa.CONCERN_MS - 1) != null);
        check("p11 decay: the alarm EXTINGUISHES past the horizon (no stuck over-caution)",
              c.activeConcern(t0 + Chikitsa.CONCERN_MS + 1) == null);
        check("p11 decay: no concern recorded → silent", new Chikitsa().activeConcern(t0) == null);
    }
}
