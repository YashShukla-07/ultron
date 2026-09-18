import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Smriti (स्मृति - "memory / remembrance") - Vyom's EPISODIC memory: a time-indexed autobiography of what
 * actually happened, when. This is the hippocampal timeline the mind was missing. It is deliberately distinct
 * from the other stores:
 *   - {@link Knowledge} holds durable facts about the WORLD ("water boils at 100C"),
 *   - {@link Memory} holds facts about YASH ("prefers concise answers"),
 *   - Smriti holds EVENTS in time ("2026-09-05 - Yash was debugging the auth flow, frustrated").
 *
 * So Vyom can answer "what were we doing last week?" or "when did I last ask about X?" - not from world
 * knowledge, but from his own lived history. Only NOTABLE moments are recorded (an emotionally-charged or
 * genuinely hard turn), so the timeline stays meaningful rather than a log of every "hi". Each episode is one
 * dated line, persisted atomically under workspace/smriti; retrieval is by recency or relevance. Deterministic.
 */
public class Smriti {

    private static final int MAX_EPISODES = 10000;
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private static final class Episode {
        final long at; final String what;
        Episode(long at, String what) { this.at = at; this.what = what; }
    }

    private final Path dir;
    private final Deque<Episode> episodes = new ArrayDeque<>();

    public Smriti() { this(Paths.get(AppDirs.workspace(), "smriti")); }

    /** test seam: back the timeline with an explicit directory so unit tests never touch the real one. */
    Smriti(Path dir) { this.dir = dir; load(); }

    /** record an event at a given time (deduped against the immediate previous, capped, persisted). */
    public synchronized void record(long at, String what) {
        if (what == null) return;
        String w = what.strip().replaceAll("\\s+", " ");
        if (w.length() < 8) return;
        if (w.length() > 200) w = w.substring(0, 200) + " …";
        if (!episodes.isEmpty() && episodes.peekLast().what.equals(w)) return;   // don't log the same thing twice in a row
        episodes.addLast(new Episode(at, w));
        while (episodes.size() > MAX_EPISODES) episodes.removeFirst();
        forgetStale(at);   // Vismriti: let go of episodes past the horizon (keeping the most-recent floor)
        save();
    }

    /**
     * Vismriti (forgetting): fade episodes older than the decay horizon, but never drop below {@link Vismriti#KEEP_MIN}
     * of the most-recent ones. Episodes are stored oldest-first, so this just peels stale ones off the front and
     * stops at the first that's still within the horizon. Returns how many were forgotten. Caller holds the lock.
     */
    int forgetStale(long now) {
        long cutoff = Vismriti.cutoff(now);
        int forgotten = 0;
        while (episodes.size() > Vismriti.KEEP_MIN) {
            Episode oldest = episodes.peekFirst();
            if (oldest == null || oldest.at >= cutoff) break;   // front is recent enough -> the rest are too
            episodes.removeFirst();
            forgotten++;
        }
        return forgotten;
    }

    /** remember something happening now. */
    public void remember(String what) { record(System.currentTimeMillis(), what); }

    /** the most recent episodes as dated lines, newest last. */
    public synchronized List<String> recent(int n) {
        List<Episode> all = new ArrayList<>(episodes);
        int from = Math.max(0, all.size() - Math.max(0, n));
        List<String> out = new ArrayList<>();
        for (Episode e : all.subList(from, all.size())) out.add(line(e));
        return out;
    }

    /** the episodes most RELEVANT to a query (by word overlap), newest first among ties. Empty if none overlap. */
    public synchronized List<String> recall(String query, int k) {
        if (query == null || query.isBlank() || episodes.isEmpty()) return new ArrayList<>();
        java.util.Set<String> q = Relevance.tokens(query);
        List<Episode> all = new ArrayList<>(episodes);
        all.sort((a, b) -> {
            int s = Integer.compare(Relevance.score(b.what, q), Relevance.score(a.what, q));
            return s != 0 ? s : Long.compare(b.at, a.at);
        });
        List<String> out = new ArrayList<>();
        for (Episode e : all) {
            if (Relevance.score(e.what, q) == 0 || out.size() >= k) break;
            out.add(line(e));
        }
        return out;
    }

    public synchronized int size() { return episodes.size(); }

    private static String line(Episode e) {
        return LocalDate.ofInstant(Instant.ofEpochMilli(e.at), ZONE) + " - " + e.what;
    }

    // ---- persistence (one line per episode: epochMillis \t text) ----
    private void load() {
        try {
            Path f = dir.resolve("episodes.txt");
            if (!Files.exists(f)) return;
            for (String l : Files.readAllLines(f)) {
                String[] p = l.split("\t", 2);
                if (p.length != 2) continue;
                try { episodes.addLast(new Episode(Long.parseLong(p[0].strip()), p[1].strip())); }
                catch (NumberFormatException ignore) {}
            }
            while (episodes.size() > MAX_EPISODES) episodes.removeFirst();
        } catch (IOException e) { System.out.println("  smriti load failed: " + e.getMessage()); }
    }

    private void save() {
        try {
            Files.createDirectories(dir);
            StringBuilder sb = new StringBuilder();
            for (Episode e : episodes) sb.append(e.at).append('\t').append(e.what).append('\n');
            AppDirs.writeAtomic(dir.resolve("episodes.txt"), sb.toString());
        } catch (IOException e) { System.out.println("  smriti save failed: " + e.getMessage()); }
    }
}
