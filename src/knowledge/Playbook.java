import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class Playbook {

    private static final int MAX = 1000;
    private final Connection conn;

    public Playbook() {
        this.conn = Db.get();
    }

    Playbook(Path file) {
        this.conn = Db.open(file);
    }

    public synchronized void record(String goal, List<Step> plan) {
        if (goal == null || plan == null || plan.isEmpty()) return;
        StringBuilder chain = new StringBuilder();
        for (int i = 0; i < plan.size(); i++)
            chain.append(i == 0 ? "" : " -> ").append(plan.get(i).tool());
        
        String play = goal.strip() + " => " + chain.toString();
        record(play);
    }

    public synchronized void record(String play) {
        if (play == null) return;
        String p = play.strip().replaceAll("\\s+", " ");
        if (p.isEmpty()) return;
        if (p.length() > 200) p = p.substring(0, 200) + " …";
        
        try {
            try (PreparedStatement rm = this.conn.prepareStatement("DELETE FROM playbook WHERE content = ?")) {
                rm.setString(1, p);
                rm.executeUpdate();
            }
            try (PreparedStatement ins = this.conn.prepareStatement("INSERT INTO playbook (content) VALUES (?)")) {
                ins.setString(1, p);
                ins.executeUpdate();
            }
            
            try (Statement st = this.conn.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM playbook")) {
                if (rs.next() && rs.getInt(1) > MAX) {
                    st.execute("DELETE FROM playbook WHERE id IN (SELECT id FROM playbook ORDER BY id ASC LIMIT " + (rs.getInt(1) - MAX) + ")");
                }
            }
        } catch (Exception e) {}
    }

    public synchronized boolean isEmpty() {
        try (Statement st = this.conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM playbook")) {
            if (rs.next()) return rs.getInt(1) == 0;
        } catch (Exception e) {}
        return true;
    }

    public String forPrompt() { return forPrompt(null, Integer.MAX_VALUE); }

    public synchronized String forPrompt(String goal, int k) {
        List<String> plays = new ArrayList<>();
        try (Statement st = this.conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT content FROM playbook ORDER BY id ASC")) {
            while (rs.next()) plays.add(rs.getString(1));
        } catch (Exception e) {}

        if (plays.isEmpty()) return "";
        java.util.List<String> picked = relevant(goal, plays, k);
        if (picked.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nPlaybook (proven approaches for similar goals):\n");
        for (String p : picked) sb.append("- ").append(p).append("\n");
        return sb.toString();
    }

    private java.util.List<String> relevant(String goal, List<String> plays, int k) {
        if (goal == null || goal.isBlank()) return new java.util.ArrayList<>();
        java.util.Set<String> q = Relevance.tokens(goal);
        java.util.List<String> sorted = new java.util.ArrayList<>(plays);
        sorted.sort((a, b) -> Integer.compare(Relevance.score(b, q), Relevance.score(a, q)));
        if (Relevance.score(sorted.get(0), q) == 0)
            return new java.util.ArrayList<>();
        return sorted.subList(0, Math.min(k, sorted.size()));
    }
}
