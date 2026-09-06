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
}
