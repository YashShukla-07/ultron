/**
 * Chikitsa (चिकित्सा — diagnosis & treatment) — Phase 11: self-diagnosis & active self-repair, the metacognitive
 * loop closed. The brain NOTICES its own malfunctions (a thrashing/stuck mode, a stale health channel, a spike of
 * internal faults, an unexpected result) and TAKES a corrective action, instead of silently degrading.
 *
 * <p><b>Brain basis — Part 11 (cingulate / ACC), §11 SOFTWARE-REPLICATION NOTES.</b>
 * <ul>
 *   <li><b>Performance monitoring</b> (§11 L120 / §9 L108): detect conflict, error and surprise — "disagreement
 *       between sources, between faculties, between models, or between the plan and live state".</li>
 *   <li><b>Two-stage error handling</b> (§11 L122, §9 L112): an ERN-like immediate automatic reaction (here: the
 *       corrective {@link Action}), then a Pe-like deliberate ACKNOWLEDGEMENT reported to the user (here: the
 *       honest first-person {@code report} line surfaced through the self-model).</li>
 *   <li><b>Post-conflict adaptation</b> (§11 L123): after an error/conflict, raise caution for the next few steps.</li>
 *   <li><b>The alarm MUST extinguish</b> (§11 L129): "a monitor whose alarm never extinguishes makes a system
 *       permanently over-cautious" (the chronic-pain pattern). So {@link #activeConcern} decays to silence.</li>
 *   <li><b>Silence is the default</b> (§11 L131): fire only on a real malfunction signal; a healthy turn produces
 *       {@link Diagnosis#healthy()} and says nothing — this is the "no false alarms on healthy turns" acceptance.</li>
 * </ul>
 *
 * <p>The detection core is PURE + static (unit-testable without any live faculty); the caller on the answer path
 * gathers the live {@link Signals} (from {@code Dwar.modeHealth}, {@code Prahari}, {@code Fault}, the Sanchalan
 * surprise), runs {@link #diagnose}, applies the {@link Action}, and records the repair so the self-model can report
 * it until it decays.
 */
public final class Chikitsa {
    public static final Chikitsa I = new Chikitsa();

    /** the corrective action a diagnosis calls for (ERN-like immediate reaction). */
    public enum Action { NONE, RESET_MODE, RESAMPLE, RAISE_CAUTION }

    /** one self-check verdict: HEALTHY (silence), or a degraded faculty + the correction + an honest report line. */
    public static final class Diagnosis {
        public final boolean degraded;
        public final String  issue;      // what is wrong (for the trace), null when healthy
        public final Action  action;     // the corrective action to apply
        public final String  report;     // honest first-person acknowledgement for the self-model, null when healthy
        public final double  severity;   // 0..1, for ordering / the trace
        Diagnosis(boolean degraded, String issue, Action action, String report, double severity) {
            this.degraded = degraded; this.issue = issue; this.action = action; this.report = report; this.severity = severity;
        }
        public static Diagnosis healthy() { return new Diagnosis(false, null, Action.NONE, null, 0.0); }
    }

    /** the live health signals the answer path gathers for one self-check. */
    public static final class Signals {
        public final String  modeHealth;    // Dwar.modeHealth(): "ok" | "thrash" | "stuck:<mode>"
        public final boolean prahariStale;  // engine-health read is stale / unknown past its horizon
        public final boolean prahariDown;   // a local engine is actually down (not merely stale)
        public final int     faultSpike;    // internal faults recorded in the recent window
        public final boolean surprise;      // a Sanchalan REORIENT / large prediction surprise fired this turn
        public Signals(String modeHealth, boolean prahariStale, boolean prahariDown, int faultSpike, boolean surprise) {
            this.modeHealth = modeHealth; this.prahariStale = prahariStale; this.prahariDown = prahariDown;
            this.faultSpike = faultSpike; this.surprise = surprise;
        }
    }

    /** internal faults in the window that trip the "raise caution" response. */
    static final int  FAULT_SPIKE_TRIP = Env.i("VYOM_SELFCHECK_FAULT_TRIP", 3);
    /** how long a recorded repair stays reportable before it extinguishes (§11 L129 — the alarm must decay). */
    static final long CONCERN_MS       = Env.l("VYOM_SELFCHECK_CONCERN_MS", 30_000L);

