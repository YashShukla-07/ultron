import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Habits {

    private static final int MAX_EVENTS = 5000;
    private static final long DAY_MS = 86_400_000L;
    private final Connection conn;

    public Habits() {
        this.conn = Db.get();
    }

    Habits(Path file) {
        this.conn = Db.open(file);
    }

    private static String norm(String goal) {
        return goal == null ? "" : goal.strip().toLowerCase().replaceAll("\\s+", " ");
    }

    private static final java.util.Set<String> TRIVIAL = java.util.Set.of(
        "hi", "hii", "hiii", "hiya", "hey", "heya", "hello", "helo", "yo", "sup", "namaste", "hola", "howdy",
        "no", "nope", "nah", "yes", "yeah", "yep", "yup", "ok", "okay", "kk", "sure", "fine",
        "thanks", "thank you", "thankyou", "thx", "ty", "cool", "nice", "great", "good", "awesome", "perfect",
        "lol", "haha", "hmm", "hm", "oh", "ah", "ohk", "bye", "goodbye", "stop", "wait", "hush", "test",
        // farewells + variants/misspellings that slipped through ("byee" got offered back as a habit)
        "byee", "byeee", "byebye", "bye bye", "tata", "ta ta", "cya", "see ya", "see you", "ttyl",
        "gn", "gm", "good night", "goodnight", "good morning", "goodmorning", "good evening", "gud night",
        // common Hinglish small-talk - "kya chal raha hai" is chit-chat, never a task worth offering back
        "kya chal raha hai", "kya ho raha hai", "kya haal hai", "kya hal hai", "kaise ho", "kaise hain",
        "kya kar rahe ho", "kya kar rahe hain", "sab theek", "sab badhiya", "aur batao", "aur kya", "kya scene hai",
        "whats up", "what's up", "wassup", "wasup", "how are you", "how r u", "hru");

    /** Greeting/farewell openers - a phrase that STARTS with one of these and is otherwise small-talk is trivial. */
    private static final java.util.Set<String> GREETINGS = java.util.Set.of(
        "hi", "hii", "hiii", "hiya", "hey", "heyy", "heya", "hello", "helo", "yo", "sup", "namaste", "hola",
        "howdy", "bye", "byee", "byeee", "goodbye", "tata", "cya");

    static boolean trivial(String goal) {
        String g = norm(goal).replaceAll("[!.?,]+$", "").strip();
        if (g.isEmpty() || g.length() <= 2 || TRIVIAL.contains(g)) return true;
        // Greeting-led chit-chat: peel a leading greeting word and re-test the rest, so "hii kya chal raha hai"
        // or "hey whats up" read as small-talk (not a habit to offer), while "hi, help me refactor X" - whose
        // remainder is a real task - does NOT. One peel only, to avoid swallowing a genuine leading word.
        int sp = g.indexOf(' ');
        if (sp > 0 && GREETINGS.contains(g.substring(0, sp))) {
            String rest = g.substring(sp + 1).strip();
            return rest.isEmpty() || rest.length() <= 2 || TRIVIAL.contains(rest);
        }
        return false;
    }

    public void record(String goal) { record(goal, System.currentTimeMillis()); }

    public synchronized void record(String goal, long epochMillis) {
        String g = norm(goal);
        if (g.isEmpty() || g.length() > 160 || trivial(g)) return;
        if (g.contains("attached file") || g.contains("/")) return;
        
        try {
            try (PreparedStatement ins = this.conn.prepareStatement("INSERT INTO habits (goal, epoch_ms) VALUES (?, ?)")) {
                ins.setString(1, g);
                ins.setLong(2, epochMillis);
                ins.executeUpdate();
            }
            
            try (Statement st = this.conn.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM habits")) {
                if (rs.next() && rs.getInt(1) > MAX_EVENTS) {
                    st.execute("DELETE FROM habits WHERE id IN (SELECT id FROM habits ORDER BY id ASC LIMIT " + (rs.getInt(1) - MAX_EVENTS) + ")");
                }
            }
        } catch (Exception e) {}
    }

    public synchronized List<String> detect(int minCount, int minDays) {
        Map<String, List<Long>> byGoal = new LinkedHashMap<>();
        try (Statement st = this.conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT goal, epoch_ms FROM habits ORDER BY id ASC")) {
            while (rs.next()) {
                byGoal.computeIfAbsent(rs.getString("goal"), k -> new ArrayList<>()).add(rs.getLong("epoch_ms"));
            }
        } catch (Exception e) {}
        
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

    private static String dominantTimeOfDay(List<Long> ts) {
        int[] buckets = new int[4];
        for (long t : ts) buckets[bucket(t)]++;
        int best = 0;
        for (int i = 1; i < 4; i++) if (buckets[i] > buckets[best]) best = i;
        if (buckets[best] * 2 <= ts.size()) return null;
        return new String[]{"morning", "afternoon", "evening", "night"}[best];
    }

    private static int bucket(long epochMillis) {
        java.time.LocalTime lt = java.time.Instant.ofEpochMilli(epochMillis)
                .atZone(java.time.ZoneId.systemDefault()).toLocalTime();
        int h = lt.getHour();
        if (h >= 5 && h < 12) return 0;
        if (h >= 12 && h < 17) return 1;
        if (h >= 17 && h < 22) return 2;
        return 3;
    }
}
