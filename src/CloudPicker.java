import java.util.List;

public class CloudPicker {

    private static final List<String> CODE_WORDS = List.of(
        "code", "debug", "function", "script", "program", "refactor",
        "analyze", "complex", "reason", "algorithm", "explain deeply");

    private static final List<String> IMAGE_WORDS = List.of(
        "image", "picture", "draw", "generate image", "create image", "photo of");

    public static List<String> order(String goal) {
        String g = goal.toLowerCase();
        boolean code  = CODE_WORDS.stream().anyMatch(g::contains);
        boolean image = IMAGE_WORDS.stream().anyMatch(g::contains);

        if (image) return List.of("gemini", "groq", "openrouter", "mistral");
        if (code)  return List.of("openrouter", "groq", "mistral", "gemini");
        return List.of("groq", "openrouter", "mistral", "gemini");
    }
}