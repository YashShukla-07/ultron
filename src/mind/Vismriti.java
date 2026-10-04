/**
 * Vismriti (विस्मृति - "forgetting") - the counter-force to memory. A mind that only ever accumulates isn't a
 * mind, it's a ledger; real remembering is selective, and old, un-revisited moments fade. Smriti ({@link Smriti})
 * keeps the episodic timeline; Vismriti is the decay curve over it - past a horizon, an old episode is let go,
 * so what remains is what's recent or has been kept alive, not everything that ever happened.
 *
 * Deliberately gentle and deterministic: a long HORIZON (episodes older than this fade) and a KEEP_MIN floor
 * (the most-recent N are never forgotten, however old), so the timeline stays useful and nothing recent is lost.
 * Pure + static - the policy is just two numbers and a cutoff - so it's fully unit-testable and costs nothing.
 * Applied by {@link Smriti} itself as episodes are recorded, so no faculty has to schedule it.
 */
public final class Vismriti {

    private Vismriti() {}

    /** episodes older than this fade (unless protected by KEEP_MIN). ~6 months - long enough to stay useful. */
    public static final long HORIZON_MS = 180L * 24 * 3600_000L;

    /** the most-recent this-many episodes are never forgotten, no matter how old they are. */
    public static final int KEEP_MIN = 100;

    /** the timestamp before which an episode is old enough to fade. Pure + static. */
    public static long cutoff(long now) { return now - HORIZON_MS; }

    /** would an episode at time {@code at} be old enough to fade, as of {@code now}? Pure + static. */
    public static boolean stale(long at, long now) { return at < cutoff(now); }

    // =====================================================================================================
    // Homeostatic downscaling (SHY) — the paired WEAKENING every learning loop runs beside its strengthening.
    //
    // Research anchors (docs/brain-research):
    //   · Part 21 §11 "Selective strengthen + global downscale" — "pair every strengthening with proportional
    //     downscaling that SPARES the strongest, or the store grows without bound and loses signal" (SHY,
    //     Tononi & Cirelli 2014; de Vivo 2017).
    //   · Part 22 §11 "Multiplicative rescale preserves content" — "scale PROPORTIONALLY so relative rankings
    //     (the learned content) survive — don't clip or reset" (Turrigiano 2008), and "always pair plastic with
    //     homeostatic" (Abbott & Nelson 2000).
    //   · 00-synthesis P6 "pair every strengthening with homeostatic downscaling / pruning, or the system
    //     saturates and forgets."
    //
    // This is ONE proven policy, pure + static, shared by PlanCache / Playbook / Knowledge and by Manthan's
    // DOWNSCALE stage — so "the strong survive, the weak fade" is defined in exactly one place and costs nothing.
    // =====================================================================================================

    /** the gentle proportional shrink one consolidation pass applies to a weight (keep most of it; never wipe). */
    public static final double DOWNSCALE_FACTOR = 0.90;
    /** an entry at/above this fraction of the field's strongest is SPARED (SHY spares the large synapses). */
    public static final double SPARE_FRACTION = 0.80;
    /** a weight that has decayed to/below this carries no usable signal and may be pruned. */
    public static final double PRUNE_FLOOR = 0.05;

    private static double clamp01(double v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }

    /**
     * Multiplicative downscale of a weight by {@code factor} in 0..1, clamped ≥ 0. PROPORTIONAL: a whole set
     * of weights scaled by the same factor keeps its relative ordering (the learned content), exactly the
     * Turrigiano "multiplicative rescale preserves content" rule — the opposite of a clip or reset. Pure + static.
     */
    public static double scale(double w, double factor) {
        double v = w * clamp01(factor);
        return v < 0 ? 0 : v;
    }

    /**
     * Homeostatic pull of a weight a {@code pull} fraction (0..1) back toward a resting {@code baseline}
     * (synaptic scaling toward a set-point, Turrigiano 2008): {@code next = w + pull·(baseline − w)}. The
     * un-rehearsed drifts toward neutral; any later re-use pushes it back up, so nothing in active use is lost.
     * {@code pull == 0} is a no-op (today's behaviour). Pure + static.
     */
    public static double towardBaseline(double w, double baseline, double pull) {
        return w + clamp01(pull) * (baseline - w);
    }

    /**
     * SHY spare-the-strong test: is {@code w} within {@code spareFraction} of the strongest {@code max}? A
     * spared weight is NOT downscaled on this pass, so a proven-strong entry never fades. False when there is
     * no positive max (nothing to be strong relative to). Pure + static.
     */
    public static boolean strong(double w, double max, double spareFraction) {
        if (max <= 0) return false;
        return w >= clamp01(spareFraction) * max;
    }

    /** prunable: a weight has faded to/below {@code floor} and no longer carries usable signal. Pure + static. */
    public static boolean faded(double w, double floor) { return w <= floor; }

    // ACh is the ENCODE / CONSOLIDATE mode switch, not a "more plasticity → prune harder" dial:
    //   · Part 02 §8 (L163): "ACh sets the memory mode. High ACh means encode new input; low ACh means consolidate
    //     and retrieve (Hasselmo 2006)."  §11 (L208): "Use 'encoding' mode when the user is present and engaged, and
    //     'consolidation' mode when idle. Don't run both at full strength at once."  (L225: "the encode/consolidate
    //     switch that should gate Manthan.")
    //   · Part 21 §2 (L30): "SWS is a low-acetylcholine, low-noradrenaline state — precisely the condition that
    //     favours hippocampus→cortex information flow rather than encoding"; §7 (L72): "Low ACh/NE during SWS opens
    //     the consolidation channel"; §5 (L57): global downscaling happens "across sleep, esp. SWS".
    // So the renormalisation runs at FULL strength when ACh is resting/low (consolidation mode) and is LIGHTENED
    // while ACh is still raised by recent encoding (a fresh surprise/novelty) — never the reverse.

    /**
     * The per-pass downscale FACTOR, gated by the ACh encode/consolidate switch ({@link Bhaav#ach()}): raised ACh
     * (still encoding) → a LIGHTER renormalisation (factor nearer 1); low ACh (consolidation mode) → the full,
     * slightly deeper pass. NEUTRAL/unavailable ACh ({@code 0.5}) returns {@code base} EXACTLY (parity, §E.4).
     * Bounded to a tight band so a bad Bhaav signal can tug but never wipe a store. Pure + static.
     */
    public static double factorFor(double base, double ach) {
        double adj = (clamp01(ach) - 0.5) * 0.2;          // −0.1 .. +0.1 around neutral
        double f = base + adj;                            // higher ach (encoding) → larger factor → lighter downscale
        double lo = Math.max(0.50, base - 0.15), hi = Math.min(0.99, base + 0.10);
        return f < lo ? lo : (f > hi ? hi : f);
    }

    /**
     * The homeostatic PULL toward baseline for this pass, gated by the same switch: raised ACh (encoding) pulls the
     * un-rehearsed back toward neutral more GENTLY; low ACh (consolidation) a little harder. NEUTRAL/unavailable ACh
     * ({@code 0.5}) returns {@code base} exactly (parity). Bounded to [0.05, 0.40] so it is always gentle. Pure + static.
     */
    public static double pullFor(double base, double ach) {
        double f = base - (clamp01(ach) - 0.5) * 0.2;     // neutral → base; ach 1 → base−0.1; ach 0 → base+0.1
        return f < 0.05 ? 0.05 : (f > 0.40 ? 0.40 : f);
    }
}
