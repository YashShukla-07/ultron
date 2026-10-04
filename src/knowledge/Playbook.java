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

    // ============================= skill confidence (BRAIN-ROADMAP §D Phase 4) =============================
    //
    // A skill's confidence is an error-driven estimate, NOT a count: it tracks how reliably a tool/chain
    // meets its prediction. Research: Part 06 (basal ganglia automate a skill as it proves reliable) + the
    // cerebellar forward model (Part 07) — learning is driven by the prediction error (Sanchalan), so a skill
    // that keeps surprising us never "ages into" high confidence just by being run often. Each reinforcement
    // moves confidence toward (1 - error) by a fixed rate, so a run of low-error reps climbs toward 1 while a
    // single high-error rep pulls it back down regardless of how many reps preceded it.

    /** the prior confidence for a never-reinforced skill (neither trusted nor distrusted). */
    public static final double PRIOR_CONFIDENCE = 0.5;
    /** how fast confidence moves toward the latest (1 - error) target — the cerebellar learning rate. */
    static final double CONFIDENCE_LR = 0.25;

    /**
     * Fold ONE prediction-error observation into a skill's confidence (Sanchalan's efferent). {@code error} is
     * the graded magnitude in 0..1 (0 = perfectly predicted, 1 = maximal surprise). Confidence is an EMA toward
     * {@code 1 - error}: repeated low-error runs raise it toward 1; a surprising run lowers it. Driven by the
     * error, never by the rep count. Best-effort + synchronized; a DB hiccup is swallowed like the rest.
     */
    public synchronized void reinforce(String skill, double error) {
        if (skill == null || skill.isBlank()) return;
        String s = skill.strip();
        double e = error < 0 ? 0 : (error > 1 ? 1 : error);
        double target = 1.0 - e;
        try {
            double cur = PRIOR_CONFIDENCE; int samples = 0; boolean seen = false;
            try (PreparedStatement q = this.conn.prepareStatement(
                    "SELECT confidence, samples FROM skill_confidence WHERE skill = ?")) {
                q.setString(1, s);
                try (ResultSet rs = q.executeQuery()) {
                    if (rs.next()) { cur = rs.getDouble(1); samples = rs.getInt(2); seen = true; }
                }
            }
            double next = seen ? cur + CONFIDENCE_LR * (target - cur)
                               : PRIOR_CONFIDENCE + CONFIDENCE_LR * (target - PRIOR_CONFIDENCE);
            if (next < 0) next = 0; else if (next > 1) next = 1;
            try (PreparedStatement up = this.conn.prepareStatement(
                    "INSERT INTO skill_confidence (skill, confidence, samples) VALUES (?, ?, 1) " +
                    "ON CONFLICT(skill) DO UPDATE SET confidence = ?, samples = samples + 1")) {
                up.setString(1, s); up.setDouble(2, next); up.setDouble(3, next);
                up.executeUpdate();
            }
        } catch (Exception ignore) {}
    }

    /** a skill's current confidence (0..1), or {@link #PRIOR_CONFIDENCE} when it has never been reinforced. */
    public synchronized double confidence(String skill) {
        if (skill == null || skill.isBlank()) return PRIOR_CONFIDENCE;
        try (PreparedStatement q = this.conn.prepareStatement(
                "SELECT confidence FROM skill_confidence WHERE skill = ?")) {
            q.setString(1, skill.strip());
            try (ResultSet rs = q.executeQuery()) { if (rs.next()) return rs.getDouble(1); }
        } catch (Exception ignore) {}
        return PRIOR_CONFIDENCE;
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
