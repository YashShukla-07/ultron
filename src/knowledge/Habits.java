import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Habits - temporal/recurrence learning. Vyom logs each real goal with a timestamp; {@link #detect} then
 * finds the things the user does REPEATEDLY (same goal, several times, across more than one day) and, when
 * one has a clear time-of-day, notes that too ("usually evening"). Manthan folds detected habits back into
 * Memory during its idle pass, so a habit becomes a durable fact that the planner and proactive hints can
 * use. Deterministic and instant to record - no model call. A rolling window keeps the log bounded.
 */
public class Habits {

    private static final int MAX_EVENTS = 500;
    private static final long DAY_MS = 86_400_000L;

    private final Path file;
    private final Deque<long[]> times = new ArrayDeque<>();   // parallel to goals: [epochMillis]
    private final Deque<String> goals = new ArrayDeque<>();   // normalized goal text

    public Habits() {
        this(Paths.get(AppDirs.workspace(), "habits.txt"));
    }

    /** test seam: back the log with an explicit file so unit tests never touch the real one. */
    Habits(Path file) {
        this.file = file;
        load();
    }

    private static String norm(String goal) {
        return goal == null ? "" : goal.strip().toLowerCase().replaceAll("\\s+", " ");
    }

    // Greetings, acknowledgements and one-word filler aren't habits worth surfacing - "you often say hi" is
    // noise, not initiative. We never log them, so they can never become the recurring thing Iccha leans on.
    private static final java.util.Set<String> TRIVIAL = java.util.Set.of(
        "hi", "hii", "hiii", "hiya", "hey", "heya", "hello", "helo", "yo", "sup", "namaste", "hola", "howdy",
        "no", "nope", "nah", "yes", "yeah", "yep", "yup", "ok", "okay", "kk", "sure", "fine",
        "thanks", "thank you", "thankyou", "thx", "ty", "cool", "nice", "great", "good", "awesome", "perfect",
        "lol", "haha", "hmm", "hm", "oh", "ah", "ohk", "bye", "goodbye", "stop", "wait", "hush", "test");

    /** true for greetings / acknowledgements / one-word filler that should never be treated as a habit. */
    static boolean trivial(String goal) {
        String g = norm(goal).replaceAll("[!.?,]+$", "").strip();
        return g.isEmpty() || g.length() <= 2 || TRIVIAL.contains(g);
    }

    /** log a goal that just ran (uses the current time). */
    public void record(String goal) { record(goal, System.currentTimeMillis()); }

    /** log a goal at a specific time (deterministic; used by tests). */
    public synchronized void record(String goal, long epochMillis) {
        String g = norm(goal);
        if (g.isEmpty() || g.length() > 160 || trivial(g)) return;
        // one-off, path-specific requests are not habits: an attachment-augmented goal ("open the attached
        // file … attached file: - /Users/…/x.png") or any goal carrying a filesystem path would otherwise be
        // logged and later offered back verbatim (path and all) as "you often …" - noise, and a privacy leak.
        if (g.contains("attached file") || g.contains("/")) return;
        goals.addLast(g);
        times.addLast(new long[]{epochMillis});
        while (goals.size() > MAX_EVENTS) { goals.removeFirst(); times.removeFirst(); }
        save();
    }

    /**
     * The user's habits: goals seen at least {@code minCount} times across at least {@code minDays} distinct
     * days, most-frequent first, phrased as durable third-person facts ("User often <goal> (usually evening)").
     */
    public synchronized List<String> detect(int minCount, int minDays) {
        Map<String, List<Long>> byGoal = new LinkedHashMap<>();
        var git = goals.iterator();
        var tit = times.iterator();
        while (git.hasNext() && tit.hasNext()) {
            byGoal.computeIfAbsent(git.next(), k -> new ArrayList<>()).add(tit.next()[0]);
        }
        List<String> out = new ArrayList<>();
        List<Map.Entry<String, List<Long>>> entries = new ArrayList<>(byGoal.entrySet());
        entries.sort((a, b) -> Integer.compare(b.getValue().size(), a.getValue().size()));
        for (var e : entries) {
            List<Long> ts = e.getValue();
            if (ts.size() < minCount) continue;
            long distinctDays = ts.stream().map(t -> t / DAY_MS).distinct().count();
            if (distinctDays < minDays) continue;
            String when = dominantTimeOfDay(ts);
            String line = "User often " + e.getKey() + " (" + ts.size() + "x"
                    + (when == null ? "" : ", usually " + when) + ")";
            out.add(line);
        }
        return out;
    }

    /** the time-of-day bucket that more than half the events fall in, or null if none dominates. */
    private static String dominantTimeOfDay(List<Long> ts) {
        int[] buckets = new int[4];   // 0 morning, 1 afternoon, 2 evening, 3 night
        for (long t : ts) buckets[bucket(t)]++;
        int best = 0;
        for (int i = 1; i < 4; i++) if (buckets[i] > buckets[best]) best = i;
        if (buckets[best] * 2 <= ts.size()) return null;   // no clear majority
        return new String[]{"morning", "afternoon", "evening", "night"}[best];
    }

    private static int bucket(long epochMillis) {
        java.time.LocalTime lt = java.time.Instant.ofEpochMilli(epochMillis)
                .atZone(java.time.ZoneId.systemDefault()).toLocalTime();
        int h = lt.getHour();
        if (h >= 5 && h < 12) return 0;    // morning
        if (h >= 12 && h < 17) return 1;   // afternoon
        if (h >= 17 && h < 22) return 2;   // evening
        return 3;                          // night
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            for (String line : Files.readAllLines(file)) {
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                try {
                    long t = Long.parseLong(line.substring(0, tab).strip());
                    String g = line.substring(tab + 1).strip();
                    if (g.isEmpty()) continue;
                    times.addLast(new long[]{t});
                    goals.addLast(g);
                } catch (NumberFormatException ignored) {}
            }
            while (goals.size() > MAX_EVENTS) { goals.removeFirst(); times.removeFirst(); }
        } catch (IOException e) {
            System.out.println("  habits load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            var git = goals.iterator();
            var tit = times.iterator();
            while (git.hasNext() && tit.hasNext())
                sb.append(tit.next()[0]).append("\t").append(git.next()).append("\n");
            AppDirs.writeAtomic(file, sb.toString());
        } catch (IOException e) {
            System.out.println("  habits save failed: " + e.getMessage());
        }
    }
}
