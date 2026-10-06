/**
 * BRAIN-AUDIT finding #12 (MED) — <b>the planner seat was ungated</b>. {@code AiPlanner.envBlock} injected
 * {@code Jagat.I.forPrompt()} (the live time-of-day / app / online / battery line) into EVERY planning prompt with no
 * relevance check — freshness was honoured there, firing was not. The answer path gates the same world line to 0
 * relevance on a non-situational turn, but the planner reached in ungated.
 *
 * <p><b>Research.</b> Part 15 "relevance gates salience — a salient-but-irrelevant item is suppressed"; §B.2 firing
 * discipline. The here-and-now shapes "what should I do now", not "find the population of Tokyo".
 *
 * <p><b>The fix.</b> The ambient world line is injected only when the goal is SITUATIONAL (the same gate the answer
 * path uses), suppressed on an ordinary tool plan; the DATE anchor stays unconditional (it guards any plan against a
 * stale-year assumption), and freshness is honoured via gatedLine.
 *
 * <p>A DETERMINISTIC INTEGRATION test: the real {@link AiPlanner#envBlock} seam wired to the real {@link Jagat}
 * snapshot + {@link Jagat#isSituationalQuestion} gate, across a situational and a non-situational goal.
 */
public class Audit12PlannerGateTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void a12_planner_world_line_is_gated_by_situational_relevance() {
        Dwar.I.clearChannels();
        long now = System.currentTimeMillis();
        Jagat.I.injectForTest(new Jagat.Snapshot(now, "3:21 PM", "Saturday", "afternoon", "", "47%", Boolean.TRUE));
        try {
            String today = java.time.LocalDate.now().toString();

            // SITUATIONAL goal → the live world line IS injected (the here-and-now bears on the plan).
            String situ = AiPlanner.envBlock("what should i do right now");
            check("a12: a situational plan goal carries the live world line", situ.contains("Right now"));
            check("a12: the date anchor is present on the situational plan too", situ.contains(today));

            // NON-situational tool plan → the ambient world line is SUPPRESSED (firing discipline), date anchor kept.
            String plain = AiPlanner.envBlock("find the population of tokyo and write it to a file");
            check("a12 AFTER: an ordinary tool plan does NOT carry the ungated world line (suppressed)",
                    !plain.contains("Right now") && !plain.contains("battery") && !plain.contains("47%"));
            check("a12: the date anchor is STILL present on the ordinary plan (unconditional)", plain.contains(today));

            check("a12: the gate genuinely separates the two (situational injects what the plain plan suppresses)",
                    situ.contains("Right now") && !plain.contains("Right now"));
        } finally {
            Jagat.I.injectForTest(null);
            Dwar.I.clearChannels();
        }
    }
}
