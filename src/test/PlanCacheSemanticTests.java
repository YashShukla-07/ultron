import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Paraphrase reuse in PlanCache (opt-in VYOM_PLANCACHE_SEMANTIC). Two things are proven:
 *   1. the arg-safety GUARD (argsCovered) — pure, no embedder — never lets a plan's concrete referents be replayed
 *      for a request that doesn't contain them;
 *   2. the end-to-end meaning match with an INJECTED deterministic embedder (no Ollama), including that it is OFF by
 *      default, that the floor and the guard both veto a match, and that live-state goals are never matched.
 */
public class PlanCacheSemanticTests {

    static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    private static Step step(String tool, String... kv) {
        java.util.LinkedHashMap<String, Object> m = new java.util.LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return new Step(tool, m);
    }

    // ---- 1) the safety guard, pure --------------------------------------------------------------------------------

    public static void argsCoveredGuard() {
        // a concrete referent present in the new goal → safe
        check("guard: volume plan reusable for a paraphrase that keeps 'volume' + 'up'",
                PlanCache.argsCovered(List.of(step("mac", "action", "volume", "value", "up")),
                        "turn the volume up a bit"));
        // the image subject is NOT in the new goal → unsafe
        check("guard: 'BMW M5' image plan NOT reusable for 'a sunny day'",
                !PlanCache.argsCovered(List.of(step("image.generate", "prompt", "BMW M5")),
                        "create an image of a sunny day"));
        // a different app target → unsafe
        check("guard: open Calculator NOT reusable for 'open safari'",
                !PlanCache.argsCovered(List.of(step("app.open", "name", "Calculator")), "open safari"));
        check("guard: open Calculator reusable for 'please open the calculator now'",
                PlanCache.argsCovered(List.of(step("app.open", "name", "Calculator")), "please open the calculator now"));
        // a multi-word value must appear as a contiguous run
        check("guard: 'apple silicon' run must be contiguous",
                !PlanCache.argsCovered(List.of(step("web.search", "query", "apple silicon")), "news about silicon and apple pie"));
        // a step reference and a bare number are structural, not referents
        check("guard: ${1} and bare numbers are skipped",
                PlanCache.argsCovered(List.of(step("web.fetch", "url", "${1}", "n", "3")), "open the first result"));
        check("guard: empty plan is never covered", !PlanCache.argsCovered(List.of(), "anything"));
    }

    // ---- 2) end-to-end with an injected embedder ------------------------------------------------------------------

    /** a toy embedder: identical strings → identical unit vectors; a fixed set of near-synonyms map close. */
    private static Function<String, float[]> toyEmbedder() {
        return t -> {
            String s = t == null ? "" : t.toLowerCase();
            float[] v = new float[8];
            if (s.contains("volume")) { v[0] = 1f; if (s.contains("up")) v[1] = 0.30f; }      // ≈ for the two volume phrasings
            else if (s.contains("safari")) v[2] = 1f;
            else if (s.contains("calculator")) v[3] = 1f;
            else if (s.contains("image") || s.contains("picture")) { v[4] = 1f; if (s.contains("bmw")) v[5] = 0.3f; }
            else if (s.contains("pause")) { v[7] = 0.70f; v[1] = 0.714f; } // ≈0.70 cosine to "play music": below floor
            else if (s.contains("music")) { v[7] = 1f; }
            else v[6] = 1f;
            // normalise
            double n = 0; for (float x : v) n += x * x; n = Math.sqrt(n);
            if (n > 0) for (int i = 0; i < v.length; i++) v[i] /= (float) n;
            return v;
        };
    }

    public static void endToEnd() throws Exception {
        Function<String, float[]> saved = Vichar.embedder;
        String flag = System.getProperty("VYOM_PLANCACHE_SEMANTIC");
        Path f = Files.createTempFile("plancache-sem", ".txt");
        try {
            Vichar.embedder = toyEmbedder();
            Vichar.clearCacheForTest();
            PlanCache pc = new PlanCache(f);
            pc.reinforce("volume up", List.of(step("mac", "action", "volume", "value", "up")));
            pc.reinforce("create a image of bmw m5", List.of(step("image.generate", "prompt", "BMW M5")));
            pc.reinforce("play music", List.of(step("youtube.play", "query", "music")));

            // OFF by default: a paraphrase misses
            System.clearProperty("VYOM_PLANCACHE_SEMANTIC");
            check("e2e: OFF by default → paraphrase miss", pc.get("turn the volume up a bit") == null);

            // ON: a safe paraphrase reuses the volume plan
            System.setProperty("VYOM_PLANCACHE_SEMANTIC", "1");
            List<Step> hit = pc.get("turn the volume up a bit");
            check("e2e: ON → safe paraphrase reuses the volume plan",
                    hit != null && hit.size() == 1 && "mac".equals(hit.get(0).tool()));

            // ON but the guard vetoes: 'picture of a ferrari' is near the image plan in meaning, but 'BMW M5' isn't in it
            check("e2e: ON → guard vetoes a different image subject",
                    pc.get("make a picture of a ferrari") == null);

            // ON but below the floor: an unrelated goal does not match
            check("e2e: ON → unrelated goal no match", pc.get("what is the capital of france") == null);

            // ON, arg IS covered ('music' present) but below the floor → the FLOOR vetoes an antonym paraphrase
            check("e2e: ON → floor vetoes 'pause the music' (arg covered, opposite verb)",
                    pc.get("pause the music") == null);

            // a live-state goal is never matched
            check("e2e: ON → live-state goal never matched", pc.get("am i charging right now") == null);

            // exact hit still wins and is unaffected by the flag
            check("e2e: exact hit still returned", pc.get("volume up") != null);
        } finally {
            Vichar.embedder = saved;
            Vichar.clearCacheForTest();
            if (flag == null) System.clearProperty("VYOM_PLANCACHE_SEMANTIC");
            else System.setProperty("VYOM_PLANCACHE_SEMANTIC", flag);
            Files.deleteIfExists(f);
        }
    }
}
