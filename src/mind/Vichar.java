import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Vichar (विचार - "thought / discernment") - the mind's SEMANTIC layer: understanding by MEANING instead of by
 * keyword lists. It wraps the local {@link Embeddings} so any faculty can ask two questions in terms of meaning
 * rather than surface words:
 *
 *   - {@link #classify} - "which of these labels does this text MEAN?" (e.g. which mood, which difficulty tier),
 *     by taking the label whose example phrases the text is closest to in embedding space.
 *   - {@link #nearest}  - "which known item is this closest to?" - for associative / fuzzy retrieval.
 *
 * It is a PURE OPTIONAL ACCELERATOR, exactly like {@link SemanticIndex}: every method returns null the moment
 * embeddings are unavailable (no model pulled, Ollama down) OR nothing clears the similarity floor, so every
 * caller MUST keep its keyword path as the fallback and behaviour is unchanged offline - zero regression. Anchor
 * vectors are cached, so a label set is embedded once for the life of the process, not once per call.
 *
 * Deliberately NOT used where a near-miss would be wrong: an exact-answer cache (Pratibha) must stay exact,
 * because "capital of France" and "capital of Germany" are near-identical in meaning but have different answers.
 * Vichar is for judgements that tolerate fuzziness (mood, difficulty) and for retrieval a model then re-reads.
 */
public final class Vichar {

    private Vichar() {}

    /** default similarity floor - below this, "closest" isn't close enough to trust; tune per caller.
     *  Phase 8 (env {@code VYOM_VICHAR_MIN}): exposed + reversible, HELD at 0.60 — like {@code VYOM_CTX_MIN} its
     *  recall effect needs live embeddings, so any change is a measured Mac-side experiment, not a cloud guess. */
    public static final double DEFAULT_MIN = Env.d("VYOM_VICHAR_MIN", 0.60);

    private static final Map<String, float[]> anchorCache = new ConcurrentHashMap<>();

    /** test seam: the embedder faculties use. Real path is the local model; tests inject deterministic vectors. */
    static Function<String, float[]> embedder = Embeddings::embed;

    /** true when semantic understanding is available right now (else callers use their keyword fallback). */
    public static boolean available() { return Embeddings.available(); }

    /**
     * The label whose example phrases the text means most - the label owning the single highest-similarity anchor
     * that also clears {@code minScore} - or null when embeddings are unavailable or nothing clears the floor
     * (the caller then falls back to its own keyword logic). Anchors are example phrases per label.
     */
    public static <L> L classify(String text, Map<L, List<String>> anchors, double minScore) {
        if (text == null || text.isBlank() || anchors == null || anchors.isEmpty()) return null;
        float[] q = embedQuery(text);
        if (q == null) return null;                         // embeddings unavailable -> keyword fallback
        L best = null;
        double bestScore = minScore;
        for (Map.Entry<L, List<String>> e : anchors.entrySet()) {
            for (String phrase : e.getValue()) {
                float[] av = anchor(phrase);
                if (av == null) return null;                // a needed anchor failed -> bail cleanly to keyword
                double s = Embeddings.cosine(q, av);
                if (s > bestScore) { bestScore = s; best = e.getKey(); }
            }
        }
        return best;
    }

    /**
     * The candidate most semantically similar to {@code query} that clears {@code minScore}, or null. For
     * associative recall / retrieval the caller (or a model) then uses - never for returning a cached ANSWER,
     * where a related-but-different item would be wrong.
     */
    public static String nearest(String query, Collection<String> candidates, double minScore) {
        if (query == null || query.isBlank() || candidates == null || candidates.isEmpty()) return null;
        float[] q = embedQuery(query);
        if (q == null) return null;
        String best = null;
        double bestScore = minScore;
        for (String c : candidates) {
            float[] cv = anchor(c);
            if (cv == null) continue;                       // skip one that won't embed; keep scanning
            double s = Embeddings.cosine(q, cv);
            if (s > bestScore) { bestScore = s; best = c; }
        }
        return best;
    }

    /**
     * A meaning-based BOOLEAN gate: true when {@code text} is semantically close (>= minScore) to ANY of the
     * example {@code anchors}. For "is this an X kind of question?" checks where a keyword list misses paraphrases.
     * Returns false when embeddings are unavailable, so every caller keeps its keyword result as the fallback.
     */
    public static boolean matches(String text, List<String> anchors, double minScore) {
        if (text == null || text.isBlank() || anchors == null || anchors.isEmpty()) return false;
        float[] q = embedQuery(text);
        if (q == null) return false;
        for (String a : anchors) {
            float[] av = anchor(a);
            if (av == null) return false;                   // an anchor won't embed -> bail to the keyword result
            if (Embeddings.cosine(q, av) >= minScore) return true;
        }
        return false;
    }

    /** raw meaning-similarity of two texts in 0..1, or -1 when embeddings are unavailable. */
    public static double similarity(String a, String b) {
        float[] va = safeEmbed(a), vb = safeEmbed(b);
        if (va == null || vb == null) return -1;
        return Embeddings.cosine(va, vb);
    }

    /**
     * Phase 10 robustness (Part 03 §11 L169-177 — a content faculty that errors must degrade, not break the OUTPUT
     * axis): an embedder that THROWS (not merely returns null) is contained here and treated exactly like an
     * unavailable one, so every caller keeps its keyword fallback instead of the fault propagating into the answer
     * path. The production embedder ({@link Embeddings#embed}) already returns null on any failure; this makes Vichar
     * robust to ANY embedder implementation. Reversible/transparent: a well-behaved embedder is unaffected.
     */
    private static float[] safeEmbed(String text) {
        try { return embedder.apply(text); }
        catch (Throwable t) { Fault.note("vichar:embed", t); return null; }
    }

    // A tiny 1-entry memo for the QUERY vector: several meaning-gates in a single turn run on the SAME text
    // (the user's question), so this makes them share ONE embed call instead of one each.
    private static volatile String lastText;
    private static volatile float[] lastVec;

    private static float[] embedQuery(String text) {
        String t = text;
        if (t != null && t.equals(lastText)) return lastVec;
        float[] v = safeEmbed(text);
        if (v != null) { lastText = t; lastVec = v; }
        return v;
    }

    /** cached embed of an anchor/candidate phrase (each embedded once for the life of the process). */
    private static float[] anchor(String phrase) {
        if (phrase == null || phrase.isBlank()) return null;
        float[] c = anchorCache.get(phrase);
        if (c != null) return c;
        float[] v = safeEmbed(phrase);
        if (v != null) anchorCache.put(phrase, v);
        return v;
    }

    // ---- test seam helpers ----
    static void clearCacheForTest() { anchorCache.clear(); lastText = null; lastVec = null; }
}
