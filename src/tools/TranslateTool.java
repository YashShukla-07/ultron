import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * translate - machine translation, referenced in the UI but never actually implemented as a tool. Uses the
 * MyMemory free API (NO API KEY) which takes a source|target language pair. SAFE (read-only network call to
 * a fixed endpoint). Falls back to auto-detecting the source when 'from' is omitted.
 */
public class TranslateTool implements Tool {

    public String name() { return "translate"; }
    public String description() {
        return "Translate text between languages. Args: text (required), to (target language, e.g. 'hi', "
             + "'es', 'French' - required), optional from (source language; auto-detected if omitted). "
             + "Returns the translated text.";
    }
    public List<String> argNames() { return List.of("text", "to", "from"); }
    public List<String> requiredArgs() { return List.of("text", "to"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() { return "use me to translate text into another language"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String text = Proc.str(args, "text");
        String to = Proc.str(args, "to");
        if (text == null) return ToolResult.fail("need 'text' to translate");
        if (to == null) return ToolResult.fail("need 'to' (target language, e.g. 'hi' or 'Spanish')");
        String from = Proc.str(args, "from");
        String src = code(from == null ? "autodetect" : from);
        String tgt = code(to);

        try {
            String url = "https://api.mymemory.translated.net/get?q="
                    + URLEncoder.encode(text, StandardCharsets.UTF_8)
                    + "&langpair=" + URLEncoder.encode(src + "|" + tgt, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(java.time.Duration.ofSeconds(20))   // bound a stalled response (Http.CLIENT sets only a connect timeout)
                    .header("User-Agent", Http.nextUa()).GET().build();
            HttpResponse<String> resp = Http.CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return ToolResult.fail("translation service returned " + resp.statusCode());
            String body = resp.body();
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\"translatedText\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").matcher(body);
            if (!m.find()) return ToolResult.fail("couldn't parse the translation");
            String out = unescape(m.group(1));
            return ToolResult.ok(out);
        } catch (Exception e) {
            return ToolResult.fail("translation failed: " + e.getMessage());
        }
    }

    /** Map a few common language NAMES to ISO codes; pass through anything that already looks like a code. */
    private static String code(String lang) {
        String l = lang.strip().toLowerCase();
        return switch (l) {
            case "english" -> "en";
            case "hindi" -> "hi";
            case "spanish" -> "es";
            case "french" -> "fr";
            case "german" -> "de";
            case "italian" -> "it";
            case "portuguese" -> "pt";
            case "russian" -> "ru";
            case "japanese" -> "ja";
            case "chinese", "mandarin" -> "zh";
            case "korean" -> "ko";
            case "arabic" -> "ar";
            case "auto", "autodetect", "detect" -> "autodetect";
            default -> l;   // already a code like 'en', 'hi'
        };
    }

    private static String unescape(String s) {
        return s.replace("\\\"", "\"").replace("\\/", "/").replace("\\n", "\n").replace("\\\\", "\\");
    }
}
