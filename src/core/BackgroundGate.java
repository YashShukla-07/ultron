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
 * background daemons are gated. That includes the PAIRED weakening of that learning: Manthan's model-free
 * REPLAY / DOWNSCALE / MAINTAIN stages consult only {@link #allowedLocal()} (BUSY), never EFFORT/BRAIN, so the
 * learning loops are never left reinforce-only under QUICK or LOCAL. Set VYOM_BG_ALWAYS=1 to force the heavy
 * passes on regardless (a bigger box that wants constant background thinking).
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

    /** May the background mind do a (model-calling) pass right now? Checks BUSY + EFFORT + BRAIN (see class doc). */
    public static boolean allowed(AiRouter router) { return blockReason(router) == null; }

    /**
     * Why the HEAVY (model-calling) background mind may NOT run now - {@code "busy"} | {@code "quick"} |
     * {@code "local"} - or null when it may. Same decision as {@link #allowed(AiRouter)}, but it names the
     * lever so a stage trace can say which one held it back.
     */
    public static String blockReason(AiRouter router) {
        if ("1".equals(Env.get("VYOM_BG_ALWAYS"))) return null;   // explicit opt-out of the gate
        if (busy()) return "busy";                                 // an answer is being produced - don't compete
        if (Vivek.effort() == Vivek.Effort.QUICK) return "quick";  // user wants lean/fast
        if (router != null && router.brain() == AiRouter.Brain.LOCAL) return "local";   // on-device: spare the RAM
        return null;
    }

    /**
     * May CHEAP, MODEL-FREE background bookkeeping run now - Manthan's REPLAY / DOWNSCALE / MAINTAIN (a few local
     * file writes, no model, no RAM/GPU spike)? Only BUSY applies: EFFORT and BRAIN are RAM levers for MODEL work
     * (class doc), and the paired downscale is part of "live experience learning", which they must not switch off
     * (docs/brain-research/21-sleep-memory.md L115/L129 - never let the offline mode stop running).
     */
    public static boolean allowedLocal() {
        if ("1".equals(Env.get("VYOM_BG_ALWAYS"))) return true;
        return !busy();
    }

    /** Router-less variant for daemons that don't hold the router (checks BUSY + EFFORT only). */
    public static boolean allowed() { return allowed(null); }
}
