/**
 * Route — the engine's routing decision for one turn, computed ONCE. The hot path used to re-derive the same
 * facts (complexity, online?, local allowed?, which tier) several times per {@link Ai#ask} call — every branch
 * re-ran {@link FastRouter#complexity}. Collapsing them into one immutable value makes the decision cheap and,
 * more importantly, INSPECTABLE: a single object that can be logged and reasoned about, instead of logic smeared
 * across a conditional cascade. Behaviour is unchanged — same tiers, same thresholds, same fallback order.
 */
public final class Route {

    /** Task complexity, from the single source of truth {@link FastRouter#complexity}. */
    public final FastRouter.Complexity complexity;
    /** True when the cloud is the PRIMARY brain right now (online AND cloud enabled AND not LOCAL-pinned). */
    public final boolean online;
    /** True when a local model may be used at all (no router, or the router allows local). */
    public final boolean localAllowed;
    /** Fast tier: greetings / everyday questions — the warm 4B/3B carries these for instant answers. */
    public final boolean fastTier;
    /** Heavy tier: COMPLEX reasoning / CODE — the bigger on-demand model (or the disk-streamer). */
    public final boolean heavyTier;

    private Route(FastRouter.Complexity complexity, boolean online, boolean localAllowed,
                  boolean fastTier, boolean heavyTier) {
        this.complexity   = complexity;
        this.online       = online;
        this.localAllowed = localAllowed;
        this.fastTier     = fastTier;
        this.heavyTier    = heavyTier;
    }

    /** Compute the route for {@code goalHint}. {@code router} may be null (local-only). */
    public static Route of(String goalHint, AiRouter router) {
        FastRouter.Complexity cx = FastRouter.complexity(goalHint);
        boolean online       = router != null && router.online() && router.cloudEnabled();
        boolean localAllowed = router == null || router.localEnabled();
        boolean fast  = cx == FastRouter.Complexity.SIMPLE || cx == FastRouter.Complexity.NORMAL;
        boolean heavy = cx == FastRouter.Complexity.COMPLEX || cx == FastRouter.Complexity.CODE;
        return new Route(cx, online, localAllowed, fast, heavy);
    }
}
