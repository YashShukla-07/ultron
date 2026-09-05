import java.util.List;

/**
 * Manas (मनस् - "the feeling-mind / heart") - Vyom's affective faculty: the part of the mind that reads how
 * the user FEELS and lets that shape the reply, the way a person's tone shifts when they can tell you're
 * stressed. Buddhi decides WHAT is true; Manas decides HOW it should be said. This is the emotional layer a
 * bare intellect is missing - the difference between correct and human.
 *
 * Two things it produces, both deterministic and model-free (so reading the mood never costs a model call or
 * adds latency, and it's fully unit-testable):
 *   - {@link #read} - classify the user's message into a {@link Mood} (frustrated, anxious, sad, urgent,
 *     grateful, happy, or neutral) from its wording and punctuation.
 *   - {@link #guidance} - the tone directive for that mood, injected into the answer prompt via
 *     {@link Personality#voice}. Strong negative or urgent feeling overrides the literal ask: if he's
 *     frustrated, being calm and getting straight to the fix matters more than being clever.
 *
 * Manas is a pure static faculty reached where answers are built (like {@link Vivek}); {@link Buddhi} exposes
 * it as {@link Buddhi#feel}. Salience (how much this matters) rides along as the URGENT mood.
 */
public class Manas {

    public enum Mood { NEUTRAL, HAPPY, GRATEFUL, FRUSTRATED, SAD, ANXIOUS, URGENT }

    private static final List<String> URGENT = List.of(
        "asap", "urgent", "emergency", "right away", "immediately", "hurry", "quick quick",
        "no time", "!!!", "need it now", "in five minutes", "in 5 minutes", "before the demo");

    private static final List<String> FRUSTRATED = List.of(
        "frustrat", "annoying", "annoyed", "annoy me", "stuck", "not working", "doesn't work",
        "does not work", "won't work", "still not", "still broken", "keeps breaking", "keep breaking",
        "not again", "yet again", "again and again", "broken", "ugh", "wtf", "come on", "seriously",
        "useless", "stupid", "for the love", "sick of", "fed up", "why isn't", "why doesn't", "keeps failing");

    private static final List<String> ANXIOUS = List.of(
        "worried", "worry", "nervous", "anxious", "scared", "afraid", "stressed", "stressing",
        "panic", "freaking out", "on edge", "what if it");

    private static final List<String> SAD = List.of(
        "sad", "depress", "unhappy", "miserable", "feeling down", "so down", "upset", "heartbroken",
        "lonely", "exhausted", "burnt out", "burned out");

    private static final List<String> GRATEFUL = List.of(
        "thank", "thanks", "appreciate", "grateful", "lifesaver", "you're the best", "youre the best");

    private static final List<String> HAPPY = List.of(
        "awesome", "great job", "love it", "amazing", "perfect", "yay", "excellent", "well done",
        "nice work", "brilliant", "fantastic", "haha", "lol", "let's go", "lets go", "so good");

    /**
     * Read the user's emotional state from their message. Pure + static. Priority runs strongest-signal first:
     * urgency, then the negative feelings (frustration, anxiety, sadness), then the positive ones (gratitude,
     * happiness); anything else is NEUTRAL. Deterministic, so it's fully unit-testable.
     */
    /** translation requests mention feeling-words as their OBJECT ("how do you say thank you in Japanese") -
     *  that's not the user's mood, so don't read one from them. */
    private static final List<String> TRANSLATE_CTX = List.of(
        "how do you say", "how do i say", "translate", "in spanish", "in japanese", "in french",
        "in german", "in hindi", "in italian", "what's the word for", "word for");

    public static Mood read(String message) {
        if (message == null) return Mood.NEUTRAL;
        String m = message.toLowerCase();
        if (Words.hasAny(m, TRANSLATE_CTX)) return Mood.NEUTRAL;   // the feeling-word is being translated, not felt
        if (Words.hasAny(m, URGENT)) return Mood.URGENT;
        if (Words.hasAny(m, FRUSTRATED)) return Mood.FRUSTRATED;
        if (Words.hasAny(m, ANXIOUS)) return Mood.ANXIOUS;
        if (Words.hasAny(m, SAD)) return Mood.SAD;
        if (Words.hasAny(m, GRATEFUL)) return Mood.GRATEFUL;
        if (Words.hasAny(m, HAPPY)) return Mood.HAPPY;
        return Mood.NEUTRAL;
    }

    /** true when the message carries strong negative or urgent feeling that should override the literal ask. */
    public static boolean overrides(Mood mood) {
        return mood == Mood.URGENT || mood == Mood.FRUSTRATED || mood == Mood.ANXIOUS || mood == Mood.SAD;
    }

    /** the tone directive for a mood, to inject into the answer prompt. NEUTRAL contributes nothing (""). */
    public static String guidance(Mood mood) {
        switch (mood) {
            case URGENT:
                return "This is urgent for him. Lead with the answer or the action immediately - no preamble, "
                     + "no throat-clearing, the shortest honest path to done.";
            case FRUSTRATED:
                return "He sounds frustrated. Drop the wit entirely. Be calm, clear, and get straight to the "
                     + "fix - acknowledge it briefly in one line, then solve it. No cheer, no filler.";
            case ANXIOUS:
                return "He seems anxious. Be steady and reassuring - concrete, do-able next steps, no alarm, "
                     + "and no hedging that would feed the worry. Calm confidence.";
            case SAD:
                return "He seems low. Be warm and gentle, unhurried - help without forced cheerfulness, and "
                     + "don't pile on. A little humanity first, then the help.";
            case GRATEFUL:
                return "He's thanking you. Take it simply and warmly - one line is enough. Don't over-explain "
                     + "or deflect it.";
            case HAPPY:
                return "He's pleased. Match the lift lightly - a little shared warmth, then carry on. Don't "
                     + "milk it.";
            default:
                return "";
        }
    }

    /** convenience: the tone directive for a message in one call ("" when neutral). */
    public static String forMessage(String message) { return guidance(read(message)); }
}
