import java.util.List;

/**
 * Iccha (इच्छा - "will / wish") - Vyom's volition, in the SAFE form Yash chose: not an agent that acts
 * unprompted (that is the dangerous leap - an assistant should not decide on its own to change your files or
 * send things), but one that forms a wish about the useful next step and OFFERS it - "here's what I could do
 * next, want me to?". The initiative is his; the decision stays Yash's. It's the difference between a tool that
 * waits and a mind that leans forward, without ever crossing into acting behind your back.
 *
 * It is the one home for every proactive offer, replacing the scattered next-step hints. Grounded and
 * model-free by design: it only ever offers something concrete that follows from what JUST happened (the last
 * tool result) or from what Yash reliably does (a detected {@link Habits} pattern) - never an invented idea. It
 * returns ONE offer, always phrased as a question, or null when there's nothing worth leaning forward about
 * (which is most turns - restraint is the point). Pure + static and deterministic, so it's fully unit-testable.
 */
public class Iccha {

    /**
     * The next-step Vyom wishes he could take, phrased as an offer - or null when there's nothing grounded to
     * offer. Grounded strictly in the last successful action's result. Pure + static.
     */
    public static String offer(String lastTool, String lastOutput) {
        if (lastTool == null || lastOutput == null || lastOutput.isBlank()) return null;
        switch (lastTool) {
            case "fs.find":
            case "fs.list":
                return lastOutput.contains("/") ? "Want me to open or read one of these, sir?" : null;
            case "image.generate":
                return "Say the word if you want a variation or a different style.";
            case "web.search":
                return "Want me to open any of these or dig into one?";
            case "fs.read":
            case "doc.read":
                return "Want me to summarise this or pull something specific out of it?";
            case "screen.read":
                return "Want me to act on anything I can see there?";
            default:
                return null;
        }
    }

    /**
     * The fuller wish: the grounded next-step offer if there is one, else - when Yash is idle-ended a turn and
     * there's a habit that fits - a gentle offer to do the thing he usually does. Still one offer, still a
     * question, still never acted on. 'habits' is Habits#detect output (may be empty); null-safe.
     */
    public static String offer(String lastTool, String lastOutput, List<String> habits, boolean turnSucceeded) {
        return offer(lastTool, lastOutput, habits, turnSucceeded, null);
    }

    /**
     * As above, but also given the CURRENT user message so a habit is never leaned on at the wrong moment: a
     * bare greeting/acknowledgement ("hello", "ok") gets a plain reply, not a "you often …" offer bolted on.
     * The grounded (last-result) offer is unaffected - it still fires after a real action regardless.
     */
    public static String offer(String lastTool, String lastOutput, List<String> habits,
                               boolean turnSucceeded, String currentGoal) {
        String grounded = offer(lastTool, lastOutput);
        if (grounded != null) return grounded;
        if (!turnSucceeded || habits == null || habits.isEmpty()) return null;
        // Don't lean a habit onto a trivial turn: after "hello"/"ok"/"thanks" a "you often …" offer reads as a
        // non-sequitur (the exact bug where a plain greeting got an offer to open an old screenshot).
        if (currentGoal != null && Habits.trivial(currentGoal)) return null;
        // a single habit-grounded offer: lean on the strongest recurring thing, phrased as a wish, not a claim.
        // Habits.detect returns "User often <goal> (Nx…)" - peel BOTH the "User often " prefix and the "(count)"
        // suffix down to the bare goal, so we say "You often <goal>", never "You often User often <goal>".
        String h = habits.get(0);
        String what = h;
        if (what.regionMatches(true, 0, "User often ", 0, 11)) what = what.substring(11);
        int paren = what.indexOf(" (");
        if (paren >= 0) what = what.substring(0, paren);
        what = what.strip();
        // don't offer to repeat a greeting/acknowledgement/filler - "you often hii, want me to?" is nonsense.
        if (what.isEmpty() || Habits.trivial(what)) return null;
        // never surface a path or an attachment-augmented one-off as a habit (noise + a privacy leak); such a
        // "habit" is not a durable intent, and Habits.record now filters these out at the source anyway.
        if (what.contains("/") || what.contains("attached file")) return null;
        // conscience vet: his own initiative must sit right with who he is - never lean forward into something
        // that cuts against his values (Dharma is the gate on his WILL, exactly as it is on his actions).
        if (Dharma.conflicts(what)) return null;
        return "You often " + what + " - want me to, sir?";
    }
}
