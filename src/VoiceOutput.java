import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * VoiceOutput - lets Vyom speak, fully self-owned (no macOS voices by default).
 *
 * Engine priority (highest quality first), each a local, portable option:
 *   1. Kokoro  - near-neural quality, run as a PERSISTENT daemon (model loaded once,
 *                held warm) in the ~/vyom-kokoro venv. Best sounding.
 *   2. Piper   - the ~/vyom-piper venv; solid and light.
 *   3. macOS `say` - last-resort fallback, or forced with VYOM_TTS=say.
 * Kokoro/Piper synth to a WAV that Java Sound plays; if synth fails at runtime it
 * falls through to the next engine, so voice never breaks. The caller gets the exact
 * audio duration up front (onStart) so the typed text can be paced to the voice.
 *
 * Env: VYOM_TTS (say|mac|piper|kokoro to force one), VYOM_KOKORO_VOICE (default
 * am_michael), VYOM_KOKORO_SPEED (default 0.95), VYOM_VOICE_SPEED (Piper length-scale),
 * VYOM_VOICE (the `say` voice).
 */
public class VoiceOutput {

    private static final String RATE = "170";   // words/min for the `say` engine

    private volatile Process current;                    // say/afplay subprocess
    private volatile SourceDataLine playLine;            // Java Sound playback

    // ---- Kokoro (persistent daemon) ----
    private final boolean useKokoro;
    private final String kokoroPy, kokoroScript, kokoroVoice, kokoroSpeed;
    private Process kokoroProc;
    private BufferedWriter kokoroIn;
    private BufferedReader kokoroOut;
    private final Object kokoroLock = new Object();

    // ---- Piper / say ----
    private final boolean usePiper;
    private final String piperPy, piperVoice, piperSpeed;
    private final String voice;                          // `say` voice (fallback)

    public VoiceOutput() {
        String tts = Env.get("VYOM_TTS");
        boolean forceSay   = eq(tts, "say") || eq(tts, "mac") || eq(tts, "macos");
        boolean forcePiper = eq(tts, "piper");
        boolean forceKokoro = eq(tts, "kokoro");

        String[] kk = forceSay || forcePiper ? null : resolveKokoro();
        this.useKokoro = kk != null;
        this.kokoroPy = kk != null ? kk[0] : null;
        this.kokoroScript = kk != null ? kk[1] : null;
        String kv = Env.get("VYOM_KOKORO_VOICE");
        this.kokoroVoice = (kv != null && !kv.isBlank()) ? kv : "am_michael";
        String ks = Env.get("VYOM_KOKORO_SPEED");
        this.kokoroSpeed = (ks != null && !ks.isBlank()) ? ks : "0.95";   // slightly slower = clearer

        String[] pp = (forceSay || (forceKokoro && useKokoro)) ? null : resolvePiper();
        this.usePiper = pp != null;
        this.piperPy = pp != null ? pp[0] : null;
        this.piperVoice = pp != null ? pp[1] : null;
        String sp = Env.get("VYOM_VOICE_SPEED");
        this.piperSpeed = (sp != null && !sp.isBlank()) ? sp : "1.18";

        this.voice = resolveVoice();
        // never leave the Kokoro daemon orphaned if the JVM is killed (stdin EOF also stops it)
        if (useKokoro) Runtime.getRuntime().addShutdownHook(new Thread(this::killKokoro));
    }

    private static boolean eq(String a, String b) { return a != null && a.equalsIgnoreCase(b); }

    // Vaani OWNS TTS engine selection/fallback; VoiceOutput only executes what it directs, and keeps
    // all playback/timing/listener logic. Injected by VyomUI; lazily defaulted so TTS never breaks.
    private Vaani vaani;
    public void setVaani(Vaani v) { this.vaani = v; }
    private Vaani vaani() { if (vaani == null) vaani = new Vaani(null, this, null); return vaani; }

    /** which WAV engines are available here (say is the always-present local floor, not a wav engine). */
    boolean hasEngine(String name) {
        if ("kokoro".equals(name)) return useKokoro;
        if ("piper".equals(name)) return usePiper;
        return "say".equals(name);
    }

    /** EXECUTOR: synth text into wav with the ONE engine Vaani directs. true if a WAV was produced. */
    boolean callModel(String engine, String text, File wav) {
        if ("kokoro".equals(engine)) return kokoroSynth(text, wav);
        if ("piper".equals(engine)) return piperSynth(text, wav);
        return false;
    }

    public interface SpeechListener { void onSpeakStart(); void onSpeakEnd(); }
    private SpeechListener listener;
    public void setSpeechListener(SpeechListener l) { this.listener = l; }

    /** preload the engine so the first reply isn't slow (Kokoro/Piper load their model). */
    public void warmUp() {
        new Thread(() -> {
            try {
                if (useKokoro) { synchronized (kokoroLock) { ensureKokoro(); } }
                else if (usePiper) { File w = File.createTempFile("vyom-warm", ".wav"); piperSynth("Ready", w); w.delete(); }
                else {
                    List<String> cmd = new ArrayList<>(List.of("say", "-r", RATE));
                    if (voice != null) { cmd.add("-v"); cmd.add(voice); }
                    cmd.add(" ");
                    new ProcessBuilder(cmd).redirectErrorStream(true).start().waitFor();
                }
            } catch (Exception ignored) {}
        }, "vyom-voice-warmup").start();
    }

