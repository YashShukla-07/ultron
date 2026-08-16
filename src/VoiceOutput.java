

/**
 * VoiceOutput - lets Vyom speak. Uses the macOS `say` command (offline, built-in).
 * Kept separate so the speaking mechanism can be swapped (e.g. a cloud TTS) without
 * touching the orb or HUD.
 *
 * Wiring: when Vyom produces a response, the app calls speak(text). The orb's
 * SPEAKING behavior should be triggered alongside so the orb flares while talking.
 */
public class VoiceOutput {

    private volatile Process current;
    private final String voice;              // a natural voice if one is installed, else null (system default)
    private static final String RATE = "180"; // words/min - natural, unhurried

    public VoiceOutput() { this.voice = resolveVoice(); }

    /**
     * Pre-load the voice so the first real reply doesn't pay `say`'s cold-start
     * (which otherwise makes the voice lag well behind the typed text). Speaks a
     * single space (silent) in the background once at startup.
     */
    public void warmUp() {
        new Thread(() -> {
            try {
                java.util.List<String> cmd = new java.util.ArrayList<>(java.util.List.of("say", "-r", RATE));
                if (voice != null) { cmd.add("-v"); cmd.add(voice); }
                cmd.add(" ");
                new ProcessBuilder(cmd).redirectErrorStream(true).start().waitFor();
            } catch (Exception ignored) {}
        }, "vyom-voice-warmup").start();
    }

    public interface SpeechListener {
        void onSpeakStart();
        void onSpeakEnd();
    }
    private SpeechListener listener;
    public void setSpeechListener(SpeechListener l) { this.listener = l; }

    public void speak(String text) { speak(text, null); }

    /**
     * Speak text aloud (non-blocking), perfectly in step with the typed text:
     *   1) synthesize to an audio file (fast, not real-time)
     *   2) read its exact duration
     *   3) start playback AND fire onStart(durationMs) at the same instant
     * so the caller can type the text over exactly the audio's length.
     */
    public void speak(String text, java.util.function.DoubleConsumer onStart) {
        String spoken = cleanForSpeech(text);
        if (spoken.isBlank()) { if (onStart != null) onStart.accept(0); return; }  // nothing to say: still show text
        stop(); // cancel anything currently speaking
        new Thread(() -> {
            java.io.File aiff = null;
            try {
                aiff = java.io.File.createTempFile("vyom-say", ".aiff");
                java.util.List<String> gen = new java.util.ArrayList<>(java.util.List.of("say", "-r", RATE, "-o", aiff.getPath()));
                if (voice != null) { gen.add("-v"); gen.add(voice); }
                gen.add(spoken);
                new ProcessBuilder(gen).redirectErrorStream(true).start().waitFor();   // synthesize to file

                double durMs = durationMs(aiff);
                if (listener != null) listener.onSpeakStart();
                if (onStart != null) onStart.accept(durMs);        // start typing exactly as playback starts
                current = new ProcessBuilder("afplay", aiff.getPath()).redirectErrorStream(true).start();
                current.waitFor();
            } catch (Exception ignored) {
            } finally {
                current = null;
                if (aiff != null) try { aiff.delete(); } catch (Exception ignored) {}
                if (listener != null) listener.onSpeakEnd();
            }
        }, "vyom-voice-output").start();
    }

    /** quick live speech for short cues (the wake ack) - no file render, lowest latency. */
    public void speakQuick(String text) {
        String spoken = cleanForSpeech(text);
        if (spoken.isBlank()) return;
        stop();
        new Thread(() -> {
            try {
                if (listener != null) listener.onSpeakStart();
                java.util.List<String> cmd = new java.util.ArrayList<>(java.util.List.of("say", "-r", RATE));
                if (voice != null) { cmd.add("-v"); cmd.add(voice); }
                cmd.add(spoken);
                current = new ProcessBuilder(cmd).redirectErrorStream(true).start();
                current.waitFor();
            } catch (Exception ignored) {
            } finally { current = null; if (listener != null) listener.onSpeakEnd(); }
        }, "vyom-voice-quick").start();
    }

    /** exact audio length (ms) from afinfo, or 0 if it can't be read. */
    private static double durationMs(java.io.File f) {
        try {
            Process p = new ProcessBuilder("afinfo", f.getPath()).redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            p.waitFor();
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("estimated duration:\\s*([0-9.]+)").matcher(out);
            if (m.find()) return Double.parseDouble(m.group(1)) * 1000.0;
        } catch (Exception ignored) {}
        return 0;
    }

    /** make text sound natural aloud: no markdown symbols, no raw URLs/paths. */
    static String cleanForSpeech(String text) {
        if (text == null) return "";
        String s = text.replaceAll("https?://\\S+", " a link ")   // don't read out URLs
                       .replaceAll("(?:~|/Users)/\\S+", " ")        // don't read out file paths
                       .replaceAll("[*_`#>|]", " ")                 // markdown / table pipes
                       .replaceAll("\\s+", " ")
                       .strip();
        return s;
    }

    /** pick a natural voice: $VYOM_VOICE if installed, else the first known-good one present. */
    private static String resolveVoice() {
        java.util.Set<String> have = installedVoices();
        String env = Env.get("VYOM_VOICE");
        if (env != null && !env.isBlank() && have.contains(env)) return env;
        for (String v : new String[]{"Daniel", "Rishi", "Aman", "Tom", "Alex", "Fred"})  // natural male voices
            if (have.contains(v)) return v;
        return null;   // system default
    }

    private static java.util.Set<String> installedVoices() {
        java.util.Set<String> s = new java.util.HashSet<>();
        try {
            Process p = new ProcessBuilder("say", "-v", "?").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            p.waitFor();
            for (String line : out.split("\n")) {
                String name = line.split("\\s{2,}")[0].trim();     // name is before the 2-space gap
                int par = name.indexOf(" (");
                if (par > 0) name = name.substring(0, par);         // "Samantha (English (US))" -> "Samantha"
                if (!name.isEmpty()) s.add(name);
            }
        } catch (Exception ignored) {}
        return s;
    }

    public void stop() {
        if (current != null) { current.destroy(); current = null; }
    }
}
