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
}