    public void speak(String text) { speak(text, null); }

    /**
     * Speak text aloud (non-blocking), in step with the typed text: synthesize to a
     * WAV, read its exact duration, fire onStart(durationMs) as playback begins.
     */
    public void speak(String text, DoubleConsumer onStart) {
        String spoken = cleanForSpeech(text);
        if (spoken.isBlank()) { if (onStart != null) onStart.accept(0); return; }
        stop();
        new Thread(() -> {
            File wav = null;
            try {
                wav = (useKokoro || usePiper) ? File.createTempFile("vyom-tts", ".wav") : null;
                boolean wavOk = wav != null && vaani().synth(spoken, wav) != null;   // Vaani picks the engine
                if (wavOk) {
                    double dur = wavDurationMs(wav);
                    if (listener != null) listener.onSpeakStart();
                    if (onStart != null) onStart.accept(dur);
                    playWav(wav);
                } else {
                    vaani().recordTts("say");
                    saySpeak(spoken, onStart);   // no wav engine, or synth failed -> macOS say floor
                }
            } catch (Exception ignored) {
            } finally {
                current = null;
                if (wav != null) try { wav.delete(); } catch (Exception ignored) {}
                if (listener != null) listener.onSpeakEnd();
            }
        }, "vyom-voice-output").start();
    }

    /** quick speech for short cues (the wake ack). */
    public void speakQuick(String text) {
        String spoken = cleanForSpeech(text);
        if (spoken.isBlank()) return;
        stop();
        new Thread(() -> {
            File wav = null;
            try {
                if (listener != null) listener.onSpeakStart();
                wav = (useKokoro || usePiper) ? File.createTempFile("vyom-tts-q", ".wav") : null;
                if (wav != null && vaani().synth(spoken, wav) != null) {
                    playWav(wav);
                } else {
                    vaani().recordTts("say");
                    List<String> cmd = new ArrayList<>(List.of("say", "-r", RATE));
                    if (voice != null) { cmd.add("-v"); cmd.add(voice); }
                    cmd.add(spoken);
                    current = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                    current.waitFor();
                }
            } catch (Exception ignored) {
            } finally {
                current = null;
                if (wav != null) try { wav.delete(); } catch (Exception ignored) {}
                if (listener != null) listener.onSpeakEnd();
            }
        }, "vyom-voice-quick").start();
    }

    public void stop() {
        if (current != null) { current.destroy(); current = null; }
        SourceDataLine l = playLine; playLine = null;
        if (l != null) { try { l.stop(); l.flush(); l.close(); } catch (Exception ignored) {} }
        // note: the Kokoro daemon is intentionally left running (kept warm)
    }

    // ---- Kokoro (persistent daemon) ----
    private boolean kokoroSynth(String text, File wav) {
        synchronized (kokoroLock) {
            try {
                if (!ensureKokoro()) return false;
                String req = "{\"text\":\"" + jsonEsc(text) + "\",\"voice\":\"" + kokoroVoice
                           + "\",\"speed\":" + kokoroSpeed + ",\"out\":\"" + jsonEsc(wav.getPath()) + "\"}";
                kokoroIn.write(req); kokoroIn.write("\n"); kokoroIn.flush();
                String line;
                while ((line = kokoroOut.readLine()) != null) {
                    if (line.startsWith("OK"))  return wav.length() > 0;
                    if (line.startsWith("ERR")) return false;
                }
                return false;   // daemon closed its output
            } catch (Exception e) {
                killKokoro();    // restart cleanly next time
                return false;
            }
        }
    }

