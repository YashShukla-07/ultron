import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

public class AiRouter {

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5)).build();
    private final List<String> localModels = new ArrayList<>();
    private final List<CloudModel> clouds = new ArrayList<>();

    public AiRouter add(String model) {
        localModels.add(model);
        return this;
    }

    public AiRouter addCloud(CloudModel cloud) {
        clouds.add(cloud);
        return this;
    }

    public List<String> models() { return localModels; }
    public List<CloudModel> clouds() { return clouds; }

    /** Are we online? Real connection check (ping is often blocked). */
    public boolean online() {
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress("api.groq.com", 443), 2000);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Ask a specific local model. */
    public String askModel(String model, String prompt) {
        return callOllama(model, prompt);
    }

    /** Default cloud order. */
    public String askClouds(String prompt) {
        return askClouds(prompt, List.of("groq", "openrouter", "mistral", "gemini"));
    }

    /** Try clouds in the given name-order; first non-empty answer wins. */
    public String askClouds(String prompt, List<String> order) {
        for (String wantName : order) {
            for (CloudModel c : clouds) {
                if (!c.name.equals(wantName)) continue;
                if (!c.hasKey()) continue;
                String reply = c.ask(prompt);
                if (reply != null && !reply.isBlank()) {
                    System.out.println("  (answered by cloud: " + c.name + ")");
                    return reply;
                }
            }
        }
        return "";
    }

    private String callOllama(String model, String prompt) {
        try {
            String body = "{"
                    + "\"model\":\"" + model + "\","
                    + "\"stream\":false,"
                    + "\"options\":{\"temperature\":0,\"num_ctx\":8192},"
                    + "\"prompt\":\"" + escape(prompt) + "\""
                    + "}";
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("http://127.0.0.1:11434/api/generate"))
                    .timeout(Duration.ofMinutes(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            return field(res.body(), "response");
        } catch (Exception e) {
            return "";
        }
    }

    static String escape(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"') b.append("\\\"");
            else if (c == '\\') b.append("\\\\");
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\t') b.append("\\t");
            else b.append(c);
        }
        return b.toString();
    }

    static String field(String json, String name) {
        String key = "\"" + name + "\":\"";
        int start = json.indexOf(key);
        if (start < 0) return "";
        start += key.length();
        StringBuilder b = new StringBuilder();
        for (int i = start; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\') {
                char n = json.charAt(++i);
                if (n == 'n') b.append('\n');
                else if (n == 't') b.append('\t');
                else if (n == 'r') b.append('\r');
                else b.append(n);
            } else if (c == '"') break;
            else b.append(c);
        }
        return b.toString();
    }
}