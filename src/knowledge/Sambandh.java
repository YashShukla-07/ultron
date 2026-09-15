import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sambandh (सम्बन्ध - "connection, relationship") - the Knowledge / Relationship Graph. Vyom's stores were all
 * FLAT: Memory (facts), Smriti (episodes), People (contacts), Timeline (events), Sankalp (intents) - nothing
 * connected a topic to the files it touched or the people involved. So "what files did I touch working on the
 * deck, and who did I send it to?" was unanswerable. Sambandh links them into a small graph.
 *
 * The trick that makes it RELIABLE instead of fragile guesswork: it doesn't NLP-guess entities from prose - it
 * reads them from the execution TRACE, which is structured. The files a turn actually touched are the path args
 * of its file steps (fs.read/write/edit/move, download, doc.create, screenshot); the people it involved are the
 * recipients of its comms steps (whatsapp/imessage/email/people). Those link to the turn's active TOPIC (the
 * Sankalp focus, or the goal). Nodes and typed edges are persisted atomically, capped, and pruned - a real
 * graph grown for free from what Vyom already did.
 *
 * The extraction is a PURE static function (unit-testable off a trace); the store just upserts + queries it.
 */
public final class Sambandh {

    static final int  MAX_EDGES = 4000;
    static final long STALE_MS  = 180L * 24 * 3600_000;   // forget a link untouched for ~180 days

    /** the one relationship graph. MUST be declared AFTER MAX_EDGES / STALE_MS: the constructor calls load(),
     *  which reads STALE_MS (and MAX_EDGES) — Java runs static initialisers in textual order, so a singleton
     *  that loads persisted state at class-init has to come last, or those fields are still 0 and every stored
     *  relationship is wrongly dropped as stale. Do not move it up. */
    public static final Sambandh I = new Sambandh();

    /** one relationship to record: node A --rel--> node B (nodes are type:key). Pure data. */
    public record Link(String aType, String aKey, String bType, String bKey, String rel) {
        public String aId() { return aType + ":" + aKey; }
        public String bId() { return bType + ":" + bKey; }
    }

    private static final class Edge {
        final String aId, bId, rel, aLabel, bLabel;
        int count; long lastAt;
        Edge(String aId, String bId, String rel, String aLabel, String bLabel) {
            this.aId = aId; this.bId = bId; this.rel = rel; this.aLabel = aLabel; this.bLabel = bLabel;
        }
    }

    private final Path file;
    private final Map<String, Edge> edges = new LinkedHashMap<>();   // keyed aId|bId|rel

    private Sambandh() { this(Paths.get(AppDirs.workspace(), "sambandh.tsv")); }

    /** test seam: back the graph with an explicit file so unit tests never touch the real one. */
    Sambandh(Path file) { this.file = file; load(); }

    /** Record the relationships implied by one completed turn: the topic ↔ files touched ↔ people involved. */
    public synchronized void observe(String topic, List<RunContext.Executed> trace) {
        long now = System.currentTimeMillis();
        boolean changed = false;
        for (Link l : extract(topic, trace)) { upsert(l, now); changed = true; }
        if (changed) { prune(now); save(); }
    }

    private void upsert(Link l, long now) {
        String key = l.aId() + "|" + l.bId() + "|" + l.rel();
        Edge e = edges.get(key);
        if (e == null) {
            if (edges.size() >= MAX_EDGES) evictOldest();
            e = new Edge(l.aId(), l.bId(), l.rel(), display(l.aType(), l.aKey()), display(l.bType(), l.bKey()));
            edges.put(key, e);
        }
        e.count++;
        e.lastAt = now;
    }

    /**
     * Connected context for a query: the things linked to whatever node the query names, as one compact line
     * for the answer prompt, or "" when nothing connects. E.g. "(Connected to 'isro deck': deck.key; Priya.)"
     */
    public synchronized String forPrompt(String query) {
        if (query == null || query.isBlank() || edges.isEmpty()) return "";
        Set<String> q = Relevance.tokens(query);
        // find the best-matching node id by label overlap with the query
        String bestId = null, bestLabel = null; int bestScore = 0;
        for (Edge e : edges.values()) {
            int sa = Relevance.score(e.aLabel, q), sb = Relevance.score(e.bLabel, q);
            if (sa > bestScore) { bestScore = sa; bestId = e.aId; bestLabel = e.aLabel; }
            if (sb > bestScore) { bestScore = sb; bestId = e.bId; bestLabel = e.bLabel; }
        }
        if (bestId == null || bestScore == 0) return "";
        Set<String> neighbours = new LinkedHashSet<>();
        for (Edge e : edges.values()) {
            if (e.aId.equals(bestId) && !e.bLabel.equalsIgnoreCase(bestLabel)) neighbours.add(e.bLabel);
            else if (e.bId.equals(bestId) && !e.aLabel.equalsIgnoreCase(bestLabel)) neighbours.add(e.aLabel);
        }
        if (neighbours.isEmpty()) return "";
        List<String> shown = new ArrayList<>(neighbours);
        if (shown.size() > 6) shown = shown.subList(0, 6);
        return "(Connected to '" + bestLabel + "': " + String.join(", ", shown) + ".)";
    }

