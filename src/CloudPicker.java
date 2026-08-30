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
        // Claude first when ANTHROPIC_API_KEY is set (askClouds skips un-keyed models, so this is a no-op
        // otherwise): the planning + agentic loop then reasons at frontier level. Free clouds follow.
        return List.of("claude-opus", "claude-sonnet", "gemini", "mistral", "gemini-pro", "mistral-small");
    }

    public static List<String> order(String goal) {
        String g = goal.toLowerCase().strip();
        // Working pool only: mistral-small (fast), mistral (large), gemini (flash), gemini-pro.
        // The race takes the top 3; mistral-small usually wins (~0.5s).

        if (IMAGE_WORDS.stream().anyMatch(g::contains))
            return List.of("gemini", "mistral-small", "mistral");

        // chat -> a richer model for personality
        if (CHAT_WORDS.stream().anyMatch(w -> g.equals(w) || g.startsWith(w + " ") || g.contains(" " + w)))
            return List.of("mistral", "gemini", "mistral-small");

        // list / hard / code -> the sharper models first
        if (g.contains("list") || g.contains("give me the") || g.matches(".*\\b\\d{2,}\\b.*"))
            return List.of("mistral", "gemini-pro", "gemini", "mistral-small");

        if (HARD_WORDS.stream().anyMatch(g::contains))
            return List.of("mistral", "gemini-pro", "gemini", "mistral-small");

        if (CODE_WORDS.stream().anyMatch(g::contains))
            return List.of("mistral", "gemini-pro", "mistral-small", "gemini");

        return List.of("mistral-small", "gemini", "mistral");   // default: fastest first
    }
}