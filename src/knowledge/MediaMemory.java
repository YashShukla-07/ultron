import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * MediaMemory - Vyom's MULTIMODAL memory: it remembers the images (and, when wired, audio) it has seen, so
 * "that diagram you showed me yesterday" can be recalled later by MEANING and the original file brought back.
 *
 * Vyom is a text learner (see {@link Memory} / {@link Embeddings}): it has no pixel or waveform embeddings on
 * this box. So a media memory stores the ORIGINAL file PLUS its text UNDERSTANDING - a Vision description and
 * any OCR'd words for an image, a transcript for audio - and it is that understanding that gets embedded and
 * searched. Recall rides the same {@link SemanticIndex} as {@link Memory} and degrades to a lexical
 * ({@link Relevance}) match when no embed model is present, so it never hard-depends on embeddings.
 *
 * The file itself is copied into {@code <workspace>/media/} keyed by a stable id, so recall can hand back a
 * real path the app can re-open (image.look / photo.show) even if the original was a transient screenshot.
 */
public final class MediaMemory {

    private final SemanticIndex semantic;
    private final Path store;                 // where copies of the media files live
    private static final int MAX = 500;       // cap the store; oldest evicted first (files too)

    public MediaMemory() { this(Paths.get(AppDirs.workspace(), "media")); }

    /** test seam: back the file store (and its vector cache) with an explicit dir. */
    MediaMemory(Path store) {
        this.store = store;
        this.semantic = new SemanticIndex(store.resolveSibling("mediavec.txt"));
        try { Files.createDirectories(store); } catch (Exception ignored) {}
        Db.get();   // ensure the schema (media table) exists
    }

    /** One remembered piece of media. {@code path} is the stored copy; {@code source} the original location. */
    public record Item(String id, String kind, String path, String source, long ts,
                       String caption, String understanding) {
        /** the text that gets embedded / searched for recall. */
        public String recallText() {
            StringBuilder b = new StringBuilder();
            if (caption != null && !caption.isBlank()) b.append(caption).append(". ");
            if (understanding != null) b.append(understanding);
            return b.toString().strip();
        }
        /** a one-line reference for prompts / tool output: when, what, and the file to re-open. */
        public String line() {
            String when = java.time.Instant.ofEpochMilli(ts)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().toString().replace('T', ' ');
            String label = (caption != null && !caption.isBlank()) ? caption.strip() : shorten(understanding, 140);
            return "[" + kind + " " + when + "] " + label + "  (file: " + path + ")";
        }
    }

    /**
     * Remember a piece of media: copy the file into the store and record its text understanding. Deduped by
     * (source + understanding) so re-showing the same image updates rather than piling up. Returns the id, or
     * null if there was nothing worth storing (blank understanding and no readable file).
     */
    public synchronized String remember(String kind, String srcPath, String understanding, String caption) {
        try {
            String u = understanding == null ? "" : understanding.strip();
            String cap = caption == null ? "" : caption.strip();
            String src = srcPath == null ? "" : srcPath.strip();
            if (u.isEmpty() && cap.isEmpty()) return null;   // nothing searchable -> not worth a memory

            String id = idFor(src + "\u0000" + u);
            String storedPath = src;
            try {   // copy the original into the store so recall can re-open it later
                Path from = Paths.get(src.startsWith("~") ? System.getProperty("user.home") + src.substring(1) : src);
                if (Files.exists(from)) {
                    String ext = ext(from.getFileName().toString());
                    Path dst = store.resolve(id + (ext.isEmpty() ? "" : "." + ext));
                    Files.copy(from, dst, StandardCopyOption.REPLACE_EXISTING);
                    storedPath = dst.toString();
                }
            } catch (Exception ignored) { /* keep the record even if the copy fails */ }

            try (Connection c = Db.get();
                 PreparedStatement ins = c.prepareStatement(
                     "INSERT OR REPLACE INTO media (id, kind, path, source, ts, caption, understanding) "
                   + "VALUES (?,?,?,?,?,?,?)")) {
                ins.setString(1, id);
                ins.setString(2, kind == null || kind.isBlank() ? "image" : kind.strip());
                ins.setString(3, storedPath);
                ins.setString(4, src);
                ins.setLong(5, System.currentTimeMillis());
                ins.setString(6, cap);
                ins.setString(7, u);
                ins.executeUpdate();
            }
            enforceMax();
            return id;
        } catch (Exception e) {
            System.err.println("media remember failed: " + e.getMessage());
            return null;
        }
    }

