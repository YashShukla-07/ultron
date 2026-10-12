import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pratibha (प्रतिभा - "spontaneous insight", the flash of instant knowing) - Vyom's intuition / System-1
 * reflex. Most of what a person is asked, they don't reason out fresh every time - they just KNOW it, instantly,
 * because they've settled it before. Pratibha is that fast lane: when a question is one Vyom has already
 * answered with full confidence, it returns the remembered answer with NO model call at all - so the familiar
 * feels instant, and the deliberating brain (Buddhi) is saved for what's actually new.
 *
 * The reflex is deliberately CAUTIOUS - a wrong instant answer is worse than a slightly slower right one - so
 * it only ever remembers an answer that is:
 *   - HIGH confidence (graded by {@link Ahamkara}, so it never parrots a hedge),
 *   - STABLE, not time-sensitive ({@link Grounding#needsFresh} questions are never cached - "latest", "today",
 *     prices, scores always go live), and
 *   - self-contained and short (a real reflex fact, not a long context-bound essay).
 * Entries also expire ({@link #TTL_MS}) so nothing cached goes stale forever. Deterministic, model-free, and
 * persisted atomically under workspace/pratibha - recalling never costs a turn.
 */
public class Pratibha {

    private static final int  MAX_ENTRIES = 10000;
    private static final long TTL_MS = 365L * 24 * 60 * 60 * 1000;  // God-Tier: reflex memory lasts a year
    private static final int  MIN_WORDS = 3, MAX_WORDS = 100;       // allow larger intuition triggers
    private static final int  MAX_ANSWER = 2000;                    // a reflex can be a full thought block

    private final Path dir;
    // access-order LRU: most-recently-used last, eldest evicted first.
    private final LinkedHashMap<String, Entry> mem = new LinkedHashMap<>(16, 0.75f, true);

    private static final class Entry {
        long ts; final String answer;
        Entry(long ts, String answer) { this.ts = ts; this.answer = answer; }
    }

    public Pratibha() { this(Paths.get(AppDirs.workspace(), "pratibha")); }

    /** test seam: back the reflex store with an explicit directory so unit tests never touch the real one. */
    Pratibha(Path dir) {
        this.dir = dir;
        load();
    }

    /**
     * The reflex: the remembered answer for this question, or null to think it through normally. Null whenever
     * the question is time-sensitive, too short/long to be a clean reflex, unseen, or the cached answer has
     * expired. Instant and model-free.
     */
    public synchronized String recall(String question) {
        if (!cacheable(question)) return null;
        String key = normalize(question);
        Entry e = mem.get(key);
        if (e == null) return null;
        if (System.currentTimeMillis() - e.ts > TTL_MS) { mem.remove(key); save(); return null; }
        if (!AnswerQuality.languageOk(question, e.answer)) return null;   // wrong language/script for this question: think it fresh
        e.ts = System.currentTimeMillis();   // touch: keep a still-useful reflex from expiring
        return e.answer;
    }

    /**
     * Remember an answer as a reflex - but only if it's worth trusting instantly: HIGH confidence (via
     * {@link Ahamkara#assess}, so hedged answers are never cached), stable (not a fresh/time-sensitive
     * question), and a short self-contained question+answer. Self-gating, so callers just hand it every answer.
     */
    public synchronized void learn(String question, String answer) {
        if (!cacheable(question) || answer == null) return;
        // Frozen-replay rule (BRAIN-ROADMAP §B.1 — P2, Part 08 "memory answers what WAS; perception answers
        // what IS"): never settle an answer that parroted a live world-state value as a reflex, or next time
        // the reflex would re-assert a stale "now" (the battery bug, replayed from the fast lane).
        if (Jagat.embedsLiveValue(answer)) return;
        String a = answer.strip().replaceAll("\\s+", " ");
        if (a.isEmpty() || a.length() > MAX_ANSWER) return;
        if (Ahamkara.assess(a) != Ahamkara.Confidence.HIGH) return;   // never cache a hedge or a non-answer
        if (!AnswerQuality.languageOk(question, a)) return;           // never settle an answer in the wrong language/script
        if (Atma.claimsHuman(a)) return;                               // never settle an answer that claims to be a person
        String key = normalize(question);
        if (key.isEmpty()) return;
        mem.put(key, new Entry(System.currentTimeMillis(), a));
        while (mem.size() > MAX_ENTRIES) mem.remove(mem.keySet().iterator().next());   // evict eldest
        save();
    }

    public synchronized int size() { return mem.size(); }

    /**
     * Immutable snapshot of settled question -> answer reflexes (non-expired). These are Vyom's SETTLED knowledge
     * as clean Q&A pairs (only high-confidence, stable answers ever land here), which is exactly what the training
     * flywheel ({@link Sadhana}) folds into the offline model - so what Vyom has come to know reaches his own
     * weights, not just his RAG. Read-only copy.
     */
    public synchronized java.util.Map<String, String> entries() {
        java.util.Map<String, String> out = new java.util.LinkedHashMap<>();
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Entry> e : mem.entrySet())
            if (now - e.getValue().ts <= TTL_MS) out.put(e.getKey(), e.getValue().answer);
        return out;
    }

    /** Public gate: is this question worth pre-computing and caching as a reflex - stable, self-contained, and
     *  NOT time-sensitive? Lets a caller decide whether to spend BACKGROUND effort polishing an answer for next
     *  time (a volatile "latest/today/price" question would never be cached, so churning it is pure waste). */
    public static boolean stable(String question) { return cacheable(question); }

    /**
     * Would replaying {@code answer} switch the user's script? A reflex key is always Latin letters ({@link #normalize}
     * drops everything else), so any question that reaches the reflex was typed in English/Hinglish — and the
     * LANGUAGE RULE ({@link Personality}) is "never switch his script on him". An answer whose letters are mostly
     * Devanagari is therefore never cached or replayed (live repro: "what is the difference between a process and a
     * thread" replayed a Hindi answer, instantly, every time). Pure + static.
     */
    static boolean switchesScript(String answer) {
        if (answer == null) return false;
        int deva = 0, latin = 0;
        for (int i = 0; i < answer.length(); i++) {
            char c = answer.charAt(i);
            if (c >= '\u0900' && c <= '\u097F') { if (Character.isLetter(c)) deva++; }
            else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
        }
        return deva > latin;
    }

    /** a question is cacheable when it's self-contained, a sensible length, and NOT time-sensitive. */
    private static boolean cacheable(String question) {
        if (question == null || question.isBlank()) return false;
        if (Grounding.needsFresh(question)) return false;             // "latest/today/price" -> always answer live
        if (Jagat.isLiveStateQuestion(question)) return false;        // live self/world state -> perception, never a reflex (Part 08)
        String key = normalize(question);
        if (key.isEmpty()) return false;
        int wc = key.split(" ").length;
        return wc >= MIN_WORDS && wc <= MAX_WORDS;
    }

    /**
     * Normalise a question to a reflex key: lowercase, drop a leading address/politeness prefix, keep only
     * letters+digits, collapse spaces. So "Vyom, what's the capital of France?" and "what is the capital of
     * france" map to the same reflex. Pure + static for testing.
     */
    static String normalize(String q) {
        if (q == null) return "";
        String s = q.toLowerCase().strip();
        s = s.replaceFirst("^(hey |hi |ok |okay |so |well |please |pls |vyom[,: ]+|can you |could you |would you |tell me |do you know )+", "");
        s = s.replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").strip();
        return s;
    }

    // ---- persistence (one line per entry: ts \t key \t answer; answer already whitespace-flattened) ----

    private void load() {
        try {
            Path f = dir.resolve("reflex.txt");
            if (!Files.exists(f)) return;
            long now = System.currentTimeMillis();
            int dropped = 0;
            for (String line : Files.readAllLines(f)) {
                String[] p = line.split("\t", 3);
                if (p.length != 3) continue;
                long ts;
                try { ts = Long.parseLong(p[0].strip()); } catch (NumberFormatException e) { continue; }
                if (now - ts > TTL_MS) continue;                 // drop expired on load
                if (p[1].isBlank() || p[2].isBlank()) continue;
                // Self-heal: a reflex that fails the language gate (saved before the gate existed — e.g. "Hindi: क्या
                // आप हाँ?" for "thanks and how are you") is dropped for good, not just skipped at replay.
                if (!AnswerQuality.languageOk(p[1], p[2]) || Atma.claimsHuman(p[2])) { dropped++; continue; }
                mem.put(p[1].strip(), new Entry(ts, p[2].strip()));
            }
            while (mem.size() > MAX_ENTRIES) mem.remove(mem.keySet().iterator().next());
            if (dropped > 0) { save(); System.out.println("  pratibha: dropped " + dropped + " reflex(es) that failed the answer-quality gate (wrong language / claims to be human)"); }
        } catch (IOException e) {
            System.out.println("  pratibha load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            Files.createDirectories(dir);
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Entry> en : mem.entrySet())
                sb.append(en.getValue().ts).append('\t').append(en.getKey()).append('\t').append(en.getValue().answer).append('\n');
            AppDirs.writeAtomic(dir.resolve("reflex.txt"), sb.toString());
        } catch (IOException e) {
            System.out.println("  pratibha save failed: " + e.getMessage());
        }
    }
}
