/**
 * ModelHealth - the thin, advisory contract between a health watchdog (Prahari) and
 * the AiRouter. The router READS advice (usable) and REPORTS real outcomes (observe);
 * the watchdog implements both. Deliberately tiny so the router stays decoupled and,
 * when no watchdog is set, everything is trivially usable (safe default).
 */
public interface ModelHealth {

    /** ADVICE the router reads: is this cloud model currently worth trying? Safe default: true. */
    boolean usable(String model);

    /** SIGNAL the router reports: the outcome + latency of a real call to this model. */
    void observe(String model, boolean ok, long latencyMs);

    /**
     * Phase 9 (BRAIN-ROADMAP §D Phase 9): the RICHER routing advice the quality path needs. `usable()` is
     * binary (DOWN or not), so a slow-but-up cloud reads the same as a fast healthy one and the router cannot
     * PREFER the reliable brain over the degraded one — it just races them flat. A grade lets the router route
     * TO the best available brain and AROUND the failing one, which is the research rule for a selector:
     * "arbitrate ... by reliability — use the cache only while it has recently been right in this context"
     * (docs/brain-research/06-basal-ganglia.md §11, Daw 2005), and the ACC stay/leave rule "accumulate evidence
     * that the current approach is failing ... abandon it at a threshold that rises with switching cost ...
     * this replaces fixed retry counts" (docs/brain-research/11-cingulate-acc.md §11, Hayden 2011).
     *
     * <p>Ordinal is the routing priority (lower = preferred): UP &lt; UNKNOWN &lt; DEGRADED &lt; DOWN. UNKNOWN
     * (never observed) ranks optimistically, just after UP, so a model with no data is still tried before one
     * known to be slow — matching the watchdog's optimistic-start contract.
     */
    enum Grade { UP, UNKNOWN, DEGRADED, DOWN }

    /**
     * Routing advice as a 4-way grade. DEFAULT derives from {@link #usable}: usable &rArr; UNKNOWN (optimistic,
     * no finer signal available), not-usable &rArr; DOWN. So every existing ModelHealth keeps working unchanged,
     * a watchdog with real state (Prahari) OVERRIDES this to distinguish UP/DEGRADED, and an absent watchdog
     * (health == null in the router) degrades the whole path to today's flat behaviour. Never throws.
     */
    default Grade grade(String model) { return usable(model) ? Grade.UNKNOWN : Grade.DOWN; }
}
