import java.util.concurrent.atomic.AtomicInteger;

/**
 * BackgroundGate - the one decision the in-app background mind (Manthan refine, Gyan gather, Antahkarana mull)
 * consults before doing a pass. It exists to keep those daemons from spiking RAM or stealing the GPU at the
 * wrong moment, and to make that behaviour follow the two controls the user actually drives - EFFORT and BRAIN.
 *
 * Why: the background mind is the expensive organ. On a 16 GB Mac a single Manthan consolidation over thousands
 * of facts loads a multi-GB local model, and if it fires while the user is waiting on an answer the two fight
 * over the GPU (the "hii took 31 s + RAM 91%" case). The idle daemons already stand down after the app-level
 * activity window; this adds the three RAM levers on top:
 *
 *   - BUSY  : never run a background pass while a user turn is in flight (VyomEngine brackets each run() with
 *             {@link #enterTurn()}/{@link #exitTurn()}), so the answer always owns the machine.
 *   - BRAIN : under a LOCAL pin, skip background refine/gather entirely - on-device it would burn the scarce
 *             local-model RAM the answer needs, and its cloud refinement is disabled under LOCAL anyway.
 *   - EFFORT: under QUICK, skip it - the user asked Vyom to stay lean and fast, so the heavy background thinking
 *             steps down with the answer pipeline.
 *
 * Live experience/memory learning (Playbook, Lessons, Habits, plain memory) is unaffected - only the heavy
 * background daemons are gated. Set VYOM_BG_ALWAYS=1 to force them on regardless (a bigger box that wants
 * constant background thinking).
 */
public final class BackgroundGate {
    private BackgroundGate() {}

    private static final AtomicInteger inFlight = new AtomicInteger(0);

    /** Mark a user turn as started. Reentrant/nesting-safe (a sub-run just bumps the count). */
    public static void enterTurn() { inFlight.incrementAndGet(); }
    /** Mark a user turn as finished. Never drops below zero. */
    public static void exitTurn()  { inFlight.updateAndGet(n -> n > 0 ? n - 1 : 0); }
    /** true while at least one user turn is being produced. */
    public static boolean busy()   { return inFlight.get() > 0; }

    /** May the background mind do a pass right now? Checks BUSY + EFFORT + BRAIN (see class doc). */
    public static boolean allowed(AiRouter router) {
        if ("1".equals(Env.get("VYOM_BG_ALWAYS"))) return true;   // explicit opt-out of the gate
        if (busy()) return false;                                  // an answer is being produced - don't compete
        if (Vivek.effort() == Vivek.Effort.QUICK) return false;    // user wants lean/fast
        if (router != null && router.brain() == AiRouter.Brain.LOCAL) return false;   // on-device: spare the RAM
        return true;
    }

    /** Router-less variant for daemons that don't hold the router (checks BUSY + EFFORT only). */
    public static boolean allowed() { return allowed(null); }
}
