import java.util.List;

public class CloudPicker {

    private static final List<String> CODE_WORDS = List.of(
        "code", "debug", "function", "script", "program", "refactor", "algorithm");

    private static final List<String> HARD_WORDS = List.of(
        "analyze", "complex", "reason", "deeply", "research", "prove",
        "explain in detail", "hardest", "in depth");

    private static final List<String> IMAGE_WORDS = List.of(
        "image", "picture", "draw", "generate image", "create image", "photo of");

    // conversational / personality moments deserve the richest voice
    private static final List<String> CHAT_WORDS = List.of(
        "hi", "hey", "hello", "yo", "sup", "good morning", "good evening", "good night",
        "how are you", "who are you", "what are you", "thanks", "thank you",
        "tell me about yourself", "your name");

    /**
     * Model order for the PLANNING step (goal -> tool steps). Sharpest instruction-followers FIRST,
     * and used SEQUENTIALLY (not a fastest-wins race), so the BEST available model always makes the
     * tool decision. Planning is one call where being right >> being 0.5s faster; letting the fastest
     * (weakest) model plan is what made Vyom feel like it needed exact keywords. mistral-small stays
     * only as a last-resort fallback.
     */
    public static List<String> planOrder() {
        // Sequential, sharpest-first: the first model that returns a VALID plan wins. Claude leads when
        // keyed (else skipped, no-op). Without Claude, groq (sub-second 70B) becomes the lead planner -
        // fast AND a strong instruction-follower - with OpenRouter reasoners as deeper fallbacks.
        return List.of("claude-opus", "claude-sonnet", "groq", "or-deepseek", "gemini",
                       "mistral", "or-qwen", "or-super", "or-ultra", "gemini-pro", "mistral-small");
    }

    public static List<String> order(String goal) {
        String g = goal.toLowerCase().strip();
        // Fast-answer RACE: the top 3 (RACE_LIMIT) keyed models fire in parallel, fastest valid reply
        // wins. groq (sub-second 70B) usually takes it; specialists lead the buckets where they matter
        // (or-coder for code, or-deepseek/or-super for reasoning) so quality still steers the race.

        if (IMAGE_WORDS.stream().anyMatch(g::contains))
            return List.of("gemini", "groq", "mistral-small");   // gemini for vision, groq for speed

        // chat -> a fast, lively voice for personality
        if (CHAT_WORDS.stream().anyMatch(w -> g.equals(w) || g.startsWith(w + " ") || g.contains(" " + w)))
            return List.of("groq", "mistral", "gemini", "groq-instant");

        // list / lots-of-items -> sharp + fast
        if (g.contains("list") || g.contains("give me the") || g.matches(".*\\b\\d{2,}\\b.*"))
            return List.of("groq", "or-qwen", "gemini-pro", "mistral");

        // hard reasoning -> reasoning specialists first, groq for speed, gemini-pro as depth
        if (HARD_WORDS.stream().anyMatch(g::contains))
            return List.of("or-deepseek", "groq", "or-super", "gemini-pro", "or-ultra", "mistral");

        // code -> groq's gpt-oss-120b is strong + fast at code; deepseek/gemini-pro as depth
        if (CODE_WORDS.stream().anyMatch(g::contains))
            return List.of("groq", "or-deepseek", "gemini-pro", "mistral");

        // default: fastest strong first, with the remaining keyed free models as deep fallbacks.
        return List.of("groq", "mistral-small", "gemini", "groq-instant", "or-gemma", "groq-gemma");
    }
}