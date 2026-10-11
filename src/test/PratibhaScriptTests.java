import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Pratibha never replays (or settles) an answer in a different script than the question. A reflex key is always
 * Latin letters, so a Devanagari answer would switch the user's script — the LANGUAGE RULE says never do that.
 * Live repro (cloned workspace): "What is the difference between a process and a thread?" returned a cached Hindi
 * answer in 97 ms with no model call. Tests use a temp reflex dir, never the real workspace.
 */
public class PratibhaScriptTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static final String Q = "what is the difference between a process and a thread";
    private static final String HINDI = "सर, प्रोसेस (Process) एक स्वतंत्र प्रोग्राम है जिसके पास अपनी खुद की मेमोरी स्पेस होती है। "
            + "वहीं थ्रेड (Thread) एक प्रोसेस के अंदर का सबसे छोटा हिस्सा होता है।";
    private static final String ENGLISH = "A process is an independent program with its own memory space, sir; a thread "
            + "is the smallest unit of execution inside a process and shares that process's memory.";

    static Path tmp(String tag) {
        try { return Files.createTempDirectory("vyom-pratibha-" + tag); }
        catch (java.io.IOException e) { throw new RuntimeException(e); }
    }

    public static void detects_script_switch() {
        check("Devanagari answer switches a Latin question's script", Pratibha.switchesScript(HINDI));
        check("English answer does not", !Pratibha.switchesScript(ENGLISH));
        check("Hinglish (Roman) answer does not", !Pratibha.switchesScript("Haan sir, process apni memory rakhta hai, thread share karta hai."));
        check("an English answer quoting one Hindi word does not", !Pratibha.switchesScript(ENGLISH + " (प्रोसेस)"));
        check("null-safe", !Pratibha.switchesScript(null));
    }

    public static void never_learns_a_script_switch() {
        Path d = tmp("learn");
        Pratibha p = new Pratibha(d);
        p.learn(Q, HINDI);
        check("a Devanagari answer to an English question is not settled as a reflex", p.recall(Q) == null);
    }

    /** a store written before the fix (the real workspace has one) must not replay it either. */
    public static void never_replays_a_stored_script_switch() throws Exception {
        Path d = tmp("replay");
        Files.writeString(d.resolve("reflex.txt"), System.currentTimeMillis() + "\t" + Q + "\t" + HINDI + "\n");
        Pratibha p = new Pratibha(d);
        check("a pre-existing Hindi reflex for an English question is not replayed", p.recall(Q) == null);
        check("the question is answered fresh instead (reflex returns null, not an empty string)",
                p.recall("What is the difference between a process and a thread?") == null);
    }
}
