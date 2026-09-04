import java.util.List;

public class CloudPicker {

    private static final List<String> CODE_WORDS = List.of(
        "code", "debug", "function", "script", "program", "refactor", "algorithm");

    private static final List<String> HARD_WORDS = List.of(
        "analyze", "complex", "reason", "deeply", "research", "prove",
        "explain in detail", "hardest", "in depth");

    // math / hard-reasoning cues -> the dedicated reasoners (Magistral, Gemini 2.5 Pro, MiniMax) lead.
    private static final List<String> MATH_WORDS = List.of(
        "solve", "equation", "integral", "derivative", "calculate", "theorem",
        "probability", "matrix", "geometry", "algebra", "calculus", "step by step");

    // translation / multilingual cues -> models strongest across languages (Gemini/Gemma/Mistral, Allam).
    private static final List<String> TRANSLATE_WORDS = List.of(
        "translate", "translation", "in arabic", "in hindi", "in spanish", "in french",
        "in german", "in japanese", "in chinese", "how do you say");

    // finance cues -> Ling (finance-tuned) leads. Palmyra-Med/Fin/Creative were NVIDIA "experts" but 404
    // on the free account (not served), so medical/creative buckets were dropped - no working specialist.
    private static final List<String> FIN_WORDS = List.of(
        "valuation", "portfolio", "balance sheet", "financial statement", "earnings report",
        "cash flow", "p/e ratio", "discounted cash flow", "10-k");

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
        // Claude first when keyed (else skipped). Without Claude, groq (gpt-oss-120b) chairs, then the
        // strongest free reasoners - GLM-5.2, MiniMax-M3, Nemotron - and the new free models deepen the
        // fallback bench so a run always finds a sharp model even when several are rate-limited.
        return List.of("claude-opus", "claude-sonnet", "groq", "or-qwen", "or-deepseek", "or-super",
                       "gemini-2.5-pro", "nv-nemotron-ultra-550b", "gemini-3.1-pro", "magistral",
                       "nv-nemotron-super-120b", "gemini", "mistral-medium", "mistral", "or-ultra", "gemini-3.8",
                       "groq-qwen36", "or-lightning", "or-minimax27", "or-gemma-flash", "gemini-pro", "mistral-small");
    }

    public static List<String> order(String goal) {
        String g = goal.toLowerCase().strip();
        // Fast-answer RACE: the top 3 (RACE_LIMIT) keyed models fire in parallel, fastest valid reply
        // wins. groq (sub-second 70B) usually takes it; specialists lead the buckets where they matter
        // (or-coder for code, or-deepseek/or-super for reasoning) so quality still steers the race.

        // vision / image -> multimodal experts (Gemini + Gemma see images/video; Llama-Vision + Inkling too)
        if (IMAGE_WORDS.stream().anyMatch(g::contains))
            return List.of("gemini", "gemma4", "nv-llama-3.2-11b-vision", "or-inkling",
                           "or-minimax27", "gemma4-flash", "gemini-2.5");

        // translation / multilingual -> the strongest cross-language models, Allam for Arabic
        if (TRANSLATE_WORDS.stream().anyMatch(g::contains))
            return List.of("gemini", "gemma4", "mistral-medium", "groq-allam", "gemini-2.5");

        // finance -> Ling is finance-tuned (the only working domain specialist on the free keys), then reasoners
        if (FIN_WORDS.stream().anyMatch(g::contains))
            return List.of("or-ling", "gemini-2.5-pro", "or-deepseek", "mistral-medium", "groq");

        // chat -> a fast, lively voice for personality
        if (CHAT_WORDS.stream().anyMatch(w -> g.equals(w) || g.startsWith(w + " ") || g.contains(" " + w)))
            return List.of("groq", "gemini-flash", "mistral", "gemini-3.5-lite", "groq-instant");

        // list / lots-of-items -> sharp + fast
        if (g.contains("list") || g.contains("give me the") || g.matches(".*\\b\\d{2,}\\b.*"))
            return List.of("groq", "or-qwen", "gemini-2.5", "mistral-medium", "gemini-pro");

        // math -> dedicated reasoners lead (Magistral, Gemini 2.5 Pro, MiniMax, Nemotron), groq for speed
        if (MATH_WORDS.stream().anyMatch(g::contains))
            return List.of("magistral", "or-deepseek", "gemini-2.5-pro", "nv-nemotron-ultra-550b",
                           "or-nemotron-nano", "nv-nemotron-nano-omni-30b", "groq");

        // hard reasoning -> reasoning specialists first, then the deep free reasoners (incl. NVIDIA giants)
        if (HARD_WORDS.stream().anyMatch(g::contains))
            return List.of("or-deepseek", "nv-nemotron-ultra-550b", "magistral", "gemini-2.5-pro",
                           "nv-nemotron-super-120b", "or-qwen", "nv-minimax-m3-nim", "or-super",
                           "gemini-3.1-pro", "or-ultra", "groq");

        // code -> groq's gpt-oss-120b is strong + fast; the code SPECIALISTS (Codestral, North-Code,
        // Laguna) ride in the same race so an expert answer can win when it returns first.
        if (CODE_WORDS.stream().anyMatch(g::contains))
            return List.of("groq", "codestral", "or-north-code", "or-laguna", "nv-laguna-xs-2.1",
                           "or-deepseek", "mistral-medium");

        // default: fastest strong all-rounder first, with the remaining keyed free models as deep fallbacks.
        return List.of("groq", "gemini-3.8", "mistral-small", "gemini-2.5-lite", "or-lightning",
                       "or-ling", "or-lfm", "groq-instant", "or-gemma", "groq-gemma");
    }
}