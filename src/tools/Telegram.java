import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal Telegram Bot API client — the one messaging channel that supports FULLY automated send AND receive
 * with no OS permissions and no clicking. The bot token lives in keys.env (TELEGRAM_BOT_TOKEN), never in source.
 *
 *   send(chatId, text)      -> POST sendMessage (a send utility; outbound messaging is otherwise handled by cua).
 *   poll(offset, timeout)   -> long-poll getUpdates for inbound messages (used by the {@link Doot} agent).
 *
 * {@link #parseUpdates} is pure and unit-tested; the network methods fail soft (empty/`error string`), never throw.
 */
public final class Telegram {

    private Telegram() {}

    public static boolean configured() {
        String t = Env.get("TELEGRAM_BOT_TOKEN");
        return t != null && !t.isBlank();
    }

    /** One inbound text message. {@code chatId} is where a reply goes; {@code from} is the sender's display name. */
    public record Update(long updateId, String chatId, String from, String text) {}

    /** Send a text message to a chat. Returns null on success, else a human error string. */
    public static String send(String chatId, String text) {
        String token = Env.get("TELEGRAM_BOT_TOKEN");
        if (token == null || token.isBlank()) return "TELEGRAM_BOT_TOKEN isn't set in keys.env";
        if (chatId == null || chatId.isBlank()) return "no Telegram chat id to send to";
        try {
            JsonObject body = new JsonObject();
            body.addProperty("chat_id", chatId);
            body.addProperty("text", text == null ? "" : text);
            HttpRequest req = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + token + "/sendMessage"))
                    .timeout(Duration.ofSeconds(20))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                    .build();
            HttpResponse<String> r = Http.CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() < 400) return null;
            return "Telegram send failed (HTTP " + r.statusCode() + "): " + r.body();
        } catch (Exception e) {
            return "Telegram send failed: " + e.getMessage();
        }
    }

    /** Long-poll for new updates after {@code offset}. Returns parsed text messages (possibly empty); never throws. */
    public static List<Update> poll(long offset, int timeoutSec) {
        String token = Env.get("TELEGRAM_BOT_TOKEN");
        if (token == null || token.isBlank()) return List.of();
        try {
            String url = "https://api.telegram.org/bot" + token + "/getUpdates?timeout=" + timeoutSec + "&offset=" + offset;
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(timeoutSec + 10L))
                    .GET().build();
            HttpResponse<String> r = Http.CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() >= 400) return List.of();
            return parseUpdates(r.body());
        } catch (Exception e) {
            return List.of();
        }
    }

    /** Parse a getUpdates JSON body into inbound text messages. Pure + unit-tested; tolerant of junk/non-text. */
    public static List<Update> parseUpdates(String json) {
        List<Update> out = new ArrayList<>();
        if (json == null || json.isBlank()) return out;
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            if (!root.has("ok") || !root.get("ok").getAsBoolean()) return out;
            if (!root.has("result") || !root.get("result").isJsonArray()) return out;
            JsonArray result = root.getAsJsonArray("result");
            for (JsonElement el : result) {
                if (!el.isJsonObject()) continue;
                JsonObject u = el.getAsJsonObject();
                if (!u.has("update_id")) continue;
                long id = u.get("update_id").getAsLong();
                JsonObject m = u.has("message") ? u.getAsJsonObject("message")
                             : u.has("edited_message") ? u.getAsJsonObject("edited_message") : null;
                if (m == null || !m.has("text") || !m.has("chat")) continue;
                String text = m.get("text").getAsString();
                String chatId = m.getAsJsonObject("chat").get("id").getAsString();
                String from = "there";
                if (m.has("from") && m.get("from").isJsonObject()) {
                    JsonObject f = m.getAsJsonObject("from");
                    from = f.has("first_name") ? f.get("first_name").getAsString()
                         : f.has("username")   ? f.get("username").getAsString()
                         : "there";
                }
                out.add(new Update(id, chatId, from, text));
            }
        } catch (Exception ignore) { /* malformed body -> no updates */ }
        return out;
    }
}