    /** Recall the past media most relevant to a query (semantic when embeddings are up, else lexical; a blank
     *  query returns the most recent). Never throws; returns an empty list on any trouble. */
    public synchronized List<Item> recall(String query, int k) {
        List<Item> all = all();
        if (all.isEmpty() || k <= 0) return new ArrayList<>();
        if (query == null || query.isBlank())
            return new ArrayList<>(all.subList(0, Math.min(k, all.size())));

        // Map the searchable text back to its item, then rank.
        Map<String, Item> byText = new LinkedHashMap<>();
        List<String> texts = new ArrayList<>();
        for (Item it : all) {
            String t = it.recallText();
            if (!t.isBlank() && !byText.containsKey(t)) { byText.put(t, it); texts.add(t); }
        }
        if (texts.isEmpty()) return new ArrayList<>();

        List<String> top = semantic.topK(query, texts, k);   // meaning-based
        List<Item> out = new ArrayList<>();
        if (top != null) {
            for (String t : top) { Item it = byText.get(t); if (it != null) out.add(it); }
            return out;
        }
        // Lexical fallback: keyword overlap, most-recent as tie-break (all is already newest-first).
        java.util.Set<String> q = Relevance.tokens(query);
        List<Item> ranked = new ArrayList<>(all);
        ranked.sort((a, b) -> Integer.compare(Relevance.score(b.recallText(), q), Relevance.score(a.recallText(), q)));
        for (Item it : ranked) {
            if (out.size() >= k) break;
            if (Relevance.score(it.recallText(), q) > 0) out.add(it);
        }
        if (out.isEmpty()) out.addAll(all.subList(0, Math.min(k, all.size())));   // nothing matched -> recent
        return out;
    }

    /** Every remembered item, newest first. */
    public synchronized List<Item> all() {
        List<Item> out = new ArrayList<>();
        try (Connection c = Db.get();
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                 "SELECT id, kind, path, source, ts, caption, understanding FROM media ORDER BY ts DESC")) {
            while (rs.next()) {
                out.add(new Item(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                                 rs.getLong(5), rs.getString(6), rs.getString(7)));
            }
        } catch (Exception e) {
            System.err.println("media all() failed: " + e.getMessage());
        }
        return out;
    }

    /** Forget one remembered item (and delete its stored file). Returns true if a row was removed. */
    public synchronized boolean forget(String id) {
        if (id == null || id.isBlank()) return false;
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement("SELECT path FROM media WHERE id = ?")) {
                ps.setString(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) try { Files.deleteIfExists(Paths.get(rs.getString(1))); } catch (Exception ignored) {}
                }
            }
            try (PreparedStatement rm = c.prepareStatement("DELETE FROM media WHERE id = ?")) {
                rm.setString(1, id);
                return rm.executeUpdate() > 0;
            }
        } catch (Exception e) {
            System.err.println("media forget failed: " + e.getMessage());
            return false;
        }
    }

    public synchronized int count() {
        try (Connection c = Db.get(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM media")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (Exception e) { return 0; }
    }

    /** A short prompt block of the media most relevant to the goal, for the answerer to weave in. */
    public synchronized String forPrompt(String goal, int k) {
        List<Item> hits = recall(goal, k);
        if (hits.isEmpty()) return "";
        StringBuilder b = new StringBuilder("Things you've seen before that may be relevant:\n");
        for (Item it : hits) b.append("- ").append(it.line()).append("\n");
        return b.toString();
    }

    // ---- internals ----

    private void enforceMax() {
        try (Connection c = Db.get()) {
            int n = count();
            if (n <= MAX) return;
            int drop = n - MAX;
            List<String> ids = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, path FROM media ORDER BY ts ASC LIMIT ?")) {
                ps.setInt(1, drop);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        ids.add(rs.getString(1));
                        try { Files.deleteIfExists(Paths.get(rs.getString(2))); } catch (Exception ignored) {}
                    }
                }
            }
            for (String id : ids) {
                try (PreparedStatement rm = c.prepareStatement("DELETE FROM media WHERE id = ?")) {
                    rm.setString(1, id); rm.executeUpdate();
                }
            }
        } catch (Exception e) {
            System.err.println("media enforceMax failed: " + e.getMessage());
        }
    }

    private static String idFor(String key) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
            byte[] h = md.digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) sb.append(String.format("%02x", h[i]));   // 16 hex chars is plenty
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(key.hashCode());
        }
    }

    private static String ext(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        String e = name.substring(dot + 1).toLowerCase();
        return e.matches("[a-z0-9]{1,5}") ? e : "";
    }

    private static String shorten(String s, int max) {
        if (s == null) return "";
        s = s.strip().replaceAll("\\s+", " ");
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
