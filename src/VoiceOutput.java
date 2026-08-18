import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.io.File;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleConsumer;

/**
 * VoiceOutput - lets Vyom speak.
 *
 * Prefers a fully portable, self-owned path: Piper (in the ~/vyom-piper venv)
 * synthesizes a WAV, which is played back with Java Sound - no macOS tools. If
 * Piper isn't set up, it falls back to macOS `say` + `afplay`. Either way the
 * caller gets the exact audio duration up front (onStart) so the typed text can
 * be paced to the voice.
 */
public class VoiceOutput {

    private static final String RATE = "170";   // words/min for the `say` engine (calm pace)

    private volatile Process current;                    // say/afplay/piper subprocess
    private volatile SourceDataLine playLine;            // Java Sound playback (Piper path)

    private final boolean usePiper;
    private final String piperPy, piperVoice;
    private final String piperSpeed;                     // Piper --length-scale (higher = slower)
    private final String voice;                          // `say` voice (fallback)

    public VoiceOutput() {
        String[] pp = resolvePiper();
        // VYOM_TTS=say (or mac/macos) forces the macOS `say` engine over Piper - e.g. for the
        // Indian-English voices (Aman/Rishi/Veena) that Piper doesn't have.
        String tts = Env.get("VYOM_TTS");
        boolean forceSay = tts != null && (tts.equalsIgnoreCase("say")
                || tts.equalsIgnoreCase("mac") || tts.equalsIgnoreCase("macos"));
        this.usePiper = pp != null && !forceSay;
        this.piperPy = pp != null ? pp[0] : null;
        this.piperVoice = pp != null ? pp[1] : null;
        String sp = Env.get("VYOM_VOICE_SPEED");         // override if you want to tune the pace
        this.piperSpeed = (sp != null && !sp.isBlank()) ? sp : "1.18";   // ~18% slower than default
        this.voice = resolveVoice();
    }

    public interface SpeechListener { void onSpeakStart(); void onSpeakEnd(); }
    private SpeechListener listener;
    public void setSpeechListener(SpeechListener l) { this.listener = l; }

    /** preload the engine so the first reply isn't slow (Piper loads its model; say cold-starts). */
    public void warmUp() {
        new Thread(() -> {
            try {
                if (usePiper) { File w = File.createTempFile("vyom-warm", ".wav"); piperSynth("Ready", w); w.delete(); }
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
                if (usePiper) {
                    wav = File.createTempFile("vyom-piper", ".wav");
                    boolean ok = piperSynth(spoken, wav);
                    double dur = ok ? wavDurationMs(wav) : 0;
                    if (listener != null) listener.onSpeakStart();
                    if (onStart != null) onStart.accept(dur);
                    if (ok) playWav(wav);
                } else {
                    wav = File.createTempFile("vyom-say", ".aiff");
                    List<String> gen = new ArrayList<>(List.of("say", "-r", RATE, "-o", wav.getPath()));
                    if (voice != null) { gen.add("-v"); gen.add(voice); }
                    gen.add(spoken);
                    new ProcessBuilder(gen).redirectErrorStream(true).start().waitFor();
                    double dur = sayDurationMs(wav);
                    if (listener != null) listener.onSpeakStart();
                    if (onStart != null) onStart.accept(dur);
                    current = new ProcessBuilder("afplay", wav.getPath()).redirectErrorStream(true).start();
                    current.waitFor();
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
                if (usePiper) {
                    wav = File.createTempFile("vyom-piper-q", ".wav");
                    if (piperSynth(spoken, wav)) playWav(wav);
                } else {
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

    private static double wavDurationMs(File f) {
        try (AudioInputStream in = AudioSystem.getAudioInputStream(f)) {
            long frames = in.getFrameLength();
            float rate = in.getFormat().getFrameRate();
            if (frames > 0 && rate > 0) return frames / rate * 1000.0;
        } catch (Exception ignored) {}
        return 0;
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
