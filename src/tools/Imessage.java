import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Read INCOMING iMessages from the local Messages database so the {@link Doot} agent can notify you and let you
 * "reply". There is no API for this — the only source is {@code ~/Library/Messages/chat.db}, which macOS guards
 * with Full Disk Access. It's OPT-IN ({@code VYOM_IMESSAGE_WATCH=1} in keys.env) because it reads your messages.
 *
 * Two wrinkles handled here:
 *   - Locking/quoting: we query with {@code sqlite3 -json}, so a message containing tabs/newlines/quotes can't
 *     corrupt parsing (unlike TSV).
 *   - On recent macOS {@code message.text} is often NULL and the real text lives in a binary {@code attributedBody}
 *     typedstream blob; {@link #decodeAttributedBody} extracts the text from it as a best effort.
 *
 * The pure parsers ({@link #parseRows}, {@link #decodeAttributedBody}) are unit-tested without touching the DB.
 */
public final class Imessage {

    private Imessage() {}

    public static boolean enabled() {
        String v = Env.get("VYOM_IMESSAGE_WATCH");
        return v != null && (v.equals("1") || v.equalsIgnoreCase("true") || v.equalsIgnoreCase("yes"));
    }

    static Path chatDb() { return Path.of(System.getProperty("user.home"), "Library", "Messages", "chat.db"); }

    /** One inbound message. {@code handle} is the sender's phone/email (also where a reply goes). */
    public record Msg(long rowId, String handle, String text) {}

    /** The current highest ROWID — the starting cursor, so we never replay old history. Null if the DB can't be read. */
    public static Long maxRowId() {
        ToolResult r = Proc.run(List.of("sqlite3", chatDb().toString(), "SELECT COALESCE(MAX(ROWID),0) FROM message"), 8);
        if (!r.ok()) return null;
        try { return Long.parseLong(r.output().strip()); } catch (Exception e) { return null; }
    }

    /** Incoming messages with ROWID greater than {@code sinceRowId}. Null when the DB can't be read (no access). */
    public static List<Msg> since(long sinceRowId) {
        String sql = "SELECT m.ROWID AS rowid, COALESCE(h.id,'') AS handle, COALESCE(m.text,'') AS text, "
                   + "COALESCE(hex(m.attributedBody),'') AS ab FROM message m "
                   + "LEFT JOIN handle h ON m.handle_id = h.ROWID "
                   + "WHERE m.ROWID > " + sinceRowId + " AND m.is_from_me = 0 "
                   + "ORDER BY m.ROWID ASC LIMIT 20";
        ToolResult r = Proc.run(List.of("sqlite3", "-json", chatDb().toString(), sql), 10);
        if (!r.ok()) return null;   // locked, or Full Disk Access not granted
        return parseRows(r.output());
    }

    /** Parse {@code sqlite3 -json} rows into messages, decoding attributedBody when the text column is empty. */
    public static List<Msg> parseRows(String json) {
        List<Msg> out = new ArrayList<>();
        if (json == null || json.isBlank()) return out;
        try {
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonArray()) return out;
            JsonArray rows = root.getAsJsonArray();
            for (JsonElement el : rows) {
                if (!el.isJsonObject()) continue;
                JsonObject o = el.getAsJsonObject();
                long rowId = o.has("rowid") ? o.get("rowid").getAsLong() : 0;
                String handle = o.has("handle") ? o.get("handle").getAsString() : "";
                String text = o.has("text") ? o.get("text").getAsString() : "";
                if (text == null || text.isBlank()) {
                    String ab = o.has("ab") ? o.get("ab").getAsString() : "";
                    text = decodeAttributedBody(ab);
                }
                if (text != null && !text.isBlank())
                    out.add(new Msg(rowId, handle, text.strip()));
            }
        } catch (Exception ignore) { /* malformed -> nothing */ }
        return out;
    }

    /** Best-effort extraction of the message text from a hex-encoded NSAttributedString typedstream blob.
     *  Finds the class marker, then the length-prefixed UTF-8 body (streamtyped 0x81/0x82 length encoding). */
    public static String decodeAttributedBody(String hex) {
        if (hex == null || hex.isBlank()) return "";
        byte[] b = hexToBytes(hex);
        if (b == null) return "";
        int i = indexOf(b, "NSString".getBytes(StandardCharsets.ISO_8859_1));
        if (i < 0) return "";
        int plus = -1;
        for (int k = i + 8; k < b.length; k++) if ((b[k] & 0xff) == 0x2B) { plus = k; break; }   // 0x2B '+' precedes the length
        if (plus < 0 || plus + 1 >= b.length) return "";
        int p = plus + 1, marker = b[p] & 0xff, len, start;
        if (marker == 0x81)      { if (p + 2 > b.length) return ""; len = b[p + 1] & 0xff;                             start = p + 2; }
        else if (marker == 0x82) { if (p + 3 > b.length) return ""; len = (b[p + 1] & 0xff) | ((b[p + 2] & 0xff) << 8); start = p + 3; }
        else                     { len = marker;                                                                      start = p + 1; }
        if (len <= 0 || start + len > b.length) return "";
        return new String(b, start, len, StandardCharsets.UTF_8);
    }

    private static byte[] hexToBytes(String hex) {
        int n = hex.length();
        if ((n & 1) != 0) return null;
        byte[] out = new byte[n / 2];
        try {
            for (int i = 0; i < n; i += 2)
                out[i / 2] = (byte) ((Character.digit(hex.charAt(i), 16) << 4) | Character.digit(hex.charAt(i + 1), 16));
        } catch (Exception e) { return null; }
        return out;
    }

    private static int indexOf(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i <= hay.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (hay[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }
}
