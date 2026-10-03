import java.util.ArrayList;
import java.util.List;

/**
 * Enrich - the standard context-faculty <b>publish-adapters</b> for the {@link Dwar} gate. Each adapter is a
 * faculty's {@link Dwar.Enrichment}: it answers whether that faculty fires this turn, how relevant it is, and
 * what aged line it would contribute. This is where the faculties that used to hard-inject into every turn now
 * <i>publish</i> to the gate - so {@code AskTool} reads only what the gate admits, and contains no direct
 * {@code *.I.forPrompt()} reach-in (BRAIN-ROADMAP §C.1 / §D Phase 1 acceptance #1).
 *
 * <p><b>Research anchor.</b> The Firing Contract (§B.2) + the thalamic relay (Part 05): context faculties are
 * <i>drivers</i> that publish content; the gate decides admission. <b>Phase 1 is wiring, not firing</b>: each
 * {@code fires()} mirrors the old inline precondition exactly, and each {@code contribute()} returns the exact
 * fragment (prefix + value + trailing separator) the old {@code AskTool} prepended, in the exact same order, so
 * the assembled prompt is byte-for-byte identical (behaviour parity, §E.1). The {@code relevance()} values are
 * observability-only this phase - they populate the faculty-trace but do not suppress anything (that is Phase 2).
 *
 * <p>The 10 adapters are listed in <b>top-to-bottom prompt order</b> (the order the admitted fragments are
 * concatenated), which reproduces the net result of the old code's successive prepends.
 */
final class Enrich {

    private Enrich() {}

