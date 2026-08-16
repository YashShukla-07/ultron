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

    public static List<String> order(String goal) {
        String g = goal.toLowerCase().strip();

        if (IMAGE_WORDS.stream().anyMatch(g::contains))
            return List.of("gemini", "groq", "or-super", "mistral");

        // chat -> biggest brain for the most alive voice
        if (CHAT_WORDS.stream().anyMatch(w -> g.equals(w) || g.startsWith(w + " ") || g.contains(" " + w)))
            return List.of("or-ultra", "or-super", "groq", "mistral");

        // list / extraction tasks need the sharpest model to pull clean data from messy text
        if (g.contains("list") || g.contains("give me the")
        || g.matches(".*\\b\\d{2,}\\b.*"))
            return List.of("or-ultra", "or-super", "or-qwen", "gemini-pro", "groq", "mistral");

        if (HARD_WORDS.stream().anyMatch(g::contains))
            return List.of("or-ultra", "or-llama", "gemini-pro", "or-super", "groq", "mistral");

        if (CODE_WORDS.stream().anyMatch(g::contains))
            return List.of("or-coder", "or-deepseek", "or-super", "groq", "or-llama", "mistral", "or-ultra");

        return List.of("groq", "or-gemma", "or-deepseek", "or-super", "mistral", "or-ultra");
    }
}