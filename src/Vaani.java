import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Vaani (वाणी - "voice/speech") - Vyom's voice agent. Like Netra owns vision, Vaani OWNS voice:
 * the provider pools, health-aware fallback, active-provider tracking, and status. SpeechToText
 * and VoiceOutput are its thin EXECUTORS - each just carries out the single provider call Vaani
 * directs (SpeechToText.callModel / VoiceOutput.callModel).
 *
 * Voice differs from vision in shape, so the pattern is adapted (not copied blindly):
 *   - TWO independent paths: STT pool [groq, local]; TTS pool [kokoro, piper, say].
 *   - SEQUENTIAL fallback, not a parallel race (racing TTS would overlap audio).
 *   - Mostly LOCAL: only Groq-STT is a cloud call (already routed through Kavach); the rest stay
 *     local, so if the internet/Kavach fails entirely, voice still works.
 *   - Prahari does not probe voice providers, so Vaani owns its OWN 3-fail + cooldown hysteresis
 *     for provider selection. It also feeds the one cloud provider's outcome to Prahari.observe
 *     for visibility (like Netra feeds gemini) - it does not extend Prahari's tracking otherwise.
 *
 * Deterministic, thread-safe (volatile active-provider, concurrent health maps), fail-loud (a
 * provider going DOWN is logged), and safe-default (starts on the preferred available provider).
 */
public final class Vaani {

    private static final int  FAIL_THRESHOLD = 3;
    private static final long COOLDOWN_MS    = 20_000;

    private final SpeechToText stt;   // STT executor (may be null in a TTS-only lazy default)
    private final VoiceOutput  tts;   // TTS executor (may be null in an STT-only lazy default)
    private final Prahari prahari;    // visibility only (observe); may be null

    private volatile String activeStt;
    private volatile String activeTts;
    private volatile Consumer<String> log;

    // Vaani-owned health: consecutive failures + cooldown-until, per provider name.
    private final Map<String, Integer> fails   = new ConcurrentHashMap<>();
    private final Map<String, Long>    downTil = new ConcurrentHashMap<>();

    public Vaani(SpeechToText stt, VoiceOutput tts, Prahari prahari) {
        this.stt = stt; this.tts = tts; this.prahari = prahari;
        this.activeStt = defaultStt();
        this.activeTts = defaultTts();
    }

    public void setLog(Consumer<String> l) { this.log = l; }

    // ===================== STT: hear (command utterance) =====================

    /** Transcribe a command utterance: try healthy providers in order, first non-blank wins. */
    public String hear(Path wav) {
        for (String p : sttCandidates()) {
            String text = stt.callModel(p, wav);
            boolean ok = text != null && !text.isBlank();
            record(p, ok);
            if ("groq".equals(p) && prahari != null) prahari.observe("groq-stt", ok, 0);  // visibility only
            if (ok) { activeStt = p; return text; }
        }
        return "";   // nothing transcribed (local is always last in the pool)
    }

    private List<String> sttCandidates() {
        List<String> c = new ArrayList<>();
        if (stt != null && stt.hasGroq() && !down("groq")) c.add("groq");   // cloud (via Kavach), when healthy
        c.add("local");                                                     // local whisper - always the floor
        return c;
    }

    // ===================== TTS: synth (produce a WAV with an engine) =====================

    /**
     * Synthesize {@code text} into {@code wav} using the best healthy WAV engine (kokoro/piper),
     * in order. Returns the engine that succeeded, or null (VoiceOutput then does its `say` floor).
     */
    public String synth(String text, File wav) {
        for (String e : ttsCandidates()) {
            boolean ok = tts.callModel(e, text, wav);
            record(e, ok);
            if (ok) { activeTts = e; return e; }
        }
        return null;
    }

    private List<String> ttsCandidates() {
        List<String> c = new ArrayList<>();
        if (tts != null && tts.hasEngine("kokoro") && !down("kokoro")) c.add("kokoro");
        if (tts != null && tts.hasEngine("piper")  && !down("piper"))  c.add("piper");
        return c;   // if empty, VoiceOutput falls to `say` (its local floor) and calls recordTts
    }

    /** VoiceOutput tells Vaani when it fell through to the `say` floor. */
    public void recordTts(String engine) { activeTts = engine; }

    // ===================== Vaani-owned hysteresis (3-fail + cooldown) =====================

    private void record(String name, boolean ok) {
        if (ok) {
            if (down(name)) emit(name + " recovered");
            fails.put(name, 0); downTil.remove(name);
        } else {
            int f = fails.merge(name, 1, Integer::sum);
            if (f >= FAIL_THRESHOLD && !down(name)) {
                downTil.put(name, System.currentTimeMillis() + COOLDOWN_MS);
                emit(name + " down (" + f + " fails)");
            }
        }
    }

    /** DOWN only during the cooldown window; after it, the provider is retried (self-healing). */
    private boolean down(String name) {
        Long u = downTil.get(name);
        return u != null && System.currentTimeMillis() < u;
    }

    private String defaultStt() { return (stt != null && stt.hasGroq()) ? "groq" : "local"; }
    private String defaultTts() {
        if (tts == null) return "kokoro";
        if (tts.hasEngine("kokoro")) return "kokoro";
        if (tts.hasEngine("piper"))  return "piper";
        return "say";
    }

    // ===================== status surface (fail loud) =====================

    /** OK unless the preferred cloud STT or preferred TTS engine is currently in cooldown-DOWN. */
    public boolean ok() { return !down("groq") && !down("kokoro"); }
    public String activeStt() { return activeStt; }
    public String activeTts() { return activeTts; }

    // ---- read-only introspection for the detail view ----
    public List<String> sttPool() { return List.of("groq", "local"); }
    public List<String> ttsPool() { return List.of("kokoro", "piper", "say"); }
    public int  failCount(String provider) { return fails.getOrDefault(provider, 0); }
    public boolean isDown(String provider)  { return down(provider); }
    /** milliseconds left in this provider's cooldown (0 if not in cooldown). */
    public long cooldownRemainingMs(String provider) {
        Long u = downTil.get(provider);
        return u == null ? 0 : Math.max(0, u - System.currentTimeMillis());
    }

    /** combined chip: "vaani <stt>·<tts>", e.g. "vaani groq·kokoro". */
    public String summary() { return "vaani " + activeStt + "·" + activeTts; }

    private void emit(String line) {
        Consumer<String> l = log;
        if (l != null) l.accept("vaani: " + line);
        else System.out.println("vaani: " + line);
    }
}
