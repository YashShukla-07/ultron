import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Item 5 root fix: the ONE language gate (AnswerQuality) closes the loop that turned a small model's garbage into
 * remembered + trained-on "knowledge": "thanks and how are you" → "Hindi: क्या आप हाँ?" was rated HIGH confidence,
 * replayed by Pratibha and exported by Sadhana into train.jsonl. The old "mostly Devanagari" guard missed it (5 vs 5).
 * Pratibha self-heals on load; Sadhana scrubs the dataset before adding. No lambdas; helpers take parameters.
 */
public class AnswerQualityTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void the_language_rule() {
        check("quality: the real garbage reflex is rejected (5 Latin vs 5 Devanagari — the old guard missed it)",
                !AnswerQuality.languageOk("thanks and how are you", "Hindi: क्या आप हाँ?"));
        check("quality: an old guard case still fails (a mostly-Hindi answer to an English question)",
                !AnswerQuality.languageOk("what is a thread", "थ्रेड एक प्रक्रिया के भीतर निष्पादन की इकाई है"));
        check("quality: a Hindi SENTENCE inside an English answer is rejected",
                !AnswerQuality.languageOk("how are you", "I'm well, sir. आप कैसे हैं आज?"));
        check("quality: a language label leak is rejected", !AnswerQuality.languageOk("say hi", "English: Hello there, sir."));
        check("quality: the NAME व्योम in an English answer is fine (48 training rows rely on it)",
                AnswerQuality.languageOk("who are you", "Sir, I'm Vyom — व्योम, the vast expanse. I run on your Mac."));
        check("quality: a plain English answer is fine", AnswerQuality.languageOk("what is CAP", "Consistency, availability, partition tolerance."));
        check("quality: a question written in Devanagari may be answered in it",
                AnswerQuality.languageOk("आप कैसे हैं", "मैं ठीक हूँ, सर।"));
        check("quality: Hinglish (Latin script) stays fine", AnswerQuality.languageOk("kya chal raha hai", "Sab badhiya, sir. Aap batao?"));
        check("quality: he ASKED for Marathi → a Marathi answer is right", AnswerQuality.languageOk("talk in marathi", "नक्की, सर। यापुढें मराठीतच बोलूया."));
        check("quality: 'hindi mein bolo' → Hindi is right", AnswerQuality.languageOk("hindi mein bolo", "ज़रूर सर, अब हिंदी में बात करते हैं।"));
        check("quality: 'translate this into hindi' → Hindi is right", AnswerQuality.languageOk("translate good morning into hindi", "सुप्रभात"));
        check("quality: an English science question answered in Hindi is still wrong",
                !AnswerQuality.languageOk("what is entropy and why does it always increase", "सर, एन्ट्रापी किसी सिस्टम में मौजूद डिसॉर्डर का माप है।"));
    }

    public static void pratibha_self_heals_and_never_saves_the_garbage() throws Exception {
        Path dir = Files.createTempDirectory("vyom-pratibha-heal");
        long now = System.currentTimeMillis();
        Files.writeString(dir.resolve("reflex.txt"),
                now + "\tthanks and how are you\tHindi: क्या आप हाँ?\n"
              + now + "\twhat is the capital of france\tThe capital of France is Paris, sir.\n");
        Pratibha p = new Pratibha(dir);
        check("pratibha: the wrong-language reflex is dropped on load", p.recall("thanks and how are you") == null);
        check("pratibha: a good reflex survives the self-heal", "The capital of France is Paris, sir.".equals(p.recall("what is the capital of france")));
        check("pratibha: …and the file itself no longer holds the garbage", !Files.readString(dir.resolve("reflex.txt")).contains("क्या"));
        p.learn("thanks and how are you doing today", "Hindi: क्या आप हाँ?");
        check("pratibha: the garbage can never be learned again", p.recall("thanks and how are you doing today") == null);
    }

    static String row(String user, String assistant) {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        com.google.gson.JsonArray m = new com.google.gson.JsonArray();
        com.google.gson.JsonObject u = new com.google.gson.JsonObject(); u.addProperty("role", "user"); u.addProperty("content", user);
        com.google.gson.JsonObject a = new com.google.gson.JsonObject(); a.addProperty("role", "assistant"); a.addProperty("content", assistant);
        m.add(u); m.add(a); o.add("messages", m);
        return o.toString();
    }

    public static void sadhana_scrubs_the_training_set() throws Exception {
        Path f = Files.createTempDirectory("vyom-sadhana-scrub").resolve("train.jsonl");
        Files.writeString(f, row("what is a b-tree", "A balanced search tree used by databases, sir.") + "\n"
                + row("thanks and how are you", "Hindi: क्या आप हाँ?") + "\n"
                + row("who are you", "Sir, I'm Vyom — व्योम, the vast expanse.") + "\n");
        new Sadhana(null, null, f).export();
        String after = Files.readString(f);
        check("sadhana: the wrong-language training row is removed", !after.contains("क्या आप"));
        check("sadhana: good rows are kept", after.contains("balanced search tree"));
        check("sadhana: a row that only names व्योम is kept", after.contains("the vast expanse"));
        check("sadhana: exactly two rows remain", after.strip().split("\n").length == 2);
    }
}
