/**
 * Lap — a per-turn telemetry trace for one {@link Ai#ask} call. An F1 engine is fast because every lap is
 * timed; before this, "hii feels slow" was a feeling with no number behind it. Each answered turn emits ONE
 * structured line to stdout (captured to app.log by run.sh), so the route taken and its timings are observable:
 *
 *   LAP goal=SIMPLE path=fast:8000 ftt=120ms done=430ms model=vyom-fast-trained:3b fallbacks=0
 *
 * ftt = time to first token (streaming turns only; "-" when not streamed). done = wall-clock to the full answer.
 * path = which brain answered. fallbacks = tiers tried and abandoned before the winner. Zero cost beyond one
 * println per turn; never throws.
 */
public final class Lap {

    private final FastRouter.Complexity cx;
    private final long t0 = System.nanoTime();
    private volatile long firstTokenNs = -1;
    private volatile String path  = "none";
    private volatile String model = "-";
    private volatile int fallbacks = 0;

    // Faculty-trace seam (BRAIN-ROADMAP §B.2, Phase 1). The gate (Dwar) runs in the answer path (AskTool) while
    // the Lap is created and emitted here in Ai.ask — same thread, so a thread-local carries the per-turn trace
    // across with zero coupling. AskTool calls Lap.trace(...) right before ai.ask; emit() consumes it ONCE (the
    // first Lap to emit on this thread), so later verification/debate asks on the same thread don't re-use it.
    private static final ThreadLocal<String> TRACE = new ThreadLocal<>();

    /** Attach this turn's faculty-trace so it rides the next LAP line emitted on this thread. */
    public static void trace(String trace) { if (trace != null) TRACE.set(trace); }

    // Triage-trace seam (BRAIN-ROADMAP §D Phase 3). The triage escalation decision (Nirnay) is made in the
    // answer path (AskTool); like the faculty-trace, a thread-local carries the one-line decision across to the
    // Lap emitted in Ai.ask, so the LAP line shows WHY the cheap gist escalated (the ambiguity/stakes reason).
    private static final ThreadLocal<String> TRIAGE = new ThreadLocal<>();

    /** Attach this turn's triage decision so it rides the next LAP line emitted on this thread. */
    public static void triage(String triage) { if (triage != null) TRIAGE.set(triage); }

    // Bhaav-trace seam (BRAIN-ROADMAP §D Phase 5). The neuromodulation levels for this turn (NE/5-HT/ACh) and the
    // EVC-gated disposition of the expensive checks (e.g. Samiksha ran/skipped) are set in the answer path and, like
    // the faculty-trace, carried across to the Lap via a thread-local so the LAP line shows the gain state per turn.
    private static final ThreadLocal<String> BHAAV = new ThreadLocal<>();

    /** Attach this turn's Bhaav levels + EVC dispositions so they ride the next LAP line emitted on this thread. */
    public static void bhaav(String bhaav) { if (bhaav != null) BHAAV.set(bhaav); }

    // Mind-trace seam (BRAIN-ROADMAP §D Phase 7). The integration state for this turn — the mode now driving
    // (task/internal/reorient, with a stuck/thrash flag) and whether the turn crossed the ignition threshold into a
    // global broadcast or stayed local — is set in the answer path and, like the others, carried across to the Lap via
    // a thread-local so the LAP line shows mode transitions + ignition events (acceptance #1/#3).
    private static final ThreadLocal<String> MIND = new ThreadLocal<>();

    /** Attach this turn's mode + ignition read-out so it rides the next LAP line emitted on this thread. */
    public static void mind(String mind) { if (mind != null) MIND.set(mind); }

    // Route-trace seam (BRAIN-ROADMAP §D Phase 9 — the engine + online/cloud path). The cloud-routing decision
    // for this turn — which health tier served it (cloud=HEALTHY/DEGRADED/DOWN) and the models raced — is made
    // in AiRouter.resolveCands, called on the Ai.ask thread for the hot path, and carried across to the Lap via
    // a thread-local like the others. This is what makes "a degraded cloud is detected + routed around, visible
    // in LAP" true, and the no-silent-failure rule enforceable (11-cingulate-acc.md §11, "no monitor → silent
    // failures"). A background hedge/debate racer on another thread simply doesn't set it — best-effort, cheap.
    private static final ThreadLocal<String> ROUTE = new ThreadLocal<>();

    /** Attach this turn's cloud-routing decision so it rides the next LAP line emitted on this thread. */
    public static void route(String route) { if (route != null) ROUTE.set(route); }

    public Lap(FastRouter.Complexity cx) { this.cx = cx; }

    /** Record the first streamed token (idempotent — only the first call counts). */
    public void firstToken() { if (firstTokenNs < 0) firstTokenNs = System.nanoTime(); }

    /** Name the brain that answered this turn. */
    public void won(String path, String model) { this.path = path; this.model = (model == null ? "-" : model); }

    /** A tier was tried and produced nothing, so we moved to the next one. */
    public void fallback() { fallbacks++; }

    /** Emit the lap line. {@code answered} is false when every tier came back empty. */
    public void emit(boolean answered) {
        try {
            long doneMs = (System.nanoTime() - t0) / 1_000_000;
            String ftt = firstTokenNs < 0 ? "-" : ((firstTokenNs - t0) / 1_000_000) + "ms";
            String tr = TRACE.get();
            if (tr != null) TRACE.remove();   // consume once, so a later same-thread ask doesn't re-emit it
            String tg = TRIAGE.get();
            if (tg != null) TRIAGE.remove();  // consume once (same as the faculty-trace)
            String bh = BHAAV.get();
            if (bh != null) BHAAV.remove();   // consume once (same as the faculty-trace)
            String mn = MIND.get();
            if (mn != null) MIND.remove();    // consume once (same as the faculty-trace)
            String rt = ROUTE.get();
            if (rt != null) ROUTE.remove();   // consume once (same as the faculty-trace)
            System.out.println("LAP goal=" + cx + " path=" + path + " ftt=" + ftt
                    + " done=" + doneMs + "ms model=" + model + " fallbacks=" + fallbacks
                    + (answered ? "" : " EMPTY")
                    + (tg != null ? " triage=" + tg : "")
                    + (bh != null ? " bhaav=" + bh : "")
                    + (mn != null ? " mind=" + mn : "")
                    + (rt != null ? " route=" + rt : "")
                    + (tr != null ? " trace=" + tr : ""));
        } catch (Exception ignored) {}
    }
}
