/**
 * Wake - common interface for a voice listener (VaaniEar). Portable; no native macOS engine.
 */
public interface Wake {

    interface Listener {
        void onCommand(String command);
        void onArmed();
        void onInterrupt();
        default void onUnclear() {}
        default void onLowConf(String guess) { onUnclear(); }
        /** talked over TTS / a live turn — same conversation, not a cold wake. */
        default void onOverlap(String command) { onCommand(command); }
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
    /** tap-to-speak: next utterance is a command without the wake word. */
    default void tapArm() { arm(); }
    default void tapDisarm() { disarm(); }
    default boolean isTap() { return false; }
    /** cancel any armed follow-up so the wake word ("Vyom") is required again. */
    default void disarm() {}
    default void follow() {}
    void cooldown(long ms);
    /** agent turn in flight — keep the ear hot so the user can talk over thinking. */
    default void setBusy(boolean busy) {}
}
