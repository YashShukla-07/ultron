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
 * <i>drivers</i> that publish content; the gate decides admission.
 *
 * <p><b>Phase 2 — firing discipline (BRAIN-ROADMAP §D Phase 2).</b> This phase intentionally CHANGES
 * behaviour: each adapter's {@code fires()} is now a <i>genuine precondition</i> (Jagat/Sambandh/arc/Prerna
 * fire only on a non-casual turn that actually has ambient content; Hetu only on a causal question; Antara
 * only once a knowledge profile exists; Sankalp only on a live thread; Smriti only on an episodic question;
 * Atma only on a self-question), and each {@code relevance()} is a graded 0..1 of <i>how much it matters now</i>
 * (P5; Part 15 — one priority map, relevance gates salience). A faculty with no precondition is SILENT
 * ({@code fired=false}), not empty-injecting; a faculty that fires but scores low is SUPPRESSED at the gate
 * (not admitted) — the loud-but-irrelevant world line no longer hijacks a factual turn (Part 19, the
 * notification/keyword-hijack fix). The gate ({@link Dwar#admit(Dwar.TurnContext, java.util.List, int, double)})
 * sorts by priority, applies a threshold, and budgets the turn; this file supplies the signals it ranks.
 *
 * <p>The 10 adapters are listed in <b>top-to-bottom prompt order</b> (the order admitted fragments are
 * concatenated), which preserves the adjacency/separators the old successive prepends produced for the items
 * that survive the gate.
 */
final class Enrich {

    private Enrich() {}

    /** BRAIN-AUDIT #8 — the validity window for idle foresight: past this, the gate withholds a prepared thought as
     *  stale (the world has moved on since it was formed). Env-configurable + reversible; default 6 h. §B.1/Part 05. */
    private static final long FORESIGHT_HZ = Env.l("VYOM_FORESIGHT_HZ", 6L * 60 * 60 * 1000);
    /** Phase 12: a heard-tone percept older than this is withheld at the gate (a tone colours only the turn that
     *  closely follows it — matching Karna's own FRESH_MS intent, now enforced by the gate). Env-tunable. */
    private static final long KARNA_HZ = Env.l("VYOM_KARNA_HZ", 15_000L);
    /** Phase 12: a visual percept older than this is withheld at the gate and re-captured (a frame goes stale). */
    private static final long NETRA_HZ = Env.l("VYOM_NETRA_HZ", 60_000L);

    /**
     * Build the standard ordered enrichment list for a turn, wired to the turn's faculties (any may be null -
     * then that adapter simply never fires, matching the old null-guards). The static singletons it reads
     * ({@link Jagat#I}, {@link Sankalp#I}, {@link Sambandh#I}, {@link Chetana#I}) are the same ones the old code
     * reached into. Order = the final top-to-bottom order of the prompt context block.
     */
    static List<Dwar.Enrichment> standard(Timeline timeline, Smriti smriti, Antara antara,
                                          Antahkarana antahkarana, Prerna prerna, Atma atma) {
        List<Dwar.Enrichment> es = new ArrayList<>();

        // 1. Antahkarana (forethought): prior idle thinking on this. Fires on a non-casual turn; relevance is now
        //    QUESTION-AWARE (BRAIN-AUDIT #6): high only when its idle thinking actually bears on THIS question,
        //    the floor otherwise — so a keyword-pumped salience can no longer admit stale forethought about some
        //    other topic (Part 15 §11 L96 "relevance gates salience"). Cheap lexical probe (no embedding); the
        //    full preparedThought lookup stays lazy in contribute. The contribution carries the REAL age it was
        //    FORMED (BRAIN-AUDIT #8), and declares a validity window (FORESIGHT_HZ), so the gate withholds a
        //    thought that has gone stale as the world moved on (§B.1 / Part 05 — the relay drops stale data).
        es.add(Dwar.enrichment("antahkarana",
            t -> !t.grounded && !t.casual && antahkarana != null,
            t -> antahkarana.gateRelevance(t.question, 0.05, 0.55),
            t -> {
                Fresh<String> prior = antahkarana.preparedThoughtFresh(t.question);
                if (!prior.present()) return Fresh.<String>none("antahkarana");
                String line = "(You already turned this over while idle — your earlier thinking:\n" + prior.value() + ")\n";
                return new Fresh<>(line, prior.tSensed(), System.currentTimeMillis(), "antahkarana", 0.9);
            },
            FORESIGHT_HZ));

        // 2. Sambandh (relationship graph): connected files/people/topics. Relevance is QUESTION-AWARE
        //    (BRAIN-AUDIT #6): it rises only when the graph has a node this question actually names (the same
        //    cheap lexical match forPrompt uses to decide its content), the floor otherwise — so an ambient link
        //    can no longer ride a pumped salience into an unrelated turn (Part 15 §11 L96).
        es.add(Dwar.enrichment("sambandh",
            t -> !t.grounded && !t.casual,
            t -> Sambandh.I.forPrompt(t.question).isBlank() ? 0.05 : 0.45,
            t -> { String linked = Sambandh.I.forPrompt(t.question);
                   return frag(linked.isBlank() ? "" : linked + "\n", "sambandh"); }));

        // 3. Sankalp (intent gravity): the active thread. PRECONDITION (Phase 2 acceptance #1): fires ONLY on a
        //    LIVE thread — no thread → silent, not empty-injecting. Relevant when it fires (the turn is about
        //    the thing you're working on), so 0.70.
        es.add(Dwar.enrichment("sankalp",
            t -> !t.grounded && !t.casual && !Sankalp.I.focus().isEmpty(),
            t -> 0.70,
            t -> { String intent = Sankalp.I.forPrompt();
                   return frag(intent.isBlank() ? "" : intent + "\n", "sankalp"); }));

        // 4. Jagat (world state): the live ambient world line — a genuine DRIVER with content on every
        //    non-casual turn (Part 05 driver/modulator split), so it FIRES ambient. RELEVANCE is what gates it
        //    (P5 "relevance gates salience"; Part 15 — a salient-but-irrelevant item is actively suppressed):
        //    1.00 on a SITUATIONAL question (the here-and-now genuinely shapes the answer), 0.0 on an ordinary
        //    factual lookup (the clock/battery have no bearing on "capital of France"). So on a factual turn the
        //    world line is SUPPRESSED at the gate — salience-independently (priority = salience × 0 = 0) — which
        //    is the canonical loud-but-irrelevant → suppressed case (the notification/keyword-hijack fix, Part
        //    19 / Phase 2 acceptance #1 & #2), and admitted with fresh data on "what should I do now?".
        es.add(Dwar.enrichment("jagat",
            t -> !t.grounded && !t.casual,
            t -> Jagat.isSituationalQuestion(t.question) ? 1.00 : 0.00,
            t -> {
                String world = Jagat.I.gatedLine(t.question);
                if (world.isBlank()) return Fresh.<String>none("jagat");
                Fresh<String> bat = Jagat.I.lastGateBattery();   // let the trace carry the bug field's age/source
                long tSensed = (bat != null && bat.present()) ? bat.tSensed() : System.currentTimeMillis();
                String src   = (bat != null && bat.present()) ? bat.source()  : "jagat";
                return new Fresh<>(world + "\n", tSensed, System.currentTimeMillis(), src, 0.9);
            }));

        // 4b. Karna (कर्ण — hearing / prosody): Phase 12 perception into the gate. A non-neutral tone HEARD in the
        //     user's last utterance is a real EXTEROCEPTIVE percept — published with its CAPTURE time so the gate ages
        //     it on the ONE Freshness Contract: a tone heard within KARNA_HZ is admitted (carrying its age, never
        //     asserted as "now"), an older one is WITHHELD at the gate (disposition "stale"). Silent on a text turn
        //     (NEUTRAL). A salient tone (STRESSED/EXCITED) scores higher relevance. Brain basis: auditory cortex /
        //     the "what" (recognition) stream, Part 13; salience-weighted so Part 19's reorient can act on it.
        es.add(Dwar.enrichment("karna",
            t -> !t.casual && Karna.lastHeardTone() != Karna.Tone.NEUTRAL && Karna.lastHeardAt() > 0,
            t -> karnaRelevance(Karna.lastHeardTone()),
            t -> {
                Karna.Tone tone = Karna.lastHeardTone();
                long at = Karna.lastHeardAt();
                if (tone == Karna.Tone.NEUTRAL || at <= 0) return Fresh.<String>none("karna");
                return new Fresh<>("(Heard tone: " + tone.name().toLowerCase() + ")\n", at, System.currentTimeMillis(), "karna", 0.85);
            },
            KARNA_HZ));

        // 4c. Netra (नेत्र — vision): Phase 12. The last visual percept (recognition "what", Part 13 ventral stream)
        //     published through Dwar with its CAPTURE time so the gate ages it (NETRA_HZ). QUESTION-AWARE relevance
        //     (Part 15 §11 "relevance gates salience", like Antahkarana/Antara): 0.80 only when THIS turn refers to
        //     vision/the screen, a sub-threshold FLOOR (0.05 → priority = s×r < the 0.08 admit line at ANY salience)
        //     otherwise — so a recent screenshot never leaks into an unrelated turn. A frame older than NETRA_HZ is
        //     WITHHELD at the gate (stale) and re-captured, never asserted as "now".
        es.add(Dwar.enrichment("netra",
            t -> !t.casual && Netra.lastSeen() != null && Netra.lastSeenAt() > 0,
            t -> refersToVision(t.question) ? 0.80 : 0.05,
            t -> {
                String seen = Netra.lastSeen();
                long at = Netra.lastSeenAt();
                if (seen == null || seen.isBlank() || at <= 0) return Fresh.<String>none("netra");
                String oneLine = seen.replaceAll("\\s+", " ").strip();
                if (oneLine.length() > 160) oneLine = oneLine.substring(0, 160) + "…";
                return new Fresh<>("(Saw: " + oneLine + ")\n", at, System.currentTimeMillis(), "netra", 0.85);
            },
            NETRA_HZ));

        // 5. Antara (theory of mind): pitch depth to what Yash knows. PRECONDITION (Phase 2 acceptance #1):
        //    fires ONLY once a knowledge profile exists — no profile → silent, not empty-injecting (Part 15,
        //    the dedicated user-model). Relevance moderate (0.50) when it fires.
        es.add(Dwar.enrichment("antara",
            t -> !t.grounded && !t.casual && antara != null && antara.hasProfile(),
            t -> 0.50,
            t -> { String depth = antara.read(t.question);
                   return frag(depth.isBlank() ? "" : "(What Yash knows: " + depth + ")\n", "antara"); }));

        // 6. Chetana.arc (global workspace): a sustained arc across turns. The arc text is a generic STANCE cue
        //    ("hold the thread", "acknowledge how it's going") — not keyed to the question's words — so lexical
        //    overlap is the wrong gate (it would silence a genuine arc, §E.4 over-gating). Its honest relevance is
        //    CONTENT-PRESENCE (BRAIN-AUDIT #6): arc() self-gates, returning non-blank ONLY when a real sustained
        //    pattern exists (≥3 turns, ≥2 negative or ≥2 hard), so a present arc genuinely matters and an absent
        //    one scores the floor — a constant relevance is no longer what decides, and "important:" alone (no real
        //    pattern → blank arc) can no longer admit it. The present-value 0.30 keeps production admission
        //    unchanged; only the no-content relevance (was a dishonest constant 0.30) drops to the floor.
        es.add(Dwar.enrichment("arc",
            t -> !t.grounded && !t.casual,
            t -> Chetana.I.arc().isBlank() ? 0.05 : 0.30,
            t -> { String arc = Chetana.I.arc();
                   return frag(arc.isBlank() ? "" : "(Where this conversation has been: " + arc + ")\n", "chetana"); }));

        // 7. Prerna (his own affective state): colour the voice by momentum. His mood is never ABOUT the question,
        //    so lexical overlap is the wrong gate; its relevance is instead "how pronounced the state is right now"
        //    — a genuine per-turn measure (BRAIN-AUDIT #6), the magnitude of momentum banded low. A flat mood scores
        //    the floor (suppressed even when salience is pumped); only a strong mood is worth colouring the voice.
        es.add(Dwar.enrichment("prerna",
            t -> !t.grounded && !t.casual && prerna != null,
            t -> 0.05 + 0.35 * Math.min(1.0, Math.abs(prerna.momentum())),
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
    /** a salient heard tone (STRESSED/EXCITED) is more relevant to the turn than a steady one (CALM/TIRED). */
    private static double karnaRelevance(Karna.Tone t) {
        return (t == Karna.Tone.STRESSED || t == Karna.Tone.EXCITED) ? 0.85 : 0.55;
    }

    /** does this turn actually refer to vision / the screen / what was just seen? (gates the Netra percept). */
    private static boolean refersToVision(String q) {
        if (q == null || q.isBlank()) return false;
        String s = " " + q.toLowerCase() + " ";
        return s.contains(" see ") || s.contains(" seen ") || s.contains(" saw ") || s.contains(" screen")
            || s.contains(" image") || s.contains(" picture") || s.contains(" photo") || s.contains(" look")
            || s.contains(" visible") || s.contains(" display") || s.contains(" screenshot") || s.contains(" on-screen")
            || s.contains("what's on") || s.contains("whats on") || s.contains(" shown ");
    }

    private static Fresh<String> frag(String s, String src) {
        return (s == null || s.isBlank()) ? Fresh.<String>none(src) : Fresh.now(s, src, 0.9);
    }
}
