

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
     * Speak text aloud (non-blocking). onStart (if given) runs the instant speech
     * begins, so the caller can reveal the matching text at the same time.
     */
    public void speak(String text, Runnable onStart) {
        String spoken = cleanForSpeech(text);
        if (spoken.isBlank()) { if (onStart != null) onStart.run(); return; }  // nothing to say: still show text
        stop(); // cancel anything currently speaking
        new Thread(() -> {
            try {
                if (onStart != null) onStart.run();          // reveal text as the voice starts
                if (listener != null) listener.onSpeakStart();
                java.util.List<String> cmd = new java.util.ArrayList<>(java.util.List.of("say", "-r", RATE));
                if (voice != null) { cmd.add("-v"); cmd.add(voice); }
                cmd.add(spoken);
                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.redirectErrorStream(true);
                current = pb.start();
                current.waitFor();
            } catch (Exception ignored) {
            } finally {
                current = null;
                if (listener != null) listener.onSpeakEnd();
            }
        }, "vyom-voice-output").start();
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
