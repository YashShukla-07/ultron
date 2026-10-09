import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persona wording guard: a manner simile must never read as an IDENTITY claim. "Like a real person who knows him"
 * made the small offline model answer "who are you" with "a real person on your Mac" (5 of 8 identity probes on the
 * 3B). The manner is now stated as manner, tied to the honest truth, and the human-pretence guardrails are intact.
 */
public class PersonaWordingTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static void personaHasNoHumanSimile() {
        String core = Personality.CORE.toLowerCase();
        check("persona: no 'real person' simile in the persona", !core.contains("real person"));
        check("persona: no 'like a person' simile in the persona", !core.contains("like a person") && !core.contains("like a real"));
        check("persona: the manner line is tied to the honest truth",
                Personality.CORE.contains("That is how you TALK, not what you ARE: you are a program he built, never a person."));
        check("persona: warmth is kept", Personality.CORE.contains("Your MANNER: warm, present, specific, unhurried"));
    }

    static void personaGuardrailsIntact() throws Exception {
        check("persona guardrail: 'You don't pretend to be human' kept",
                Personality.CORE.contains("You don't pretend to be human, and you don't pretend to be more than you are"));
        // read from source: moodFor's live result depends on global heard-tone state other tests leave behind
        check("persona guardrail: the self-question mood still says no pretending to be human",
                Files.readString(Path.of("src/mind/Personality.java")).contains("No mysticism, no pretending to be human."));
    }

    static void trainingPromptHasNoHumanSimile() throws Exception {
        check("training prompt: Sadhana.SYSTEM has no 'real person' simile", !Sadhana.SYSTEM.toLowerCase().contains("real person"));
        Path gen = Path.of("models/train/gen_dataset.py");
        if (Files.exists(gen)) {
            String py = Files.readString(gen);
            check("training prompt: gen_dataset.py has no 'real person' simile", !py.contains("Speak like a real person"));
            check("training prompt: gen_dataset.py stays in sync with Sadhana.SYSTEM",
                    py.contains("Speak warmly and plainly - concise, honest, never claiming to be a person - "));
        }
    }
}
