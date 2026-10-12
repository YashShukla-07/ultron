/**
 * VoiceCue — the small, testable policy behind the HUD's spoken "thinking" filler (and an optional instant
 * acknowledgement). VyomUI owns the JavaFX timer and the speaking; this holds only the WHEN/WHAT so it can be unit
 * tested without a UI. Defaults reproduce the pre-existing behaviour byte-for-byte: a voice turn speaks "One moment"
 * after 1200 ms if nothing has started talking yet.
 *
 * Flags (all reversible; unset = the default shown):
 *   VYOM_FILLER_DELAY_MS  (1200)        — how long to wait before the filler speaks.
 *   VYOM_FILLER_TEXT      ("One moment")— the filler phrase.
 *   VYOM_VOICE_ACK        (off)         — "1" speaks a short acknowledgement the moment a voice turn is accepted,
 *                                         so there is no silent gap before the filler. Off = exactly today.
 *   VYOM_VOICE_ACK_TEXT   ("Haan")      — the acknowledgement phrase.
 */
public final class VoiceCue {

    private VoiceCue() {}

    public static long fillerDelayMs() {
        long d = Env.l("VYOM_FILLER_DELAY_MS", 1200);
        return d < 0 ? 1200 : d;
    }

    public static String fillerText() {
        String t = Env.get("VYOM_FILLER_TEXT");
        return (t == null || t.isBlank()) ? "One moment" : t.trim();
    }

    public static boolean ackEnabled() { return "1".equals(Env.get("VYOM_VOICE_ACK")); }

    public static String ackText() {
        String t = Env.get("VYOM_VOICE_ACK_TEXT");
        return (t == null || t.isBlank()) ? "Haan" : t.trim();
    }

    /**
     * May a cue (filler or ack) speak right now? Only on a voice-started turn, and never over a reply that has
     * already begun or a turn the user cut. Pure, so VyomUI and the tests make the identical decision.
     */
    public static boolean shouldSpeak(boolean voiceTurn, boolean playing, boolean liveSpoke,
                                      boolean aborted, boolean cancelled) {
        return voiceTurn && !playing && !liveSpoke && !aborted && !cancelled;
    }
}
