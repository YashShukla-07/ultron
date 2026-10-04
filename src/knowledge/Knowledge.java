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
 * Knowledge - Vyom's growing world-knowledge base, organised by FIELD (the "empty per-field model" made
 * real: a knowledge file per field that {@link Gyan} fills from the web and the answer path reads back).
 * This is the JARVIS "knows a lot" organ: separate from user {@link Memory} (facts about YOU) and from
 * {@link Lessons}/{@link Playbook} (how to act) - this is durable facts ABOUT THE WORLD that Vyom has
 * gathered and distilled, injected into answers so he can reply from accumulated knowledge, grounded.
 *
 * Storage is one plain-text file per field under workspace/knowledge/<field>.txt (one fact per line),
 * deduped and capped, persisted atomically. Retrieval ({@link #forPrompt}) ranks across ALL fields by
 * relevance to the question, exactly like Memory - so the store scales as it grows. Deterministic and
 * instant to read/write; the model work (gathering + distilling) lives in Gyan, never here.
 */
public class Knowledge {

    /** the fields Vyom organises knowledge into. general is the catch-all for anything unclassified. */
    public static final List<String> FIELDS = List.of(
        "science", "technology", "finance", "health", "history",
        "geography", "culture", "current_events", "general");

    private static final int MAX_PER_FIELD = 5000;   // accumulate deeply - Gyan grinds continuously into these

    /** live/volatile cues: facts that go stale fast (prices, scores, weather) are NOT stored as durable knowledge. */
    private static final List<String> VOLATILE = List.of(
        "price", "stock", "score", "weather", "forecast", "exchange rate", "standings", "ranking",
        "leaderboard", "trending", "right now", "at the moment", "today", "who won", "current",
        "latest", "this week", "breaking news", "how much is");

    private final Path dir;
    private final Map<String, Deque<String>> byField = new LinkedHashMap<>();

    public Knowledge() { this(Paths.get(AppDirs.workspace(), "knowledge")); }

    /** test seam: back the store with an explicit directory so unit tests never touch the real one. */
    Knowledge(Path dir) {
        this.dir = dir;
        for (String f : FIELDS) byField.put(f, new ArrayDeque<>());
        load();
    }

    /** the field a topic/fact belongs to, by keyword. Pure + static so it's unit-testable and reusable. */
    static String fieldFor(String topic) {
        if (topic == null) return "general";
        String t = topic.toLowerCase();
        if (containsAny(t, "physics", "chemistry", "chemical", "biology", "astronomy", "quantum",
                "molecule", "scientific", "science", "theorem", "genetics", "evolution", "космос", "space",
                "black hole", "black holes", "galaxy", "universe", "planet", "gravity", "entanglement",
                "relativity", "particle", "atom", "star", "stars", "neutron", "cosmos", "orbit", "photosynthesis",
                "neuron", "dna", "season", "seasons", "supernova", "electron", "proton")) return "science";
        if (containsAny(t, "computer", "software", "programming", "algorithm", "internet", "robot",
                "gadget", "chip", "technology", "ai", "artificial intelligence", "machine learning", "deep learning",
                "neural", "transformer", "database", "index", "sql", "query", "code", "function", "api", "server",
                "cpu", "python", "javascript", "encryption", "blockchain")) return "technology";
        if (containsAny(t, "stock", "market", "economy", "economic", "invest", "investment", "finance", "financial",
                "currency", "crypto", "bank", "trade", "inflation", "gdp", "interest", "compound interest",
                "loan", "debt", "mortgage", "savings", "budget", "tax", "profit")) return "finance";
        if (containsAny(t, "health", "medical", "medicine", "disease", "nutrition", "fitness", "brain",
                "symptom", "vaccine", "booster", "immune", "immunity", "virus", "antibody", "infection",
                "body", "mental health", "diet", "heart", "blood", "sleep")) return "health";
        if (containsAny(t, "history", "ancient", "empire", "century", "historical", "dynasty", "roman", "rome",
                "revolution", "war", "civilization", "medieval", "pharaoh", "colonial", "renaissance")) return "history";
        if (containsAny(t, "country", "city", "mountain", "river", "ocean", "capital", "continent",
                "geography", "population", "climate", "border", "hemisphere", "equator")) return "geography";
        if (containsAny(t, "art", "music", "film", "movie", "literature", "religion", "philosophy",
                "language", "culture", "tradition", "mythology")) return "culture";
        if (containsAny(t, "news", "latest", "today", "current", "recent", "election", "2026", "this year",
                "breaking")) return "current_events";
        return "general";
    }

    private static boolean containsAny(String hay, String... needles) {
        for (String n : needles) if (Words.has(hay, n)) return true;   // word-bounded: "war" no longer matches "toward"
        return false;
    }

    /** store a distilled fact under a field (deduped across ALL fields, most-recent-wins, capped). */
    public synchronized void add(String field, String fact) {
        if (fact == null) return;
        String f = FIELDS.contains(field) ? field : "general";
        String v = fact.strip().replaceAll("\\s+", " ");
        if (v.length() > 240) v = v.substring(0, 240) + " …";
        if (v.isEmpty() || v.equalsIgnoreCase("NONE")) return;
        for (Deque<String> d : byField.values()) d.remove(v);   // global dedup: never store the same fact twice
        Deque<String> store = byField.get(f);
        store.addLast(v);
        while (store.size() > MAX_PER_FIELD) store.removeFirst();
        save(f);
    }

    /**
     * Replace one field's knowledge wholesale - this is how {@link Manthan} writes back a REFINED field after
     * churning Gyan's raw pool (merge/dedupe/connect-the-dots). Blank/NONE lines are dropped; the field is
     * capped and persisted. A no-op for an unknown field or null list, so a bad churn can't corrupt the store.
     */
    public synchronized void replaceField(String field, List<String> facts) {
        if (!FIELDS.contains(field) || facts == null) return;
        Deque<String> d = byField.get(field);
        d.clear();
        for (String f : facts) {
            if (f == null) continue;
            String v = f.strip().replaceAll("\\s+", " ");
            if (v.length() > 240) v = v.substring(0, 240) + " …";
            if (v.isEmpty() || v.equalsIgnoreCase("NONE") || d.contains(v)) continue;
            d.addLast(v);
        }
        while (d.size() > MAX_PER_FIELD) d.removeFirst();
        save(field);
    }

    /*
     * Learn from a real answer: file its essence into the right field so EVERY question Vyom answers (and
     * every web lookup that produced it) grows his knowledge. Guarded so the pool stays true: only HIGH-
     * confidence answers (no hedges, via {@link Ahamkara#assess}), only durable facts (volatile things like
     * prices/scores/weather are skipped - they'd go stale), and nothing thin. Field is chosen by {@link #fieldFor}.
     */
    /** an answer that refers to the conversation itself is a CONTEXTUAL reply, not a durable world-fact. */
    private static final List<String> CONVERSATIONAL = List.of(
        "we were just", "we were talking", "we just talked", "we just discussed", "as i said",
        "as i mentioned", "as we discussed", "you asked", "earlier you", "like i said",
        "the function i gave you", "i gave you", "we discussed earlier", "as above");

    public synchronized void learn(String question, String answer) {
        if (question == null || answer == null) return;
        if (Words.hasAny(question.toLowerCase(), VOLATILE)) return;          // live fact -> don't store as durable
        if (Ahamkara.assess(answer) != Ahamkara.Confidence.HIGH) return;     // only confident, non-hedged facts
        if (Words.hasAny(answer.toLowerCase(), CONVERSATIONAL)) return;      // a contextual reply, not world knowledge
        String fact = essence(answer);
        if (fact.length() < 40) return;                                      // skip thin/one-word answers
        add(fieldFor(question), fact);
    }

    /** the durable essence of an answer: first sentence(s), address stripped, whitespace-collapsed, length-capped. */
    static String essence(String answer) {
        String a = answer.strip().replaceAll("\\s+", " ")
                         .replaceFirst("(?i)^(sir|boss)\\s*[,:\\-]?\\s*", "");   // drop Vyom's address, keep the fact
        if (!a.isEmpty()) a = Character.toUpperCase(a.charAt(0)) + a.substring(1);
        int dot = a.indexOf(". ");
        if (dot > 40 && dot < 220) a = a.substring(0, dot + 1);
        if (a.length() > 240) a = a.substring(0, 240) + " …";
        return a;
    }

    // =====================================================================================================
    // Homeostatic DOWNSCALE + graceful specific→general degradation (BRAIN-ROADMAP §D Phase 6).
    // =====================================================================================================

    /** a field is trimmed back toward this once it exceeds the soft cap — well below the hard {@link #MAX_PER_FIELD}
     *  FIFO ceiling, so the size curve PLATEAUS via downscale rather than riding the hard cap. */
    public static final int    SOFT_CAP_PER_FIELD = 400;
    public static final double KEEP_FRACTION      = 0.85;

    /**
     * Homeostatic DOWNSCALE — the paired weakening for Gyan's add-only gathering ({@link #add}) (BRAIN-ROADMAP
     * §D Phase 6; SHY, Part 21 §11 "episodes are promoted into semantic gist offline, then the raw can age out";
     * glymphatic housekeeping). Gyan only ever ADDS; left alone a field climbs to the hard FIFO ceiling and sits
     * there. Once a field exceeds {@code softCap}, this trims it back to {@code keepFraction·softCap} by dropping
     * the OLDEST (least-fresh) facts — the recent, strongest facts are spared, and Manthan's ABSTRACT stage has
     * already merged the gist into fewer durable facts BEFORE this runs, so nothing valuable is lost. The field
     * then plateaus at the soft cap. Returns facts pruned; a no-op for an unknown field or one under the cap.
     */
    public synchronized int downscale(String field, int softCap, double keepFraction) {
        if (!FIELDS.contains(field) || softCap < 1) return 0;
        Deque<String> d = byField.get(field);
        if (d == null || d.size() <= softCap) return 0;
        double kf = keepFraction < 0 ? 0 : (keepFraction > 1 ? 1 : keepFraction);
        int target = Math.max(0, (int) Math.round(softCap * kf));
        int pruned = 0;
        while (d.size() > target) { d.removeFirst(); pruned++; }   // drop oldest; the recent (freshest) spared
        if (pruned > 0) save(field);
        return pruned;
    }

    // ---- graceful degradation: specific → general under low support (Part 16 §110/§117) ----
    //
    // "When knowledge is sparse or confidence is low, degrade SPECIFIC → GENERAL instead of failing or
    // hallucinating a specific; confidence tracks hub support" (Patterson 2007; Lambon Ralph 2017). Semantic
    // dementia loses fine detail before coarse structure — the RIGHT failure mode. So when retrieval support is
    // thin, the answer path is told to stay general rather than commit to a name/number/date/file it can't ground.

    /** at most this strongest token-overlap still counts as thin support. */
    public static final int THIN_SUPPORT_MAX_OVERLAP = 1;
    /** at most this many overlapping facts still counts as thin support. */
    public static final int THIN_SUPPORT_MAX_FACTS   = 1;

    /** the directive appended to a thin-support prompt (empty otherwise, so rich/no support is byte-identical). */
    public static final String GENERAL_DIRECTIVE =
        "\nSupport for a specific answer is thin: answer at a GENERAL level and say plainly what you don't know — "
      + "do NOT state a confident specific (a name, number, date, or file) you cannot ground.\n";

    /**
     * Pure decision (Part 16 §117 "low support → return a more general concept, not a confident specific"): is
     * retrieval support thin enough that the answer should stay general? {@code hits} = facts that overlapped the
     * query, {@code topOverlap} = the strongest single overlap. Thin = at most one weak hit; zero hits is NOT thin
     * here (no knowledge is injected at all then, so there is no specific to over-commit to). Pure + static + testable.
     */
    public static boolean thinSupport(int hits, int topOverlap) {
        return hits >= 1 && hits <= THIN_SUPPORT_MAX_FACTS && topOverlap <= THIN_SUPPORT_MAX_OVERLAP;
    }

    /**
     * The degradation directive for a goal given the current store, or "" when support is sufficient (rich) or
     * absent (no overlap at all). Measures hits/top-overlap with the same {@link Relevance} scoring retrieval uses,
     * so the directive tracks real hub support. Used by the answer path; a no-op (empty) in the common cases → parity.
     */
    public synchronized String degradeDirective(String goal) {
        if (goal == null || goal.isBlank()) return "";
        java.util.Set<String> q = Relevance.tokens(goal);
        int hits = 0, top = 0;
        for (Deque<String> d : byField.values())
            for (String f : d) {
                int s = Relevance.score(f, q);
                if (s > 0) { hits++; if (s > top) top = s; }
            }
        return thinSupport(hits, top) ? GENERAL_DIRECTIVE : "";
    }

    /** total facts across all fields. */
    public synchronized int size() {
        int n = 0;
        for (Deque<String> d : byField.values()) n += d.size();
        return n;
    }

    /** immutable snapshot of one field's facts (for Gyan / tests). */
    public synchronized List<String> snapshot(String field) {
        return new ArrayList<>(byField.getOrDefault(field, new ArrayDeque<>()));
    }

    /**
     * Retrieval: the top-k gathered facts most RELEVANT to the question (by word overlap), across every
     * field - so a science question surfaces science facts without the caller naming a field. Returns "" when
     * nothing is stored or nothing overlaps (never pad the prompt with unrelated knowledge). Mirrors
     * Memory/Playbook so the answer path injects it the same way.
     */
    public synchronized String forPrompt(String goal, int k) {
        List<String> all = new ArrayList<>();
        for (Deque<String> d : byField.values()) all.addAll(d);
        if (all.isEmpty() || goal == null || goal.isBlank()) return "";
        java.util.Set<String> q = Relevance.tokens(goal);
        all.sort((a, b) -> Integer.compare(Relevance.score(b, q), Relevance.score(a, q)));
        List<String> picked = new ArrayList<>();
        for (String fact : all) {
            if (Relevance.score(fact, q) == 0 || picked.size() >= k) break;   // only what actually overlaps
            picked.add(fact);
        }
        if (picked.isEmpty()) return "";
        StringBuilder sb = new StringBuilder("\nRelevant knowledge Vyom has gathered (use it if it helps; it may be incomplete):\n");
        for (String p : picked) sb.append("- ").append(p).append("\n");
        return sb.toString();
    }

    private void load() {
        if (!Files.exists(dir)) return;
        for (String f : FIELDS) {
            Path file = dir.resolve(f + ".txt");
            if (!Files.exists(file)) continue;
            try {
                for (String line : Files.readAllLines(file))
                    if (!line.isBlank()) byField.get(f).addLast(line.strip());
                while (byField.get(f).size() > MAX_PER_FIELD) byField.get(f).removeFirst();
            } catch (IOException e) {
                System.out.println("  knowledge load failed (" + f + "): " + e.getMessage());
            }
        }
    }

    private void save(String field) {
        try {
            Files.createDirectories(dir);
            Deque<String> d = byField.get(field);
            AppDirs.writeAtomic(dir.resolve(field + ".txt"),
                    String.join("\n", d) + (d.isEmpty() ? "" : "\n"));
        } catch (IOException e) {
            System.out.println("  knowledge save failed (" + field + "): " + e.getMessage());
        }
    }
}
