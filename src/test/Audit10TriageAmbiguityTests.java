/**
 * BRAIN-AUDIT finding #10 (MED) — <b>Phase-3 "ambiguity" was a length test</b>, and
 * {@code Nirnay.escalationThreshold()} (the Bhaav-tuned P3/P5 seam) was read ONLY by tests. {@code decide} escalated
 * EVERY substantial 5-word..400-char ask, so a settled lookup paid a model re-check in front of time-to-first-token:
 * <pre>
 *   what is the capital of France   gist=SIMPLE escalate=true why=ambiguity:false-simple   (driver C)
 *   who wrote the play hamlet       gist=SIMPLE escalate=true why=ambiguity:false-simple
 * </pre>
 *
 * <p><b>Research.</b> P9 "fast gist then recurrent refinement — spend depth only on ambiguous input"; Part 11 ACC
 * "conflict → control"; Part 02 §4 "expected uncertainty" (ACh lowers the bar to re-check a noisy cue).
 *
 * <p><b>The fix.</b> {@code decide} now escalates on a MEASURED ambiguity score (evaluative / choice / deliberative /
 * open-ended markers) compared against the Bhaav-tuned {@code escalationThreshold()} — which it now genuinely
 * CONSUMES. A clearly-unambiguous lookup falls below the bar and skips the re-check; a judgement/choice/design
 * question still escalates; and under ACh (expected uncertainty) the bar drops so even a plain lookup is re-checked.
 *
 * <p>A DETERMINISTIC INTEGRATION test wiring Nirnay + Vivek + Grounding + Dhyaan + Bhaav through the production gate
 * ({@code worthAsking} → {@code decide}), reproducing driver C and proving the threshold is live on the triage path.
 */
public class Audit10TriageAmbiguityTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** worthAsking exactly as AskTool reaches it: the real keyword gist (Vivek) + the real freshness read (Grounding). */
    private static boolean wouldRecheck(String q) {
        return Nirnay.worthAsking(q, Vivek.classify(q), Grounding.needsFresh(q));
    }
    private static Nirnay.Escalation decideReal(String q) {
        return Nirnay.decide(q, Vivek.classify(q), Grounding.needsFresh(q), 0.3);
    }

    public static void a10_escalation_is_ambiguity_driven_not_length() {
        boolean bhaavWas = Bhaav.I.enabled();
        Bhaav.I.setEnabled(true);
        Bhaav.I.reset();   // neutral ACh baseline so escalationThreshold() == 0.15 (deterministic)
        try {
            // ---- driver C, reproduced and fixed: substantial but CLEARLY-SIMPLE lookups no longer escalate. ----
            String[] clear = { "what is the capital of france", "who wrote the play hamlet",
                               "what is the boiling point of water" };
            boolean allClear = true;
            for (String q : clear) {
                if (wouldRecheck(q)) allClear = false;                    // before the fix: every one escalated
                if (!decideReal(q).reason().startsWith("clear")) allClear = false;
            }
            check("a10 AFTER: a substantial but unambiguous lookup no longer escalates (ambiguity < threshold)", allClear);
            check("a10 AFTER: and its triage reason is 'clear', not a false 'ambiguity' label",
                    decideReal("what is the capital of france").reason().equals("clear:simple"));

            // ---- genuinely ambiguous questions STILL escalate (ambiguity-driven, no keyword cue needed). ----
            String[] ambiguous = { "is this the right way to structure my app",
                                   "would it be smarter to split this service into two",
                                   "i can't decide between rewriting it or patching what we have" };
            boolean allEscalate = true;
            for (String q : ambiguous) if (!wouldRecheck(q) || !decideReal(q).reason().startsWith("ambiguity")) allEscalate = false;
            check("a10: genuinely ambiguous (judgement/choice/design) questions still escalate", allEscalate);
            check("a10: the ambiguity score genuinely separates the two classes (clear << ambiguous)",
                    Nirnay.ambiguity("what is the capital of france", Vivek.Level.SIMPLE)
                        < Nirnay.ambiguity("is this the right way to structure my app", Vivek.Level.SIMPLE) - 0.3);

            // ---- escalationThreshold() is genuinely CONSUMED: ACh (expected uncertainty) lowers the bar, so the SAME
            //      plain lookup that is skipped at rest IS re-checked under arousal — proving decide() reads it live. ----
            String probe = "what is the capital of france";
            check("a10: at rest the plain lookup is skipped (escalationThreshold 0.15 > ambiguity 0.10)", !wouldRecheck(probe));
            double thrRest = Nirnay.escalationThreshold();
            for (int i = 0; i < 50; i++) Bhaav.I.set(Bhaav.Signal.error(1.0));   // drive ACh up (surprise → expected uncertainty)
            double thrAroused = Nirnay.escalationThreshold();
            check("a10: ACh lowers the escalation threshold (the seam is Bhaav-tuned)", thrAroused < thrRest - 1e-9);
            check("a10 AFTER: under ACh the SAME plain lookup now escalates — escalationThreshold() is consumed live, not test-only",
                    wouldRecheck(probe));
        } finally {
            Bhaav.I.reset();
            Bhaav.I.setEnabled(bhaavWas);
        }
    }
}
