import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class Lessons {

    private static final int MAX = 1000;

    public Lessons() {
        Db.get();
    }

    public synchronized void record(String lesson) {
        if (lesson == null) return;
        String l = lesson.strip().replaceAll("\\s+", " ");
        if (l.isEmpty()) return;
        if (l.length() > 200) l = l.substring(0, 200) + " …";
        
        try (Connection c = Db.get()) {
            try (PreparedStatement rm = c.prepareStatement("DELETE FROM lessons WHERE content = ?")) {
                rm.setString(1, l);
                rm.executeUpdate();
            }
            try (PreparedStatement ins = c.prepareStatement("INSERT INTO lessons (content) VALUES (?)")) {
                ins.setString(1, l);
                ins.executeUpdate();
            }
            
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM lessons")) {
                if (rs.next() && rs.getInt(1) > MAX) {
                    st.execute("DELETE FROM lessons WHERE id IN (SELECT id FROM lessons ORDER BY id ASC LIMIT " + (rs.getInt(1) - MAX) + ")");
                }
            }
        } catch (Exception e) {}
    }

    public synchronized boolean isEmpty() {
        try (Connection c = Db.get();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM lessons")) {
            if (rs.next()) return rs.getInt(1) == 0;
        } catch (Exception e) {}
        return true;
    }

    public String forPrompt() { return forPrompt(null, Integer.MAX_VALUE); }

    public synchronized String forPrompt(String goal, int max) {
        List<String> lessons = new ArrayList<>();
        try (Connection c = Db.get();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT content FROM lessons ORDER BY id ASC")) {
            while (rs.next()) lessons.add(rs.getString(1));
        } catch (Exception e) {}
        
        if (lessons.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nPast failures to avoid:\n");
        int start = Math.max(0, lessons.size() - max);
        for (int i = start; i < lessons.size(); i++) {
            sb.append("- ").append(lessons.get(i)).append("\n");
        }
        return sb.toString();
    }
}
