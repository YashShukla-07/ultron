import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * QuickActions - the user's one-tap feature buttons. Each is a {label, goal} pair: the label shows on a chip in
 * the HUD, and tapping it submits the goal to Vyom exactly as if it were typed. Answers "there are no specific
 * feature buttons" - and makes them HIS: seeded with sensible defaults on first run, then fully editable (add
 * your own, remove any), persisted so the set holds across restarts.
 *
 * First run (no file yet) shows the built-in defaults in memory. The moment the user edits, the whole set is
 * written to disk - so an absent file means "first run -> defaults" while an empty file means "the user cleared
 * them", and the two are never confused. Parse/format are pure + unit-tested; the store persists atomically.
 */
public final class QuickActions {

    /** one feature button: a short label and the goal it runs. */
    public record Action(String label, String goal) {}

    static final int MAX = 12;   // keep the bar from overflowing the HUD

    private final Path file;
    private final List<Action> actions = new ArrayList<>();

    public QuickActions() { this(Paths.get(AppDirs.workspace(), "quick_actions.tsv")); }

    /** test seam: back the store with an explicit file so unit tests never touch the real one. */
    QuickActions(Path file) { this.file = file; load(); }

    /** the built-in first-run set - each one exercises a real capability, so none is a dead button. */
    static List<Action> defaults() {
        return List.of(
            new Action("Read screen", "read my screen and tell me what's on it"),
            new Action("Today",       "what's on my plate today - reminders, events, anything scheduled"),
            new Action("Clipboard",   "summarize what's on my clipboard"),
            new Action("Golden Eye",  "golden eye"),
            new Action("System",      "how is my system doing - battery, memory, disk"));
    }

    public synchronized List<Action> all() { return new ArrayList<>(actions); }
    public synchronized boolean isFull() { return actions.size() >= MAX; }

    /** add a custom action (label + goal). Trims input, ignores blanks, replaces an existing same-label action
     *  (case-insensitive) rather than duplicating, and caps the total. Returns null on success, else why not. */
    public synchronized String add(String label, String goal) {
        String l = label == null ? "" : label.strip().replace('\t', ' ');
        String g = goal  == null ? "" : goal.strip();
        if (l.isEmpty() || g.isEmpty()) return "both a label and a goal are needed";
        actions.removeIf(a -> a.label().equalsIgnoreCase(l));   // edit-in-place on same label
        if (actions.size() >= MAX) return "that's the most buttons the bar holds (" + MAX + ")";
        actions.add(new Action(l, g));
        save();
        return null;
    }

    /** remove the action with this label (case-insensitive). No-op if absent. */
    public synchronized void remove(String label) {
        if (label == null) return;
        if (actions.removeIf(a -> a.label().equalsIgnoreCase(label.strip()))) save();
    }

    // ---- pure helpers (unit-tested) ----
    /** parse a "label\tgoal" line into an Action, or null if malformed. Pure. */
    static Action parse(String line) {
        if (line == null) return null;
        String s = line.strip();
        if (s.isEmpty()) return null;
        String[] p = s.split("\t", 2);
        if (p.length < 2) return null;
        String l = p[0].strip(), g = p[1].strip();
        return (l.isEmpty() || g.isEmpty()) ? null : new Action(l, g);
    }

    /** format an Action as one persistence line. Pure. */
    static String format(Action a) { return a.label().replace('\t', ' ') + "\t" + a.goal().replace('\t', ' '); }

    // ---- persistence ----
    private void load() {
        if (!Files.exists(file)) { actions.addAll(defaults()); return; }   // absent -> first-run defaults
        try {
            for (String line : Files.readAllLines(file)) {
                Action a = parse(line);
                if (a != null && actions.size() < MAX) actions.add(a);
            }
        } catch (IOException e) {
            System.out.println("  quick-actions load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Action a : actions) sb.append(format(a)).append('\n');
            AppDirs.writeAtomic(file, sb.toString());   // writes even when empty, so "cleared" != "first run"
        } catch (IOException e) {
            System.out.println("  quick-actions save failed: " + e.getMessage());
        }
    }
}
