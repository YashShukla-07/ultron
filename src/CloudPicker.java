import java.util.List;

public class CloudPicker {

    private static final List<String> CODE_WORDS = List.of(
        "code", "debug", "function", "script", "program", "refactor", "algorithm");

    private static final List<String> HARD_WORDS = List.of(
        "analyze", "complex", "reason", "deeply", "research", "prove",
        "explain in detail", "hardest", "in depth");

    private static final List<String> IMAGE_WORDS = List.of(
        "image", "picture", "draw", "generate image", "create image", "photo of");

    public static List<String> order(String goal) {
        String g = goal.toLowerCase();

        if (IMAGE_WORDS.stream().anyMatch(g::contains))
            return List.of("gemini", "groq", "or-super", "mistral");

        if (HARD_WORDS.stream().anyMatch(g::contains))
            return List.of("or-ultra", "gemini-pro", "or-super", "groq", "mistral");

        if (CODE_WORDS.stream().anyMatch(g::contains))
            return List.of("or-super", "groq", "mistral", "or-ultra");

        return List.of("groq", "or-gemma", "or-super", "mistral", "or-ultra");
    }
}