/**
 * Wake - common interface for a voice listener, so VyomUI can use either the
 * native macOS engine (NativeVoice) or the Whisper fallback (WakeWord).
 */
public interface Wake {

    interface Listener {
        void onCommand(String command);
        void onArmed();
        void onInterrupt();
    }

    void setListener(Listener l);
    void start();
    void stop();
    boolean isRunning();
    void setPaused(boolean p);
    void setSpeaking(boolean s);
    void arm();
    void cooldown(long ms);
}
