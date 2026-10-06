import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * BRAIN-AUDIT finding #6 (MED-HIGH) — <b>keyword hijack of the gate</b>. The four ambient faculties
 * (antahkarana, sambandh, arc, prerna) scored a CONSTANT relevance, so a contribution's priority was
 * {@code salience × const} and admission was decided by <b>salience alone</b>. Salience is keyword-pumped
 * (Dhyaan's EMPHASIS list, +0.30 for "important:"), so prefixing an ordinary factual question with
 * "important:" flipped these ambient lines from SUPPRESSED to ADMITTED even though their content had nothing
 * to do with the question. Driver B in the audit reproduced it:
 * <pre>
 *   salience=0.20 "what is the capital of France"            [antahkarana(A) sambandh(S) arc(S) prerna(S)]
 *   salience=0.50 "important: what is the capital of France" [antahkarana(A) sambandh(A) arc(A) prerna(A)]
 * </pre>
 *
 * <p><b>Research.</b> Part 15 §11 L96 "Relevance gates salience. Salient-but-irrelevant input is suppressed."
 * PHASE2-LOG claimed "each relevance() is a graded 0..1 of how much it matters now" — but it was a constant.
 *
 * <p><b>The fix.</b> Each ambient faculty's relevance is now a GENUINE per-turn measure: antahkarana by cheap
 * lexical overlap between the question and the goals it turned over ({@code Antahkarana.gateRelevance}, no
 * embedding); sambandh by whether the graph has a node this question names; arc by content-presence (a real
 * sustained pattern exists); prerna by the magnitude of his momentum. A keyword-pumped salience can no longer
 * admit an ambient faculty that has no real per-turn reason to fire.
 *
 * <p>A DETERMINISTIC INTEGRATION test: the REAL {@link Enrich} adapters wired through the REAL {@link Dwar}
 * gate, with salience from the REAL {@link Dhyaan#salience} path (as {@code AskTool} computes it), across
 * multiple turns and in the failing condition (the "important:" prefix). It reproduces the bug — showing the
 * OLD constants WOULD still clear the admit line at this salience — and proves it gone.
 */
public class Audit06GateRelevanceTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    /** salience exactly as AskTool computes it for a turn (Dhyaan.salience over the real Manas/Vivek read). */
    private static double salienceOf(String q) {
        return Dhyaan.salience(q, Manas.read(q), Vivek.classify(q));
    }

    private static Dwar.TurnContext turn(String q) {
        return new Dwar.TurnContext(q, false, false, Vivek.classify(q), Manas.read(q), salienceOf(q));
    }

    private static Dwar.Contribution of(Dwar.Admit a, String faculty) {
        for (Dwar.Contribution c : a.contributions) if (c.faculty.equals(faculty)) return c;
        return null;
    }

    public static void a06_keyword_no_longer_admits_irrelevant_ambient_context() throws Exception {
        // Keep the singleton workspace deterministic for the arc sub-check below.
        Chetana.I.clear();

        // Real faculties with REAL content, but about a topic UNRELATED to the factual question we will ask.
        Path dir = Files.createTempDirectory("vyom-a06");
        Antahkarana ak = new Antahkarana(null, null, null);
        ak.recordForesight("kubernetes rollout canary step", "the canary step is the real risk; widen the soak.");
        Prerna prFlat = new Prerna(dir.resolve("prerna-flat"));   // momentum 0.0 → mood line blank, relevance floor

        List<Dwar.Enrichment> ens = Enrich.standard(null, null, null, ak, prFlat, null);

        // ---- The failing condition: the "important:" prefix pumps salience on an UNRELATED factual question ----
        String pumped = "important: what is the capital of France";
        double sPumped = salienceOf(pumped);
        check("a06: the 'important:' prefix really does pump salience (>= 0.50, reproduces the hijack setup)",
                sPumped >= 0.50 - 1e-9);

        // Reproduce the BUG: the OLD constant relevances (antahkarana 0.45, prerna 0.25) at this pumped salience
        // WOULD clear the admit threshold — i.e. "important:" alone would have admitted them (driver B).
        check("a06 BEFORE: the OLD constant antahkarana relevance (0.45) WOULD be admitted at this salience",
                Dhyaan.priority(sPumped, 0.45) > Dwar.ADMIT_THRESHOLD);
        check("a06 BEFORE: the OLD constant prerna relevance (0.25) WOULD be admitted at this salience",
                Dhyaan.priority(sPumped, 0.25) > Dwar.ADMIT_THRESHOLD);

        // AFTER: through the real gate, both ambient faculties are SUPPRESSED on the unrelated pumped turn.
        Dwar.Admit pumpedAdmit = Dwar.I.admit(turn(pumped), ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        Dwar.Contribution akP = of(pumpedAdmit, "antahkarana");
        Dwar.Contribution prP = of(pumpedAdmit, "prerna");
        check("a06 AFTER: antahkarana is SUPPRESSED on the pumped-but-unrelated turn (relevance at floor, not a constant)",
                akP != null && !akP.admitted && akP.disposition.equals("suppressed"));
        check("a06 AFTER: antahkarana's per-turn relevance is at the floor (not the old 0.45)", akP.relevance < 0.08);
        check("a06 AFTER: prerna is SUPPRESSED on the pumped turn with a flat mood (relevance tracks intensity)",
                prP != null && !prP.admitted && prP.disposition.equals("suppressed"));
        check("a06 AFTER: the pumped-but-unrelated turn injects NO ambient line", !pumpedAdmit.context.contains("earlier thinking")
                && !pumpedAdmit.context.contains("Your own state right now"));

        // ---- Relevance GENUINELY varies with the turn: the SAME antahkarana adapter admits on the MATCHING turn ----
        // (proves this is per-turn relevance, not blanket suppression). No "important:" — relevance alone carries it.
        String matching = "kubernetes rollout canary step";
        Dwar.Admit matchAdmit = Dwar.I.admit(turn(matching), ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        Dwar.Contribution akM = of(matchAdmit, "antahkarana");
        check("a06: on the MATCHING question antahkarana is ADMITTED (relevance rose with the question, no keyword needed)",
                akM != null && akM.admitted && akM.disposition.equals("admitted"));
        check("a06: antahkarana's relevance is genuinely per-turn (matching >> unrelated)",
                akM.relevance > akP.relevance + 0.3);
        check("a06: the matching turn carries the idle-thinking line", matchAdmit.context.contains("earlier thinking"));

        // ---- prerna's relevance is per-turn (magnitude of momentum), not a constant ----
        Prerna prStrong = new Prerna(dir.resolve("prerna-strong"));
        prStrong.reward(0.8);   // a strong positive momentum → the mood line is present and worth colouring
        check("a06: a strong momentum is actually recorded (the mood line will be non-blank)", prStrong.momentum() >= 0.5);
        List<Dwar.Enrichment> ensStrong = Enrich.standard(null, null, null, ak, prStrong, null);
        // on a genuinely salient turn a pronounced mood IS admitted — relevance scales with intensity, not a flat const.
        Dwar.Admit strongAdmit = Dwar.I.admit(turn(pumped), ensStrong, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        Dwar.Contribution prS = of(strongAdmit, "prerna");
        check("a06: prerna's per-turn relevance rises with momentum magnitude (strong >> flat)",
                prS != null && prS.relevance > prP.relevance + 0.2);

        Chetana.I.clear();
    }

    /** arc's relevance is now content-presence (a real sustained pattern), not a constant 0.30 every turn. */
    public static void a06_arc_relevance_is_content_presence_not_a_constant() {
        Chetana.I.clear();
        List<Dwar.Enrichment> ens = Enrich.standard(null, null, null, null, null, null);
        String q = "important: how do i center a div";   // pumped salience, but no conversation arc yet
        // No arc yet (fewer than 3 turns): arc relevance is at the floor and it is suppressed even when pumped.
        Dwar.Admit noArc = Dwar.I.admit(turn(q), ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        Dwar.Contribution a0 = of(noArc, "arc");
        check("a06: with no sustained pattern arc relevance is at the floor (not the old constant 0.30)",
                a0 != null && a0.relevance < 0.08 && !a0.admitted);

        // Build a real sustained HARD arc (3 hard turns) → arc() self-gates to non-blank → relevance rises.
        Chetana.I.attend("design the distributed scheduler", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        Chetana.I.attend("shard the scheduler queue", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        Chetana.I.attend("handle scheduler backpressure", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
        Dwar.Admit withArc = Dwar.I.admit(turn(q), ens, Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        Dwar.Contribution a1 = of(withArc, "arc");
        check("a06: once a real sustained pattern exists arc relevance rises above the floor (per-turn, content-gated)",
                a1 != null && a1.relevance > a0.relevance + 0.2 && a1.admitted);
        Chetana.I.clear();
    }
}
