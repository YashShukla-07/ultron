import java.util.List;

/**
 * BRAIN-AUDIT finding #8 (MED) — <b>freshness was not enforced in ONE place</b>. {@code Dwar.admit()} — the path
 * every contribution takes — never inspected {@code datum.ageMs()}, and 9/10 adapters stamped {@code Fresh.now(...)}
 * so their "age" was ~0 by construction. Freshness lived scattered across Jagat / Dwar.read / Karna, and a faculty
 * whose content was genuinely OLD (antahkarana's idle foresight) presented it as if just formed.
 *
 * <p><b>Research.</b> §B.1 "no faculty may assert a fact about the present without an age"; Part 05 "the relay holds
 * no cache… it drops anything outside its validity window."
 *
 * <p><b>The fix.</b> An Enrichment may declare a validity window ({@code horizonMs}); {@code Dwar.admit} now WITHHOLDS
 * an admitted datum older than that window — freshness enforced at the gate, the one path. Antahkarana stamps the
 * REAL time a thought was formed (not {@code Fresh.now}) and declares a window, so a prepared thought that has gone
 * stale as the world moved on is withheld. (Jagat keeps its own finer per-field enforcement; episodic/identity stay
 * timeless.) The NE battery source also became an aged read (Jagat.battery) instead of the bare {@code Jagat.now()}.
 *
 * <p>A DETERMINISTIC INTEGRATION test: the REAL antahkarana wired through the REAL {@link Enrich} adapters + REAL
 * {@link Dwar} gate, across two turns. The SAME question, the SAME content, the SAME relevance and salience — only
 * the AGE differs: a thought formed beyond the window is withheld AT THE GATE (which before the fix it never checked),
 * while a freshly-formed one is admitted. That isolates age as the sole cause.
 */
public class Audit08GateFreshnessTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static Dwar.TurnContext turn(String q) {
        return new Dwar.TurnContext(q, false, false, Vivek.classify(q), Manas.read(q), Dhyaan.salience(q, Manas.read(q), Vivek.classify(q)));
    }

    private static Dwar.Contribution of(Dwar.Admit a, String faculty) {
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals(faculty)) return c;
        return null;
    }

    public static void a08_gate_withholds_a_stale_contribution_admits_a_fresh_one() {
        Chetana.I.clear();
        try {
            Antahkarana ak = new Antahkarana(null, null, null);
            String q = "optimize the vector index for recall latency";
            long now = System.currentTimeMillis();

            // ---- Turn 1: the thought was formed 7 h ago; the validity window is 6 h → the gate WITHHOLDS it. ----
            ak.recordForesight(q, "the HNSW ef_search is the knob; raise it and re-measure p95.", now - 7L * 60 * 60 * 1000);
            List<Dwar.Enrichment> ens = Enrich.standard(null, null, null, ak, null, null);
            Dwar.Admit stale = Dwar.I.admit(turn(q), ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
            Dwar.Contribution akStale = of(stale, "antahkarana");
            check("a08: a stale foresight fired (its relevance/priority cleared the gate — it is not suppressed)",
                    akStale != null && akStale.fired && !akStale.disposition.equals("suppressed"));
            check("a08 AFTER: the gate WITHHOLDS the stale foresight (age > validity window), not admitted",
                    akStale != null && !akStale.admitted && akStale.disposition.equals("stale"));
            check("a08: the withheld-stale contribution is visible in the faculty-trace", stale.trace.contains("antahkarana(stale,"));
            check("a08: the stale thought reached NO context (not re-asserted as current)", !stale.context.contains("earlier thinking"));

            // ---- Turn 2: the SAME thought, re-formed just now → within the window → the gate ADMITS it. ----
            // Same question, same content, same relevance+salience; only the AGE changed. Isolates age as the cause.
            ak.recordForesight(q, "the HNSW ef_search is the knob; raise it and re-measure p95.", now);
            Dwar.Admit fresh = Dwar.I.admit(turn(q), ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
            Dwar.Contribution akFresh = of(fresh, "antahkarana");
            check("a08 AFTER: a freshly-formed foresight (within the window) IS admitted — only the age changed",
                    akFresh != null && akFresh.admitted && akFresh.disposition.equals("admitted"));
            check("a08: the fresh thought reaches the context", fresh.context.contains("earlier thinking"));
            check("a08: relevance was identical across both turns (age, not relevance, decided admission)",
                    akStale != null && akFresh != null && Math.abs(akStale.relevance - akFresh.relevance) < 1e-9
                            && akStale.relevance > Dwar.ADMIT_THRESHOLD);
        } finally {
            Chetana.I.clear();
        }
    }
}