    /**
     * PURE self-check: map the live signals to the single most-severe diagnosis, or HEALTHY (silence). Order follows
     * Part 19's acuity (thrash is the acute mode failure, checked first) then the slower-moving channels. A healthy
     * signal set returns {@link Diagnosis#healthy()} — the firing contract applied to self-checking (§11 L131).
     */
    public static Diagnosis diagnose(Signals s) {
        if (s == null) return Diagnosis.healthy();
        String mh = s.modeHealth == null ? "ok" : s.modeHealth;
        if (mh.startsWith("thrash"))
            return new Diagnosis(true, "mode thrash (over-switching)", Action.RESET_MODE,
                "I caught myself switching focus too rapidly, so I steadied back to a resting mode.", 0.9);
        if (mh.startsWith("stuck"))
            return new Diagnosis(true, mh.replace(':', ' ') + " (frozen)", Action.RESET_MODE,
                "I caught myself stuck in one mode, so I re-oriented.", 0.8);
        if (s.prahariDown)
            return new Diagnosis(true, "a local engine is down", Action.RESAMPLE,
                "One of my engines looked down, so I re-checked its health.", 0.6);
        if (s.prahariStale)
            return new Diagnosis(true, "engine-health read is stale", Action.RESAMPLE,
                "My health read had gone stale, so I re-sampled it.", 0.4);
        if (s.faultSpike >= FAULT_SPIKE_TRIP)
            return new Diagnosis(true, s.faultSpike + " recent internal faults", Action.RAISE_CAUTION,
                "Several internal steps hiccuped just now, so I'm being more careful and verifying more.", 0.6);
        if (s.surprise)
            return new Diagnosis(true, "a result defied my prediction", Action.RAISE_CAUTION,
                "That didn't go the way I predicted, so I'm double-checking before I trust it.", 0.4);
        return Diagnosis.healthy();
    }

    // ---- the decaying "recently repaired" concern, so the self-model can acknowledge it (Pe) until it extinguishes ----
    private volatile String concern;
    private volatile long   concernAt;

    /** record a repair just taken, stamped now, so {@link #activeConcern} can report it until it decays. */
    public void recordRepair(String report, long now) { if (report != null && !report.isBlank()) { concern = report; concernAt = now; } }

    /** the honest acknowledgement line IF a repair is still within its decay horizon, else null (the alarm extinguishes). */
    public String activeConcern(long now) {
        String c = concern;
        return (c != null && now - concernAt <= CONCERN_MS) ? c : null;
    }

    /** faults seen at the previous self-check, so the next spike is a WINDOW delta, not the cumulative total. */
    private volatile long lastFaultCount = -1L;

    /**
     * The live self-check, run once per turn from the answer path. Gathers the cleanly-available health signals —
     * {@code Dwar.modeHealth()} and the per-window spike of recorded {@link Fault}s — diagnoses, APPLIES the
     * corrective action (ERN-like immediate reaction), and records the repair so the self-model can acknowledge it
     * (Pe-like) until it decays. Never throws (a self-check must never itself break the turn). Returns the diagnosis
     * for the LAP line.
     *
     * <p>Signals gathered where reachable from the answer path: {@code modeHealth} (acute: thrash, and stuck when a
     * mode is frozen without activity) and the fault spike. Prahari health and the Sanchalan surprise are modelled by
     * {@link #diagnose} but not yet gathered here (Prahari is a per-core instance, the surprise breaker has no read
     * accessor) — a follow-up seam, noted in PHASE11-LOG.
     */
    public Diagnosis selfCheckLive(long now) {
        try {
            long faults = Fault.count();
            int spike = lastFaultCount < 0 ? 0 : (int) Math.max(0, faults - lastFaultCount);
            lastFaultCount = faults;
            String modeHealth;
            try { modeHealth = Dwar.I.modeHealth(); } catch (Throwable t) { modeHealth = "ok"; }
            Diagnosis d = diagnose(new Signals(modeHealth, false, false, spike, false));
            if (d.degraded) {
                // ERN-like immediate corrective reaction (Part 11 §11 L122):
                if (d.action == Action.RESET_MODE) {
                    try { Dwar.I.resetMode(); } catch (Throwable ignore) {}           // break a thrash / unfreeze a stuck mode
                } else if (d.action == Action.RAISE_CAUTION) {
                    // post-conflict adaptation (§11 L123): feed the neuromodulation bus an error spike so NE↑/ACh↑
                    // make the next steps more careful (Nirnay escalates, Samiksha verifies) — and it DECAYS back to
                    // neutral on its own (§11 L129, Bhaav half-lives), so the caution relaxes, never stays stuck "on".
                    try { Bhaav.I.set(Bhaav.Signal.error(Math.max(0.0, Math.min(1.0, d.severity)))); } catch (Throwable ignore) {}
                }
                // RESAMPLE's live apply (force a Prahari re-check / Jagat refresh) is a follow-up — Prahari is a
                // per-core instance not reachable here; the repair is still acknowledged. (See PHASE11-LOG.)
                recordRepair(d.report, now);
            }
            return d;
        } catch (Throwable t) { Fault.note("chikitsa", t); return Diagnosis.healthy(); }
    }

    /** test seam: clear the decay state + fault baseline so one test's concern does not leak into the next. */
    public void clearForTest() { concern = null; concernAt = 0L; lastFaultCount = -1L; }
}
