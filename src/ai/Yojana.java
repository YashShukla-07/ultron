import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Yojana (योजना - "plan, scheme") - the Hierarchical Planner. The base planner is FLAT: one goal becomes one
 * plan of a few steps, capped by the step budget. That's right for a single task, but it caps Vyom's ambition -
 * a large objective ("get the project ready to ship: run the tests, fix what breaks, update the README, then
 * commit") gets crammed into one 6-step plan and stalls.
 *
 * Yojana sits ABOVE the planner: it decomposes a large, multi-part objective into an ORDERED list of
 * self-contained sub-goals, each of which then runs through the normal engine path (plan → runAgentic) as its
 * own mini-task, with earlier results chained forward as context. It is pure orchestration over machinery that
 * already exists - no new execution engine.
 *
 * This file holds the PURE, unit-testable pieces: the conservative gate that decides whether an objective is
 * even worth decomposing (so ordinary goals are untouched), the decomposition prompt, and the parser for the
 * model's reply. The LLM call lives in {@link AiPlanner#decompose} and the orchestration in VyomEngine.
 */
public final class Yojana {

    private Yojana() {}

    /** cues that an objective has multiple distinct parts (worth decomposing), beyond just being complex. */
    private static final Pattern MULTIPART = Pattern.compile(
        "\\b(and then|then |after that|afterwards|after which|once (that|you|it)|next,|finally|"
      + "first,|firstly|secondly|thirdly|lastly|followed by|as well as)\\b"
      + "|\\b\\d[.)]\\s|(?m)^\\s*[-*•]\\s|;\\s");

    /**
     * Conservative gate: is this objective large AND multi-part enough to be worth breaking down? Requires real
     * size (≥ 8 words), a COMPLEX difficulty read, and at least one multi-part cue - so a single-focus complex
     * question ("explain quantum entanglement in depth") is NOT decomposed, but "do X, then Y, then Z" is. A
     * false positive only costs one extra model round-trip (decompose then declines); a miss just runs the flat
     * path as before. Pure + static.
     */
    public static boolean shouldDecompose(String goal) {
        if (goal == null) return false;
        String g = goal.strip();
        if (g.isEmpty()) return false;
        if (g.split("\\s+").length < 8) return false;                        // too small to be a big objective
        if (FastRouter.complexity(g) != FastRouter.Complexity.COMPLEX) return false;
        return MULTIPART.matcher(g.toLowerCase()).find();
    }

    /** the prompt that asks a model to break an objective into ordered, self-contained sub-tasks. Pure. */
    public static String decomposePrompt(String goal) {
        return "Break this objective into an ORDERED list of 2 to 6 concrete, self-contained sub-tasks that, "
             + "carried out in sequence, accomplish it. Each sub-task must stand on its own as a clear "
             + "instruction (no pronouns pointing at other lines). Output ONLY the sub-tasks, one per line, with "
             + "NO numbering and NO commentary. If it is really a single task, output it as ONE line.\n\n"
             + "Objective: " + goal;
    }

    /**
     * Parse a decomposition reply into clean sub-goals: one per line, numbering/bullets/"Step n:" stripped,
     * blanks and junk dropped, each capped in length, at most 6. Pure + static so it's fully unit-testable.
     */
    public static List<String> parseSubGoals(String reply) {
        List<String> out = new ArrayList<>();
        if (reply == null) return out;
        for (String raw : reply.split("\\r?\\n")) {
            String s = raw.strip();
            if (s.isEmpty()) continue;
            s = s.replaceFirst("^\\s*(?:\\d+[.)]|[-*•])\\s*", "").strip();      // "1." / "2)" / "- " / bullet
            s = s.replaceFirst("(?i)^step\\s*\\d+\\s*[:.\\-]?\\s*", "").strip();  // "Step 3:"
            if (s.length() < 3) continue;                                        // junk / a stray fragment
            if (s.length() > 200) s = s.substring(0, 200).strip();
            out.add(s);
            if (out.size() >= 6) break;
        }
        return out;
    }
}
