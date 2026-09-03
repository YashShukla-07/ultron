import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Vaani (वाणी - "voice/speech") - Vyom's voice agent. Owns the full stack:
 *
 *   listen  VaaniEar + VoiceDsp (portable AEC/NS/AGC, no macOS Voice Processing)
 *           + EarVad + SmartTurn + barge-in + session follow-up
 *   STT     pool [groq, ear, local]  — Groq Whisper, faster-whisper/Moonshine sidecar, whisper.cpp
 *   TTS     pool [kokoro, piper, espeak] — no macOS say / Voice Processing
 *
 * SpeechToText and VoiceOutput are thin EXECUTORS. Prahari does not probe voice
 * providers; Vaani owns 3-fail + cooldown hysteresis and reports groq-stt to Prahari
 * for visibility. The ear sidecar is optional — without ~/vyom-ear, Groq + local
 * whisper + Kokoro still run.
 */
public final class Vaani {

    private static final int  FAIL_THRESHOLD = 3;
    private static final long COOLDOWN_MS    = 20_000;

    private final SpeechToText stt;
    private final VoiceOutput  tts;
    private final Prahari prahari;

    private volatile String activeStt;
    private volatile String activeTts;
    private volatile String spoken = "";
    private volatile Consumer<String> log;

    public enum Phase { LISTEN, PROCESS, SPEAK, FLUSH }
    private volatile Phase phase = Phase.LISTEN;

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
        return hearScored(wav).text;
    }

    public SttHit hearScored(Path wav) {
        for (String p : sttCandidates()) {
            SttHit hit = stt.callScored(p, wav);
            boolean ok = hit != null && !hit.blank();
            record(p, ok);
            if ("groq".equals(p) && prahari != null) prahari.observe("groq-stt", ok, 0);
            if (ok) { activeStt = p; return hit; }
        }
        return SttHit.NONE;
    }

    public SttHit hearPcm(byte[] pcm) {
        if (stt == null || !stt.hasEar() || down("ear")) return SttHit.NONE;
        SttHit hit = stt.pcm(pcm);
        if (hit != null && !hit.blank()) { activeStt = "ear"; }
        return hit == null ? SttHit.NONE : hit;
    }

    public void resetPcm() { if (stt != null) stt.resetPcm(); }

    /**
     * Fast local-only listen (wake / barge-in). Never hits Groq — continuous mic audio
     * stays on-device. Prefers the ear sidecar (Moonshine / faster-whisper tiny), else
     * whisper.cpp tiny. Empty is not a failure (silence).
     */
    public String hearWake(Path wav) {
        if (stt != null && stt.hasEar() && !down("ear")) {
            if (earHas("wake-onnx")) {
                String k = stt.callModel("ear-kws", wav);
                if (k != null && k.strip().equals("1")) return "vyom";
            }
            String t = stt.callModel("ear-stream", wav);
            if (t != null && !t.isBlank()) { activeStt = "ear"; return t.toLowerCase().strip(); }
            t = stt.callModel("ear-wake", wav);
            if (t != null && !t.isBlank()) { activeStt = "ear"; return t.toLowerCase().strip(); }
        }
        if (stt == null) return "";
        return stt.transcribe(wav, "Vyom", true).toLowerCase().strip();
    }

    private List<String> sttCandidates() {
        List<String> c = new ArrayList<>();
        if (stt != null && stt.hasGroq() && !down("groq")) c.add("groq");
        if (stt != null && stt.hasEar()  && !down("ear"))  c.add("ear");
        c.add("local");
        return c;
    }

    // ===================== TTS: synth =====================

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
        if (tts != null && tts.hasEngine("qwen")   && !down("qwen"))   c.add("qwen");
        if (tts != null && tts.hasEngine("piper")  && !down("piper"))  c.add("piper");
        if (tts != null && tts.hasEngine("espeak") && !down("espeak")) c.add("espeak");
        return c;
    }

    public void recordTts(String engine) { activeTts = engine; }

    /** last TTS utterance, used to drop acoustic echo of ourselves. */
    public void setSpoken(String text) { this.spoken = text == null ? "" : text; }
    public String spoken() { return spoken; }
    public boolean isEcho(String heard) { return VaaniLex.isEcho(heard, spoken); }
    public void setPhase(Phase p) { if (p != null) phase = p; }
    public Phase phase() { return phase; }
    public String dspSummary() { return VoiceDsp.I.summary() + " · smart-turn"; }

    private volatile long vadAt, sttMs, ttfaMs;
    public void markVad() { vadAt = System.currentTimeMillis(); }
    public void markStt() {
        if (vadAt > 0) sttMs = Math.max(0, System.currentTimeMillis() - vadAt);
    }
    public void markTtfa() {
        if (vadAt > 0) ttfaMs = Math.max(0, System.currentTimeMillis() - vadAt);
        else if (sttMs > 0) ttfaMs = sttMs;
    }
    public String latencyHud() {
        return "vad→stt " + sttMs + "ms · first-audio " + ttfaMs + "ms";
    }

    public void parkSpeak() { if (tts != null) tts.park(); }
    public void resumeSpeak() { if (tts != null) tts.resume(); }
    public boolean earHas(String engine) {
        String e = earEngines();
        return e != null && e.toLowerCase().contains(engine.toLowerCase());
    }
    public SmartTurn.Decision earTurn(String text, int silenceMs) {
        if (stt != null && stt.hasEar() && !down("ear")) {
            String r = stt.earOp("turn", text, silenceMs);
            if ("WAIT".equalsIgnoreCase(r)) return SmartTurn.Decision.WAIT;
            if ("END".equalsIgnoreCase(r)) return SmartTurn.Decision.END;
        }
        return SmartTurn.decide(text, silenceMs);
    }

    // ===================== hysteresis =====================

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

    private boolean down(String name) {
        Long u = downTil.get(name);
        return u != null && System.currentTimeMillis() < u;
    }

    private String defaultStt() {
        if (stt != null && stt.hasGroq()) return "groq";
        if (stt != null && stt.hasEar())  return "ear";
        return "local";
    }
    private String defaultTts() {
        if (tts == null) return "kokoro";
        if (tts.hasEngine("kokoro")) return "kokoro";
        if (tts.hasEngine("qwen"))   return "qwen";
        if (tts.hasEngine("piper"))  return "piper";
        if (tts.hasEngine("espeak")) return "espeak";
        return "none";
    }

    // ===================== status =====================

    public boolean ok() { return !down(activeStt) && !down(activeTts); }
    public String activeStt() { return activeStt; }
    public String activeTts() { return activeTts; }

    public List<String> sttPool() { return List.of("groq", "ear", "local"); }
    public List<String> ttsPool() { return List.of("kokoro", "qwen", "piper", "espeak"); }

    public void duck(boolean on) { if (tts != null) tts.setDuck(on); }
    public int  failCount(String provider) { return fails.getOrDefault(provider, 0); }
    public boolean isDown(String provider)  { return down(provider); }
    public long cooldownRemainingMs(String provider) {
        Long u = downTil.get(provider);
        return u == null ? 0 : Math.max(0, u - System.currentTimeMillis());
    }

    public boolean earPresent() { return stt != null && stt.hasEar(); }
    public String earEngines() { return stt == null ? "" : stt.earEngines(); }

    public String summary() { return "vaani " + activeStt + "·" + activeTts; }

    private void emit(String line) {
        Consumer<String> l = log;
        if (l != null) l.accept("vaani: " + line);
        else System.out.println("vaani: " + line);
    }
}
