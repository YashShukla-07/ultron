import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Rolling short-term memory of the dialogue: the last {@value #MAX_TURNS} turns
 * (each = what the user asked + what Vyom did/said). Kept small and truncated so
 * it fits comfortably in a prompt. Two renderings:
 *   - forPrompt()    : for the PLANNER, to resolve references ("it", "that file").
 *   - flowContext()  : for the ANSWER model, to keep conversational continuity.
 */
public class Conversation {

    private static final int MAX_TURNS = 20;
    private static final int MAX_OUTCOME = 220;

    private record Turn(String user, String outcome) {}
    private final Deque<Turn> turns = new ArrayDeque<>();

    public synchronized void add(String userGoal, String outcome) {
        String o = outcome == null ? "" : outcome.strip();
        if (o.length() > MAX_OUTCOME) o = o.substring(0, MAX_OUTCOME) + "…";
        turns.addLast(new Turn(userGoal == null ? "" : userGoal.strip(), o));
        while (turns.size() > MAX_TURNS) turns.removeFirst();
    }

    public synchronized boolean isEmpty() { return turns.isEmpty(); }

    public synchronized void clear() { turns.clear(); }

    /** planner view: resolve words like 'it', 'that', 'the file' against recent turns. */
    public synchronized String forPrompt() {
        if (turns.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(
            "\nRecent conversation (use it to resolve words like 'it', 'that', 'the file'):\n");
        for (Turn t : turns) sb.append("You: ").append(t.user())
                               .append("\nVyom did: ").append(t.outcome()).append("\n");
        return sb.toString();
    }

    /** answer-model view: keep continuity and understand the flow of the chat so far. */
    public synchronized String flowContext() {
        if (turns.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(
            "\n\nRecent conversation so far (oldest first) - use it to keep continuity and to "
          + "understand references like 'it', 'that', 'the last one'. Answer the NEW question; "
          + "do not restate this history:\n");
        for (Turn t : turns) sb.append("User: ").append(t.user())
                               .append("\nVyom: ").append(t.outcome()).append("\n");
        return sb.toString();
    }
}