    /**
     * Build the standard ordered enrichment list for a turn, wired to the turn's faculties (any may be null -
     * then that adapter simply never fires, matching the old null-guards). The static singletons it reads
     * ({@link Jagat#I}, {@link Sankalp#I}, {@link Sambandh#I}, {@link Chetana#I}) are the same ones the old code
     * reached into. Order = the final top-to-bottom order of the prompt context block.
     */
    static List<Dwar.Enrichment> standard(Timeline timeline, Smriti smriti, Antara antara,
                                          Antahkarana antahkarana, Prerna prerna, Atma atma) {
        List<Dwar.Enrichment> es = new ArrayList<>();

        // 1. Antahkarana (forethought): prior idle thinking on this. Ambient (skipped on a casual reflex).
        es.add(Dwar.enrichment("antahkarana",
            t -> !t.grounded && !t.casual && antahkarana != null,
            t -> 0.40,
            t -> {
                String prior = antahkarana.preparedThought(t.question);
                return frag((prior == null || prior.isBlank()) ? ""
                    : "(You already turned this over while idle — your earlier thinking:\n" + prior + ")\n", "antahkarana");
            }));

        // 2. Sambandh (relationship graph): connected files/people/topics. Ambient.
        es.add(Dwar.enrichment("sambandh",
            t -> !t.grounded && !t.casual,
            t -> 0.30,
            t -> { String linked = Sambandh.I.forPrompt(t.question);
                   return frag(linked.isBlank() ? "" : linked + "\n", "sambandh"); }));

        // 3. Sankalp (intent gravity): the active thread. Ambient. Relevance rises when a live thread exists.
        es.add(Dwar.enrichment("sankalp",
            t -> !t.grounded && !t.casual,
            t -> Sankalp.I.focus().isEmpty() ? 0.20 : 0.70,
            t -> { String intent = Sankalp.I.forPrompt();
                   return frag(intent.isBlank() ? "" : intent + "\n", "sankalp"); }));

        // 4. Jagat (world state): live ambient line, battery freshness enforced at the gate. Ambient.
        //    Relevance is high on a live-state question, low otherwise (P5; observability-only in Phase 1).
        es.add(Dwar.enrichment("jagat",
            t -> !t.grounded && !t.casual,
            t -> Jagat.isLiveStateQuestion(t.question) ? 1.00 : 0.30,
            t -> {
                String world = Jagat.I.gatedLine(t.question);
                if (world.isBlank()) return Fresh.<String>none("jagat");
                Fresh<String> bat = Jagat.I.lastGateBattery();   // let the trace carry the bug field's age/source
                long tSensed = (bat != null && bat.present()) ? bat.tSensed() : System.currentTimeMillis();
                String src   = (bat != null && bat.present()) ? bat.source()  : "jagat";
                return new Fresh<>(world + "\n", tSensed, System.currentTimeMillis(), src, 0.9);
            }));

        // 5. Antara (theory of mind): pitch depth to what Yash knows. Ambient.
        es.add(Dwar.enrichment("antara",
            t -> !t.grounded && !t.casual && antara != null,
            t -> 0.40,
            t -> { String depth = antara.read(t.question);
                   return frag(depth.isBlank() ? "" : "(What Yash knows: " + depth + ")\n", "antara"); }));

        // 6. Chetana.arc (global workspace): a sustained arc across turns. Ambient.
        es.add(Dwar.enrichment("arc",
            t -> !t.grounded && !t.casual,
            t -> 0.30,
            t -> { String arc = Chetana.I.arc();
                   return frag(arc.isBlank() ? "" : "(Where this conversation has been: " + arc + ")\n", "chetana"); }));

        // 7. Prerna (his own affective state): colour the voice by momentum. Ambient.
        es.add(Dwar.enrichment("prerna",
            t -> !t.grounded && !t.casual && prerna != null,
            t -> 0.30,
            t -> { String sm = Prerna.selfMood(prerna.momentum());
                   return frag(sm.isBlank() ? "" : "(Your own state right now: " + sm + ")\n", "prerna"); }));

        // 8. Hetu (causal lead-up): the hedged timeline lead-up for a causal question. Ambient + precondition.
        es.add(Dwar.enrichment("hetu",
            t -> !t.grounded && !t.casual && timeline != null && timeline.enabled() && AskTool.isCausal(t.question),
            t -> 0.80,
            t -> {
                List<String[]> hist = timeline.recent(60);
                if (hist.isEmpty()) return frag("", "hetu");
                List<String> labels = new ArrayList<>();
                for (String[] r : hist) labels.add(AskTool.activityLabel(r));
                String lead = Hetu.explain(labels, AskTool.causalTarget(t.question), 4);
                return frag(lead.isBlank() ? "" :
                    "The lead-up from your own activity timeline (the order things happened - context, not a "
                    + "proven cause):\n" + lead + "\n\n", "hetu");
            }));

        // 9. Smriti (episodic memory): what actually happened before. GROUNDING - runs even on a casual turn
        //    (it sat outside the old !casual block), gated only by !grounded + an episodic question.
        es.add(Dwar.enrichment("episodic",
            t -> !t.grounded && smriti != null && AskTool.isEpisodic(t.question),
            t -> 0.60,
            t -> {
                List<String> ep = smriti.recall(t.question, 5);
                return frag(ep.isEmpty() ? "" :
                    "Here is what actually happened before (your own memory of it; use it to answer, don't invent "
                    + "beyond it):\n- " + String.join("\n- ", ep) + "\n\n", "smriti");
            }));

        // 10. Atma (identity): ground a self-question in his soul. GROUNDING - runs even on a casual turn,
        //     gated only by !grounded + a self-question. Sits closest to the base task (prepended last).
        es.add(Dwar.enrichment("atma",
            t -> !t.grounded && atma != null && Atma.isSelfQuestion(t.question),
            t -> 0.70,
            t -> frag(atma.identity() + "\n", "atma")));

        return es;
    }

    /** wrap a fragment string as an aged contribution, or the no-reading datum when blank (so the gate omits it). */
    private static Fresh<String> frag(String s, String src) {
        return (s == null || s.isBlank()) ? Fresh.<String>none(src) : Fresh.now(s, src, 0.9);
    }
}
