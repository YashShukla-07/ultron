import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.nio.file.Paths;

public class Memory {

    private final SemanticIndex semantic;   // meaning-based recall when an embed model is present; else lexical

    public Memory() {
        this.semantic = new SemanticIndex(Paths.get(AppDirs.workspace(), "memvec.txt"));
        // Initialization of DB table is done in Db.get()
        Db.get();
    }

    private static final int MAX = 2000;

    public synchronized void remember(String fact) {
        if (fact == null) return;
        String f = fact.strip();
        if (f.isEmpty()) return;
        
        try (Connection c = Db.get()) {
            // Dedup: remove existing, then insert at the end
            try (PreparedStatement rm = c.prepareStatement("DELETE FROM memory WHERE fact = ?")) {
                rm.setString(1, f);
                rm.executeUpdate();
            }
            try (PreparedStatement ins = c.prepareStatement("INSERT INTO memory (fact) VALUES (?)")) {
                ins.setString(1, f);
                ins.executeUpdate();
            }
            
            // Enforce MAX limit
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM memory")) {
                if (rs.next() && rs.getInt(1) > MAX) {
                    st.execute("DELETE FROM memory WHERE id IN (SELECT id FROM memory ORDER BY id ASC LIMIT " + (rs.getInt(1) - MAX) + ")");
                }
            }
        } catch (Exception e) {
            System.err.println("memory remember failed: " + e.getMessage());
        }
    }

    public synchronized boolean forget(int index) {
        // index is 1-based based on the output of all()
        List<Integer> ids = new ArrayList<>();
        try (Connection c = Db.get();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT id FROM memory ORDER BY id ASC")) {
            while (rs.next()) {
                ids.add(rs.getInt(1));
            }
        } catch (Exception e) {
            return false;
        }
        
        if (index < 1 || index > ids.size()) return false;
        int targetId = ids.get(index - 1);
        
        try (Connection c = Db.get();
             PreparedStatement rm = c.prepareStatement("DELETE FROM memory WHERE id = ?")) {
            rm.setInt(1, targetId);
            rm.executeUpdate();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public synchronized List<String> all() {
        List<String> facts = new ArrayList<>();
        try (Connection c = Db.get();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT fact FROM memory ORDER BY id ASC")) {
            while (rs.next()) facts.add(rs.getString(1));
        } catch (Exception e) {}
        return facts;
    }

    public synchronized boolean isEmpty() {
        try (Connection c = Db.get();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM memory")) {
            if (rs.next()) return rs.getInt(1) == 0;
        } catch (Exception e) {}
        return true;
    }

    public synchronized List<String> snapshot() {
        return all();
    }

    public synchronized void replaceAll(List<String> newFacts) {
        if (newFacts == null) return;
        try (Connection c = Db.get()) {
            try (Statement st = c.createStatement()) {
                st.execute("DELETE FROM memory");
            }
            try (PreparedStatement ins = c.prepareStatement("INSERT INTO memory (fact) VALUES (?)")) {
                int count = 0;
                for (String f : newFacts) {
                    if (f == null) continue;
                    String s = f.strip();
                    if (s.isEmpty()) continue;
                    ins.setString(1, s);
                    ins.executeUpdate();
                    count++;
                }
                
                if (count > MAX) {
                    try (Statement st = c.createStatement()) {
                        st.execute("DELETE FROM memory WHERE id IN (SELECT id FROM memory ORDER BY id ASC LIMIT " + (count - MAX) + ")");
                    }
                }
            }
        } catch (Exception e) {
            System.err.println("memory replaceAll failed: " + e.getMessage());
        }
    }

    public String forPrompt() { return forPrompt(null, Integer.MAX_VALUE); }

    public synchronized String forPrompt(String goal, int k) {
        List<String> facts = all();
        if (facts.isEmpty()) return "";
        java.util.List<String> picked = relevant(goal, facts, k);
        if (picked.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nKnown facts about the user and their setup:\n");
        for (String f : picked) sb.append("- ").append(f).append("\n");
        return sb.toString();
    }

    private java.util.List<String> relevant(String goal, List<String> facts, int k) {
        if (goal == null || goal.isBlank() || facts.size() <= k) return new java.util.ArrayList<>(facts);
        java.util.List<String> sem = semantic.topK(goal, new java.util.ArrayList<>(facts), k);
        if (sem != null) return sem;
        java.util.Set<String> q = Relevance.tokens(goal);
        java.util.List<String> sorted = new java.util.ArrayList<>(facts);
        sorted.sort((a, b) -> Integer.compare(Relevance.score(b, q), Relevance.score(a, q)));
        if (Relevance.score(sorted.get(0), q) == 0)
            return new java.util.ArrayList<>(facts.subList(Math.max(0, facts.size() - k), facts.size()));
        return new java.util.ArrayList<>(sorted.subList(0, k));
    }
}
