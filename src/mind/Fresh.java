import java.util.Objects;

/**
 * Fresh&lt;T&gt; - a reading that knows how old it is. The one carrier every sensor/belief faculty
 * returns instead of a bare value, so a stale percept can never be re-asserted as "now".
 *
 * <p><b>Research anchor:</b> the Freshness Contract (docs/BRAIN-ROADMAP.md §B.1), implementing
 * principle <b>P2 "never serve a stale percept as 'now'"</b> (docs/brain-research/00-synthesis.md §2).
 * It is grounded in three dossiers:
 * <ul>
 *   <li><b>Part 10 (insula / interoception):</b> self-state is "how do you feel - <i>now</i>?", a
 *       present-moment estimate assembled from live signals and stamped with its {@code as_of}, never
 *       a cached snapshot served as current. The battery bug was the anterior-insula summary served
 *       from an old posterior reading with no {@code as_of} and no prediction-error check.</li>
 *   <li><b>Part 08 (hippocampus/MTL):</b> "memory answers <i>what WAS</i>; only perception answers
 *       <i>what IS</i>." A stored reading is an episode bound to its time - presenting it as the
 *       present is recalling an episode and mislabelling it a perception.</li>
 *   <li><b>Part 05 (thalamus / relay):</b> the relay holds no cache; it forwards live, timestamped
 *       values and drops anything outside its validity window. Caching inside the router is exactly
 *       how stale data "looks fresh because it came from the gate".</li>
 * </ul>
 *
 * <p>Every reading is {@code (value, tSensed, tReceived, source, reliability)}. On use it is
 * refreshed-on-demand if {@link #stale(long)}, or labelled with {@link #ageMs()}, or omitted -
 * <b>never</b> printed as current with no age. This type makes the illegal fourth move (a bare
 * stale "now") inexpressible: a reading always carries its age.
 *
 * <p>Immutable (a record). {@code T} is the reading's own type (a battery string, a frontmost-app
 * name, an online flag, a web fact, a camera frame handle, ...).
 */
public record Fresh<T>(
    T      value,        // the reading itself (null = no reading)
    long   tSensed,      // epoch ms when the world was actually sampled
    long   tReceived,    // epoch ms when Vyom received it (>= tSensed)
    String source,       // "pmset", "frontApp", "Netra:frame", "web:duckduckgo" ...
    double reliability   // 0..1 confidence in this source right now
) {
    /** how old (ms) this reading is, measured against the wall clock now. P2: age is never implicit. */
    public long ageMs()            { return System.currentTimeMillis() - tSensed; }

    /** true when this reading is older than its field's freshness horizon {@code hz} (ms). */
    public boolean stale(long hz)  { return ageMs() > hz; }

    /** true when there is an actual reading (not a "no reading" placeholder). */
    public boolean present()       { return value != null; }

    // ---- convenience factories (keep every call site honest: a reading is born with a timestamp) ----

    /** a reading sensed and received now (tSensed == tReceived == now). The common sample case. */
    public static <T> Fresh<T> now(T value, String source, double reliability) {
        long t = System.currentTimeMillis();
        return new Fresh<>(value, t, t, source, reliability);
    }

    /** a reading sensed at {@code tSensed} and received now - for a value sampled a known moment ago. */
    public static <T> Fresh<T> at(T value, long tSensed, String source, double reliability) {
        return new Fresh<>(value, tSensed, System.currentTimeMillis(), source, reliability);
    }

    /** the "no reading" datum: present()==false, so a use site omits it rather than inventing a value. */
    public static <T> Fresh<T> none(String source) {
        long t = System.currentTimeMillis();
        return new Fresh<>(null, t, t, source, 0.0);
    }

    /** true when this reading's value differs from {@code prior} - the change-detection primitive
     *  (P1: emit on change, not every steady-state tick). Null-safe both ways; a first read (prior
     *  null) counts as changed only when this has a value. */
    public boolean changedFrom(T prior) { return !Objects.equals(value, prior); }
}
