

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

    public interface SpeechListener {
        void onSpeakStart();
        void onSpeakEnd();
    }
    private SpeechListener listener;
    public void setSpeechListener(SpeechListener l) { this.listener = l; }

    /** speak the given text aloud (non-blocking). */
    public void speak(String text) {
        if (text == null || text.isBlank()) return;
        stop(); // cancel anything currently speaking
        new Thread(() -> {
            try {
                if (listener != null) listener.onSpeakStart();
                ProcessBuilder pb = new ProcessBuilder("say", text);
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

    public void stop() {
        if (current != null) { current.destroy(); current = null; }
    }
}
