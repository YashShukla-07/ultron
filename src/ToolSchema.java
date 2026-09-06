import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ToolSchema (JARVIS-ROADMAP #2 - native structured tool-calling) - the bridge between Vyom's tools and a
 * model's native function-calling API. The planner has always spoken to the model in a hand-rolled
 * {@code tool | key=value} text format that small models sometimes mis-format; this offers the RELIABLE
 * alternative: send the tools as JSON schemas, and read back a structured {@code tool_call} object instead of
 * parsing prose. It is ADDITIVE - the text parser stays the guaranteed fallback - so a model that ignores or
 * botches the native call simply falls through to the old path.
 *
 * One real gotcha this handles: OpenAI/most providers require a function name matching {@code ^[A-Za-z0-9_-]+$},
 * but Vyom's tool names are dotted ({@code fs.find}, {@code web.search}). So the schema maps {@code .} -> {@code __}
 * on the way out and back on the way in, and {@link #parseToolCall} returns the ORIGINAL dotted name. Pure +
 * static, so both directions are fully unit-testable without a live model.
 */
public final class ToolSchema {

    private ToolSchema() {}
    private static final Gson GSON = new Gson();

    /** provider-safe function name for a dotted tool name (fs.find -> fs__find). */
    static String encodeName(String tool) { return tool.replace(".", "__"); }
    /** back to the real dotted tool name (fs__find -> fs.find). */
    static String decodeName(String fn) { return fn.replace("__", "."); }

    /**
     * The OpenAI-style {@code tools} array for a set of tools: each becomes a function with its description and a
     * simple string-typed parameter per argName (all required). Returns "[]" for no tools. Pure + static.
     */
    public static String toolsJson(java.util.Collection<Tool> tools) {
        JsonArray arr = new JsonArray();
        if (tools != null) for (Tool t : tools) {
            JsonObject params = new JsonObject();
            params.addProperty("type", "object");
            JsonObject props = new JsonObject();
            JsonArray required = new JsonArray();
            for (String arg : t.argNames()) {
                JsonObject p = new JsonObject();
                p.addProperty("type", "string");
                p.addProperty("description", arg);
                props.add(arg, p);
                required.add(arg);
            }
            params.add("properties", props);
            params.add("required", required);

            JsonObject fn = new JsonObject();
            fn.addProperty("name", encodeName(t.name()));
            fn.addProperty("description", t.description());
            fn.add("parameters", params);

            JsonObject entry = new JsonObject();
            entry.addProperty("type", "function");
            entry.add("function", fn);
            arr.add(entry);
        }
        return GSON.toJson(arr);
    }

    /**
     * Parse a chat-completions response body into a {@link Step} from its first {@code tool_call}, or null when
     * the model returned no tool call (so the caller falls back to the text path). Tolerant of arguments given
     * as a JSON string (the OpenAI norm) or an inline object. Pure + static.
     */
    public static Step parseToolCall(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) return null;
        try {
            JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
            JsonArray choices = root.getAsJsonArray("choices");
            if (choices == null || choices.isEmpty()) return null;
            JsonObject msg = choices.get(0).getAsJsonObject().getAsJsonObject("message");
            if (msg == null) return null;
            JsonArray calls = msg.getAsJsonArray("tool_calls");
            if (calls == null || calls.isEmpty()) return null;
            JsonObject fn = calls.get(0).getAsJsonObject().getAsJsonObject("function");
            if (fn == null || !fn.has("name")) return null;
            String tool = decodeName(fn.get("name").getAsString());

            Map<String, Object> args = new LinkedHashMap<>();
            if (fn.has("arguments") && !fn.get("arguments").isJsonNull()) {
                JsonObject a = fn.get("arguments").isJsonPrimitive()
                        ? JsonParser.parseString(fn.get("arguments").getAsString()).getAsJsonObject()  // args as a JSON string
                        : fn.get("arguments").getAsJsonObject();                                        // args as an inline object
                for (String k : a.keySet()) {
                    var v = a.get(k);
                    args.put(k, v.isJsonPrimitive() ? v.getAsString() : v.toString());
                }
            }
            return new Step(tool, args);
        } catch (Exception e) {
            return null;   // any malformed response -> fall back to the text path
        }
    }
}