    /** number of relationships known (for the HUD / diagnostics). */
    public synchronized int size() { return edges.size(); }

    // ================================ pure extraction (unit-tested) ================================

    private static final Set<String> FILE_TOOLS = Set.of(
        "fs.read", "fs.write", "fs.edit", "fs.move", "download", "doc.create", "screenshot", "image.look");
    private static final Set<String> COMMS_TOOLS = Set.of("whatsapp", "imessage", "email", "people");

    /**
     * The relationships implied by a turn: the topic ↔ each file it touched, the topic ↔ each person involved,
     * and each person ↔ each file (co-occurred this turn). Only SUCCESSFUL steps count. Pure + static.
     */
    static List<Link> extract(String topic, List<RunContext.Executed> trace) {
        List<Link> out = new ArrayList<>();
        if (trace == null) return out;
        String t = norm(topic);
        Set<String> files = new LinkedHashSet<>(), people = new LinkedHashSet<>();
        for (RunContext.Executed e : trace) {
            if (e == null || !e.ok() || e.args() == null) continue;
            if (FILE_TOOLS.contains(e.tool())) { String p = pathArg(e.args()); if (p != null) files.add(p); }
            if (COMMS_TOOLS.contains(e.tool())) { String who = personArg(e.args()); if (who != null) people.add(who); }
        }
        if (t != null && !t.isBlank()) {
            for (String f : files)  out.add(new Link("topic", t, "file", f, "involves"));
            for (String p : people) out.add(new Link("topic", t, "person", p, "involves"));
        }
        for (String p : people) for (String f : files) out.add(new Link("person", p, "file", f, "shared"));
        return out;
    }

    /** the file path a file-tool acted on (an actual path, not a bare search term). */
    static String pathArg(Map<String, Object> args) {
        for (String k : new String[]{"path", "to", "dest", "file"}) {
            String v = str(args.get(k));
            if (v != null && (v.contains("/") || v.startsWith("~"))) return v.strip();
        }
        return null;
    }

    /** the person a comms-tool addressed. */
    static String personArg(Map<String, Object> args) {
        for (String k : new String[]{"to", "name", "contact", "recipient"}) {
            String v = str(args.get(k));
            if (v != null && !v.isBlank() && !v.contains("@") && !v.matches(".*\\d{4,}.*")) return norm(v);  // skip emails/numbers
        }
        return null;
    }

    /** display label for a node: a file shows its basename; everything else shows its key. */
    static String display(String type, String key) {
        if ("file".equals(type) && key != null) {
            int slash = key.replace('\\', '/').lastIndexOf('/');
            if (slash >= 0 && slash < key.length() - 1) return key.substring(slash + 1);
        }
        return key;
    }

    private static String norm(String s) { return s == null ? null : s.strip().replaceAll("\\s+", " "); }
    private static String str(Object o) { return o == null ? null : String.valueOf(o); }

    // ================================ housekeeping + persistence ================================

    private void prune(long now) { edges.values().removeIf(e -> now - e.lastAt > STALE_MS); }

    private void evictOldest() {
        String oldestKey = null; long oldest = Long.MAX_VALUE;
        for (Map.Entry<String, Edge> en : edges.entrySet())
            if (en.getValue().lastAt < oldest) { oldest = en.getValue().lastAt; oldestKey = en.getKey(); }
        if (oldestKey != null) edges.remove(oldestKey);
    }

    private void load() {
        if (!Files.exists(file)) return;
        try {
            long now = System.currentTimeMillis();
            for (String line : Files.readAllLines(file)) {
                if (line.isBlank()) continue;
                String[] p = line.split("\t", 7);   // aId, bId, rel, aLabel, bLabel, count, lastAt
                if (p.length < 7) continue;
                try {
                    Edge e = new Edge(p[0], p[1], p[2], p[3], p[4]);
                    e.count = Math.max(1, Integer.parseInt(p[5].strip()));
                    e.lastAt = Long.parseLong(p[6].strip());
                    if (now - e.lastAt <= STALE_MS) edges.put(p[0] + "|" + p[1] + "|" + p[2], e);
                } catch (NumberFormatException ignore) {}
            }
            while (edges.size() > MAX_EDGES) evictOldest();
        } catch (IOException ex) {
            System.out.println("  sambandh load failed: " + ex.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Edge e : edges.values())
                sb.append(e.aId).append('\t').append(e.bId).append('\t').append(e.rel).append('\t')
                  .append(clean(e.aLabel)).append('\t').append(clean(e.bLabel)).append('\t')
                  .append(e.count).append('\t').append(e.lastAt).append('\n');
            AppDirs.writeAtomic(file, sb.toString());
        } catch (IOException ex) {
            System.out.println("  sambandh save failed: " + ex.getMessage());
        }
    }

    private static String clean(String s) { return s == null ? "" : s.replace('\t', ' ').replace('\n', ' '); }
}
