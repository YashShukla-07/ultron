import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * SemanticIndex - semantic memory recall (docs/JARVIS-ROADMAP.md #4). Ranks stored facts by MEANING (cosine
 * similarity of {@link Embeddings} vectors) instead of raw word overlap, so "what browser do I use" can
 * surface "User prefers Safari" even with no shared words. Vectors are cached on disk keyed by the exact
 * fact text, so each fact is embedded once ever, not once per turn.
 *
 * It is a pure accelerator: {@link #topK} returns null whenever embeddings are unavailable or any needed
 * embedding fails, and {@link Memory} then falls back to lexical {@link Relevance} - so the app behaves
 * exactly as before when no embedding model is installed.
 */
public final class SemanticIndex {

    private static final int WARM_BATCH = 24;   // max facts to embed inline; more than this warms in background

    private final Path cacheFile;
    private final Map<String, float[]> cache = new HashMap<>();

    private String lastGoal;          // one-entry memo so a multi-step turn doesn't re-embed the same goal
    private float[] lastGoalVec;
    private volatile boolean warming; // a background warm pass is in flight

    public SemanticIndex(Path cacheFile) {
        this.cacheFile = cacheFile;
        load();
    }

    /**
     * The {@code k} facts most semantically similar to the goal, best first - or null if semantic ranking
     * isn't available right now (no embed model, or an embedding call failed), signalling the caller to fall
     * back to lexical retrieval.
     */
    public synchronized List<String> topK(String goal, List<String> facts, int k) {
        if (facts == null || facts.isEmpty()) return null;
        float[] q = goalVector(goal);
        if (q == null) return null;                     // embeddings unavailable -> lexical fallback

        // If a lot of facts still need embedding, don't pay for it on this (hot) planning turn: warm the
        // cache in the background and serve lexical this once. By a later turn the cache is hot and semantic.
        int missing = 0;
        for (String f : facts) if (!cache.containsKey(f)) missing++;
        if (missing > WARM_BATCH) { warmAsync(new ArrayList<>(facts)); return null; }

        boolean dirty = false;
        List<double[]> scored = new ArrayList<>();      // [index, score]
        for (int i = 0; i < facts.size(); i++) {
            float[] fv = cache.get(facts.get(i));
            if (fv == null) {
                fv = Embeddings.embed(facts.get(i));
                if (fv == null) return null;            // a fact failed to embed -> bail to lexical, cleanly
                cache.put(facts.get(i), fv);
                dirty = true;
            }
            scored.add(new double[]{i, Embeddings.cosine(q, fv)});
        }
        scored.sort((a, b) -> Double.compare(b[1], a[1]));

        List<String> out = new ArrayList<>();
        for (int i = 0; i < Math.min(k, scored.size()); i++) out.add(facts.get((int) scored.get(i)[0]));

        if (dirty) { pruneTo(facts); save(); }
        return out;
    }

    private float[] goalVector(String goal) {
        if (goal.equals(lastGoal) && lastGoalVec != null) return lastGoalVec;
        float[] v = Embeddings.embed(goal);
        if (v != null) { lastGoal = goal; lastGoalVec = v; }
        return v;
    }

    /** embed any not-yet-cached facts on a background daemon so the hot planning path never blocks on it. */
    private void warmAsync(List<String> facts) {
        if (warming) return;
        warming = true;
        Thread t = new Thread(() -> {
            try {
                boolean dirty = false;
                for (String f : facts) {
                    synchronized (this) { if (cache.containsKey(f)) continue; }
                    float[] v = Embeddings.embed(f);
                    if (v == null) break;               // model went away - stop; we'll retry a later turn
                    synchronized (this) { cache.put(f, v); }
                    dirty = true;
                }
                if (dirty) synchronized (this) { pruneTo(facts); save(); }
            } finally {
                warming = false;
            }
        }, "vyom-semantic-warm");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** drop cached vectors for facts that no longer exist, so the cache can't grow without bound. */
    private void pruneTo(List<String> facts) {
        if (cache.size() <= facts.size() * 3) return;   // only bother when it has drifted well past the live set
        cache.keySet().retainAll(new java.util.HashSet<>(facts));
    }

    private void load() {
        if (!Files.exists(cacheFile)) return;
        try {
            for (String line : Files.readAllLines(cacheFile)) {
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                try {
                    String fact = new String(Base64.getDecoder().decode(line.substring(0, tab)), StandardCharsets.UTF_8);
                    String[] nums = line.substring(tab + 1).split(",");
                    float[] v = new float[nums.length];
                    for (int i = 0; i < v.length; i++) v[i] = Float.parseFloat(nums[i]);
                    cache.put(fact, v);
                } catch (Exception ignored) {}
            }
        } catch (IOException e) {
            System.out.println("  semantic cache load failed: " + e.getMessage());
        }
    }

    private void save() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, float[]> e : cache.entrySet()) {
                sb.append(Base64.getEncoder().encodeToString(e.getKey().getBytes(StandardCharsets.UTF_8))).append("\t");
                float[] v = e.getValue();
                for (int i = 0; i < v.length; i++) { if (i > 0) sb.append(","); sb.append(v[i]); }
                sb.append("\n");
            }
            AppDirs.writeAtomic(cacheFile, sb.toString());
        } catch (IOException e) {
            System.out.println("  semantic cache save failed: " + e.getMessage());
        }
    }
}
