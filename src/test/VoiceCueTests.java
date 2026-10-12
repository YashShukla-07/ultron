/**
 * VoiceCue — the HUD filler/ack policy. Proves the defaults reproduce today's behaviour (1200 ms, "One moment",
 * ack off) and that the firing decision never speaks over a reply in progress or a cancelled turn.
 */
public class VoiceCueTests {

    static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    public static void defaultsMatchToday() {
        String[] keys = {"VYOM_FILLER_DELAY_MS", "VYOM_FILLER_TEXT", "VYOM_VOICE_ACK", "VYOM_VOICE_ACK_TEXT"};
        String[] saved = new String[keys.length];
        for (int i = 0; i < keys.length; i++) { saved[i] = System.getProperty(keys[i]); System.clearProperty(keys[i]); }
        try {
            check("cue: default delay is 1200 ms", VoiceCue.fillerDelayMs() == 1200);
            check("cue: default text is 'One moment'", "One moment".equals(VoiceCue.fillerText()));
            check("cue: ack is off by default", !VoiceCue.ackEnabled());
        } finally {
            for (int i = 0; i < keys.length; i++) if (saved[i] != null) System.setProperty(keys[i], saved[i]);
        }
    }

    public static void overridesApply() {
        String d = System.getProperty("VYOM_FILLER_DELAY_MS"), t = System.getProperty("VYOM_FILLER_TEXT"),
               a = System.getProperty("VYOM_VOICE_ACK"), at = System.getProperty("VYOM_VOICE_ACK_TEXT");
        try {
            System.setProperty("VYOM_FILLER_DELAY_MS", "600");
            System.setProperty("VYOM_FILLER_TEXT", "give me a sec");
            System.setProperty("VYOM_VOICE_ACK", "1");
            System.setProperty("VYOM_VOICE_ACK_TEXT", "on it");
            check("cue: delay override", VoiceCue.fillerDelayMs() == 600);
            check("cue: text override", "give me a sec".equals(VoiceCue.fillerText()));
            check("cue: ack on", VoiceCue.ackEnabled() && "on it".equals(VoiceCue.ackText()));
            System.setProperty("VYOM_FILLER_DELAY_MS", "-5");
            check("cue: bad delay falls back to 1200", VoiceCue.fillerDelayMs() == 1200);
        } finally {
            reset("VYOM_FILLER_DELAY_MS", d); reset("VYOM_FILLER_TEXT", t);
            reset("VYOM_VOICE_ACK", a); reset("VYOM_VOICE_ACK_TEXT", at);
        }
    }

    public static void firingDecision() {
        check("cue: speaks on a quiet voice turn", VoiceCue.shouldSpeak(true, false, false, false, false));
        check("cue: silent on a typed turn", !VoiceCue.shouldSpeak(false, false, false, false, false));
        check("cue: never over a reply already playing", !VoiceCue.shouldSpeak(true, true, false, false, false));
        check("cue: never after a live reply spoke", !VoiceCue.shouldSpeak(true, false, true, false, false));
        check("cue: never when aborted", !VoiceCue.shouldSpeak(true, false, false, true, false));
        check("cue: never when cancelled", !VoiceCue.shouldSpeak(true, false, false, false, true));
    }

    private static void reset(String k, String v) { if (v == null) System.clearProperty(k); else System.setProperty(k, v); }
}
