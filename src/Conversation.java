import java.util.ArrayDeque;
import java.util.Deque;

public class Conversation {

    private static final int MAX_TURNS = 15;
    private final Deque<String> turns = new ArrayDeque<>();

    public void add(String userGoal, String outcome) {
        String o = outcome == null ? "" : outcome.strip();
        if (o.length() > 200) o = o.substring(0, 200) + "...";
        turns.addLast("You: " + userGoal + "\nVyom did: " + o);
        while (turns.size() > MAX_TURNS) turns.removeFirst();
    }

    public boolean isEmpty() { return turns.isEmpty(); }

    public void clear() { turns.clear(); }

    public String forPrompt() {
        if (turns.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nRecent conversation (use it to resolve words like 'it', 'that', 'the file'):\n");
        for (String t : turns) sb.append(t).append("\n");
        return sb.toString();
    }
}