    /** ensure the daemon is up and has loaded its model (waits for READY). Call under kokoroLock. */
    private boolean ensureKokoro() {
        if (kokoroProc != null && kokoroProc.isAlive()) return true;
        killKokoro();
        try {
            Process p = new ProcessBuilder(kokoroPy, kokoroScript)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            BufferedReader out = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8));
            BufferedWriter in = new BufferedWriter(new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8));
            String line;
            while ((line = out.readLine()) != null) { if (line.startsWith("READY")) break; }
            if (line == null) { p.destroy(); return false; }
            kokoroProc = p; kokoroIn = in; kokoroOut = out;
            return true;
        } catch (Exception e) {
            killKokoro();
            return false;
        }
    }

    private void killKokoro() {
        if (kokoroProc != null) { try { kokoroProc.destroyForcibly(); } catch (Exception ignored) {} }
        kokoroProc = null; kokoroIn = null; kokoroOut = null;
    }

    private static String jsonEsc(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ").replace("\r", " ").replace("\t", " ");
    }

    // ---- Piper (portable) ----
    private boolean piperSynth(String text, File wav) {
        try {
            Process p = new ProcessBuilder(piperPy, "-m", "piper", "-m", piperVoice,
                        "--length-scale", piperSpeed, "-f", wav.getPath())
                    .redirectErrorStream(true).start();
            try (OutputStreamWriter w = new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8)) {
                w.write(text); w.flush();
            }
            p.getInputStream().readAllBytes();   // drain so it doesn't block
            p.waitFor();
            return wav.length() > 0;
        } catch (Exception e) { return false; }
    }

    private void playWav(File f) throws Exception {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
            AudioFormat fmt = in.getFormat();
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
            SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
            line.open(fmt); line.start();
            playLine = line;
            byte[] buf = new byte[4096]; int n;
            while ((n = in.read(buf)) != -1) {
                if (playLine != line) break;   // stopped
                line.write(buf, 0, n);
            }
            if (playLine == line) { line.drain(); playLine = null; }
            line.stop(); line.close();
        }
    }

    /** macOS `say` playback path (fallback or VYOM_TTS=say). */
    private void saySpeak(String spoken, DoubleConsumer onStart) throws Exception {
        File aiff = File.createTempFile("vyom-say", ".aiff");
        try {
            List<String> gen = new ArrayList<>(List.of("say", "-r", RATE, "-o", aiff.getPath()));
            if (voice != null) { gen.add("-v"); gen.add(voice); }
            gen.add(spoken);
            new ProcessBuilder(gen).redirectErrorStream(true).start().waitFor();
            double dur = sayDurationMs(aiff);
            if (listener != null) listener.onSpeakStart();
            if (onStart != null) onStart.accept(dur);
            current = new ProcessBuilder("afplay", aiff.getPath()).redirectErrorStream(true).start();
            current.waitFor();
        } finally {
            try { aiff.delete(); } catch (Exception ignored) {}
        }
    }

    private static double wavDurationMs(File f) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
            long frames = in.getFrameLength();
            float rate = in.getFormat().getFrameRate();
            if (frames > 0 && rate > 0) return frames / rate * 1000.0;
        } catch (Exception ignored) {}
        return 0;
    }

    private static String[] resolveKokoro() {
        String home = System.getProperty("user.home");
        File py = new File(home, "vyom-kokoro/bin/python");
        File script = new File(home, "vyom-kokoro/kokoro_daemon.py");
        File model = new File(home, "vyom-kokoro/kokoro-v1.0.onnx");
        File voices = new File(home, "vyom-kokoro/voices-v1.0.bin");
        if (py.canExecute() && script.isFile() && model.isFile() && voices.isFile())
            return new String[]{ py.getPath(), script.getPath() };
        return null;
    }

    private static String[] resolvePiper() {
        String home = System.getProperty("user.home");
        File py = new File(home, "vyom-piper/bin/python");
        if (!py.canExecute()) return null;
        File[] onnx = new File(home, "vyom-piper/voices").listFiles((d, n) -> n.endsWith(".onnx"));
        if (onnx == null || onnx.length == 0) return null;
        String env = Env.get("VYOM_PIPER_VOICE");
        String voicePath;
        if (env != null && new File(env).isFile()) {
            voicePath = env;                       // explicit override wins
        } else {
            // prefer the most natural model available: a "-high" voice, else "-medium", else any
            File best = onnx[0];
            for (File f : onnx) if (f.getName().contains("-high"))   { best = f; break; }
            if (!best.getName().contains("-high"))
                for (File f : onnx) if (f.getName().contains("-medium")) { best = f; break; }
            voicePath = best.getPath();
        }
        return new String[]{ py.getPath(), voicePath };
    }

    // ---- macOS `say` fallback ----
    private static double sayDurationMs(File f) {
        try {
            Process p = new ProcessBuilder("afinfo", f.getPath()).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            p.waitFor();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("estimated duration:\\s*([0-9.]+)").matcher(out);
            if (m.find()) return Double.parseDouble(m.group(1)) * 1000.0;
        } catch (Exception ignored) {}
        return 0;
    }

    private static String resolveVoice() {
        java.util.Set<String> have = installedVoices();
        String env = Env.get("VYOM_VOICE");
        if (env != null && !env.isBlank() && have.contains(env)) return env;
        for (String v : new String[]{"Daniel", "Rishi", "Aman", "Tom", "Alex", "Fred"})
            if (have.contains(v)) return v;
        return null;
    }

    private static java.util.Set<String> installedVoices() {
        java.util.Set<String> s = new java.util.HashSet<>();
        try {
            Process p = new ProcessBuilder("say", "-v", "?").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            p.waitFor();
            for (String line : out.split("\n")) {
                String name = line.split("\\s{2,}")[0].trim();
                int par = name.indexOf(" (");
                if (par > 0) name = name.substring(0, par);
                if (!name.isEmpty()) s.add(name);
            }
        } catch (Exception ignored) {}
        return s;
    }

    /** make text sound natural aloud: no markdown symbols, no raw URLs/paths. */
    static String cleanForSpeech(String text) {
        if (text == null) return "";
        return text.replaceAll("https?://\\S+", " a link ")
                   .replaceAll("(?:~|/Users)/\\S+", " ")
                   .replaceAll("[*_`#>|]", " ")
                   .replaceAll("\\s+", " ")
                   .strip();
    }
}
