/**
 * BRAIN-AUDIT finding #11 (MED) — <b>the self-model goes stale</b>. Two defects:
 * <ol>
 *   <li>The ONLY TASK→INTERNAL flip lived inside {@code Antahkarana.mull()}, behind {@code BackgroundGate}. Under
 *       QUICK effort (or while busy) the gate is closed, so the flip never fired and the mode stayed TASK forever —
 *       the self-report said "Right now I'm focused on what you're asking me" while the user was idle.</li>
 *   <li>A TASK→TASK {@code arbitrate} never reset the dwell, so a &gt;15-minute ACTIVE conversation showed
 *       {@code !stuck:task} — a false alarm (the failure is the ABSENCE of change, not the duration of use).</li>
 * </ol>
 *
 * <p><b>Research.</b> Part 18 "the default mode (DMN) is ON when external demands fall away"; Part 19 §11 "stuck task =
 * can't disengage" (a frozen mode, not a busy one).
 *
 * <p><b>The fix.</b> (a) An ungated idle→INTERNAL settle in Antahkarana's loop keeps the MODE honest even when the
 * background WORK is gated; (b) an active same-mode arbitrate refreshes the dwell, so an active session is never stuck;
 * (c) the resting INTERNAL is excluded from the duration-stuck detector (resting is the baseline, not a pathology).
 *
 * <p>DETERMINISTIC INTEGRATION tests: the real {@link Antahkarana} idle-settle wired to the real {@link Dwar} arbiter
 * (on an injected clock), under QUICK effort — the exact failing condition — plus the real arbiter across a long
 * active session and a long idle rest.
 */
public class Audit11SelfModelTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** (a) Under QUICK — background WORK gated OFF — the mode still settles TASK→INTERNAL on idle, so the self-report
     *  no longer claims focus while idle. */
    public static void a11_mode_settles_to_internal_on_idle_even_under_quick() {
        Vivek.Effort effortWas = Vivek.effort();
        java.util.function.LongSupplier clockWas = () -> System.currentTimeMillis();
        long[] clk = { 1_000_000L };
        try {
            Vivek.setEffort(Vivek.Effort.QUICK);
            check("a11: under QUICK the background WORK gate is CLOSED (mull would be blocked)", !BackgroundGate.allowed());

            Dwar.I.setClock(() -> clk[0]);
            Dwar.I.resetMode();
            Antahkarana ak = new Antahkarana(null, null, null);

            // a live turn engages TASK
            Dwar.I.arbitrate(true, false);
            check("a11: a live turn engages TASK", Dwar.I.mode() == Dhyaan.Mode.TASK);
            String onTask = Antahkarana.assembleReport(null, Dwar.I.mode(), null, null, 0, null);
            check("a11: while on a turn the self-report honestly says TASK", onTask.contains("focused on what you're asking me"));

            // the user goes idle; past the hysteresis dwell the ungated settle re-engages the resting default
            clk[0] += Dhyaan.MIN_DWELL_MS + 1000;
            ak.markIdleForTest();
            ak.settleModeIfIdle();
            check("a11 AFTER: under QUICK, idle settles the mode to INTERNAL (self-model is honest, not stuck on TASK)",
                    Dwar.I.mode() == Dhyaan.Mode.INTERNAL);
            String whenIdle = Antahkarana.assembleReport(null, Dwar.I.mode(), null, null, 0, null);
            check("a11 AFTER: the self-report no longer claims focus while idle",
                    !whenIdle.contains("focused on what you're asking me"));
        } finally {
            Vivek.setEffort(effortWas);
            Dwar.I.setClock(clockWas);
            Dwar.I.resetMode();
        }
    }

    /** (b) A long ACTIVE conversation is NOT stuck — activity refreshes the dwell; (c) a long IDLE rest in INTERNAL is
     *  NOT stuck either (the resting default is excluded). */
    public static void a11_long_active_session_is_not_stuck_and_idle_rest_is_not_stuck() {
        java.util.function.LongSupplier clockWas = () -> System.currentTimeMillis();
        long[] clk = { 5_000_000L };
        try {
            Dwar.I.setClock(() -> clk[0]);
            Dwar.I.resetMode();

            // a 25-minute ACTIVE conversation: a turn every minute, each re-engaging TASK.
            boolean everStuck = false;
            for (int min = 0; min < 25; min++) {
                Dwar.I.arbitrate(true, false);              // an active turn
                if (Dwar.I.modeStuck()) everStuck = true;
                clk[0] += 60_000;                           // one minute later
            }
            check("a11 AFTER: a 25-minute ACTIVE session is NEVER flagged stuck (activity refreshes the dwell)",
                    !everStuck && Dwar.I.mode() == Dhyaan.Mode.TASK);
            check("a11: the active TASK dwell stays small (reset each turn), far below the stuck ceiling",
                    Dwar.I.dwellMs() <= 60_000 && Dwar.I.dwellMs() < Dwar.STUCK_MS);

            // now the user leaves: the mode settles to INTERNAL and rests there well past the stuck ceiling.
            clk[0] += Dhyaan.MIN_DWELL_MS + 1;
            Dwar.I.arbitrate(false, false);                 // idle → INTERNAL
            check("a11: idle settles to the resting default", Dwar.I.mode() == Dhyaan.Mode.INTERNAL);
            clk[0] += 20 * 60_000;                           // rest 20 minutes (past STUCK_MS)
            check("a11 AFTER: a long IDLE rest in INTERNAL is NOT flagged stuck (resting default is excluded)",
                    Dwar.I.dwellMs() > Dwar.STUCK_MS && !Dwar.I.modeStuck() && Dwar.I.modeHealth().equals("ok"));
        } finally {
            Dwar.I.setClock(clockWas);
            Dwar.I.resetMode();
        }
    }
}
