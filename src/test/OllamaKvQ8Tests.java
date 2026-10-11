import java.util.HashMap;
import java.util.Map;

/**
 * VYOM_OLLAMA_KV_Q8 — an ollama server Vyom itself starts gets an 8-bit KV cache (+ flash attention). Flag off must
 * produce exactly the old server env. Pure (OllamaManager.serverEnv fills a map); nothing is launched, and an
 * already-running (user) server is never given any env. No lambdas / no zero-arg helpers.
 */
public class OllamaKvQ8Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static String set(String key, String v) {
        String prev = System.getProperty(key);
        if (v == null) System.clearProperty(key); else System.setProperty(key, v);
        return prev;
    }

    static Map<String, String> envWith(String kv) {
        String prev = set("VYOM_OLLAMA_KV_Q8", kv), prevMax = set("VYOM_OLLAMA_MAX_LOADED", null);
        try { Map<String, String> m = new HashMap<>(); OllamaManager.serverEnv(m); return m; }
        finally { set("VYOM_OLLAMA_KV_Q8", prev); set("VYOM_OLLAMA_MAX_LOADED", prevMax); }
    }

    public static void default_on_sets_q8_kv_and_flash_attention() {
        Map<String, String> m = envWith(null);
        check("KV q8: default ON", "q8_0".equals(m.get("OLLAMA_KV_CACHE_TYPE")) && "1".equals(m.get("OLLAMA_FLASH_ATTENTION")));
        check("KV q8: keeps the old keep-alive + max-loaded", "5m".equals(m.get("OLLAMA_KEEP_ALIVE")) && "2".equals(m.get("OLLAMA_MAX_LOADED_MODELS")));
    }

    public static void off_is_exactly_the_old_env() {
        for (String v : new String[]{"0", "off", "false", "no"}) {
            Map<String, String> m = envWith(v);
            check("KV q8 '" + v + "' ⇒ exactly the old env",
                    m.equals(Map.of("OLLAMA_KEEP_ALIVE", "5m", "OLLAMA_MAX_LOADED_MODELS", "2")));
        }
    }

    public static void max_loaded_dial_still_honoured() {
        String prev = set("VYOM_OLLAMA_MAX_LOADED", "1");
        try {
            Map<String, String> m = new HashMap<>(); OllamaManager.serverEnv(m);
            check("VYOM_OLLAMA_MAX_LOADED still overrides", "1".equals(m.get("OLLAMA_MAX_LOADED_MODELS")));
        } finally { set("VYOM_OLLAMA_MAX_LOADED", prev); }
    }
}
