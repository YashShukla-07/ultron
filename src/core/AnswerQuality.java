import java.util.regex.Pattern;

/**
 * AnswerQuality — the ONE gate for "is this answer in the user's language?", shared by every place an answer is
 * shown, remembered or learned from (AskTool's answer + debate verdict, Pratibha's reflex memory, Sadhana's training
 * export). Root cause it closes: a small local model once answered "thanks and how are you" with "Hindi: क्या आप हाँ?"
 * — Pratibha rated it HIGH confidence (no hedge words), replayed it, and Sadhana exported it into
 * models/train/data/train.jsonl, so the next fine-tune would have learned it. The old guard ("mostly Devanagari")
 * missed it: 5 Latin letters ("Hindi") vs 5 Devanagari.
 *
 * <p>Rule (the Personality LANGUAGE RULE, "never switch his script on him"): a question written in Latin script must
 * not get (1) a language-label leak ("Hindi: …", "English: …" — a training-format artefact), (2) a RUN of two or more
 * Devanagari words (a sentence in another script; a single word such as the name व्योम is fine), or (3) an answer
 * that is mostly Devanagari. A question that itself contains Devanagari may be answered in it. Pure + static.
 */
public final class AnswerQuality {
    private AnswerQuality() {}

    private static final Pattern LABEL_LEAK = Pattern.compile(
            "(?i)^\\s*(hindi|english|hinglish|translation|transliteration|in hindi|in english)\\s*[:：-]\\s*\\S");

    /** Is {@code answer} acceptable, language-wise, for {@code question}? Null/blank answers are not judged here. */
    public static boolean languageOk(String question, String answer) {
        if (answer == null || answer.isBlank()) return true;
        if (hasDevanagari(question)) return true;                 // he wrote Devanagari: answering in it is fine
        if (asksForLanguage(question)) return true;               // he ASKED for another language ("talk in marathi")
        if (LABEL_LEAK.matcher(answer).find()) return false;
        if (longestDevanagariRun(answer) >= 2) return false;
        return !mostlyDevanagari(answer);
    }

    /** The instruction appended when a model answered in the wrong language, for one retry. */
    public static String languageDirective() {
        return "IMPORTANT: reply in English, in the same language and script as the request — no Hindi/Devanagari"
             + " sentences and no language labels.";
    }

    // An explicit request for an Indian language / Devanagari ("talk in marathi", "reply in hindi", "translate this into
    // hindi", "hindi mein bolo", "marathi madhe") — then answering in that script is exactly right.
    private static final Pattern ASKS_LANGUAGE = Pattern.compile(
            "(?i)\\b(in|into|to)\\s+(hindi|marathi|sanskrit|nepali|devanagari)\\b"
          + "|\\b(hindi|marathi|sanskrit|nepali)\\s+(me|mein|madhe|madhye|mai|main)\\b"
          + "|\\b(translate|translation)\\b.*\\b(hindi|marathi|sanskrit|nepali)\\b");

    static boolean asksForLanguage(String question) { return question != null && ASKS_LANGUAGE.matcher(question).find(); }

    static boolean hasDevanagari(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) if (isDeva(s.charAt(i)) && Character.isLetter(s.charAt(i))) return true;
        return false;
    }

    /** The longest run of consecutive whitespace-separated tokens that contain Devanagari letters. */
    static int longestDevanagariRun(String s) {
        int best = 0, run = 0;
        for (String tok : s.split("\\s+")) {
            if (tok.isEmpty()) continue;
            if (hasDevanagari(tok)) { run++; best = Math.max(best, run); } else run = 0;
        }
        return best;
    }

    static boolean mostlyDevanagari(String s) {
        int deva = 0, latin = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (isDeva(c)) { if (Character.isLetter(c)) deva++; }
            else if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')) latin++;
        }
        return deva > latin;
    }

    private static boolean isDeva(char c) { return c >= 'ऀ' && c <= 'ॿ'; }
}
