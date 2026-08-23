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
    /** whether listening is currently paused (mic released) - so callers can remember prior state. */
    default boolean isPaused() { return false; }
    void setSpeaking(boolean s);
    /** what Vyom is currently saying - used to cancel its own words from the mic (barge-in). */
    default void setSpokenText(String text) {}
    void arm();
    /** cancel any armed follow-up so the wake word ("Vyom") is required again. */
    default void disarm() {}
    void cooldown(long ms);
}
