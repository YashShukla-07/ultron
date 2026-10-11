import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * McpClient - Vyom's Model Context Protocol client (the biggest ecosystem gap vs Claude Code). MCP is the
 * open standard that lets an agent borrow tools from any external server - filesystem, GitHub, Slack, a
 * database, hundreds of community servers - WITHOUT hand-coding a Java {@link Tool} for each. One client
 * here means Vyom inherits that whole ecosystem.
 *
 * Transport: the standard MCP <b>stdio</b> transport - the server is a child process; JSON-RPC 2.0 messages
 * are exchanged as newline-delimited JSON over its stdin/stdout (never Content-Length framed - that is LSP,
 * not MCP). One background thread pumps the server's stdout into a queue and another drains stderr, so a
 * chatty server can never deadlock us; {@link #request} writes one line and polls the queue for the reply
 * with a matching id, skipping notifications and log lines.
 *
 * Config lives in {@code <workspace>/mcp.json} in the same shape Claude Desktop / Cursor use, so an existing
 * config drops in unchanged:
 * <pre>{ "mcpServers": { "filesystem": { "command": "npx",
 *        "args": ["-y","@modelcontextprotocol/server-filesystem","/path"], "env": {"K":"V"} } } }</pre>
 *
 * Connections are lazy and cached per server name; the pure parsing helpers ({@link #parseConfig},
 * {@link #toolsFrom}, {@link #textFrom}) are static and side-effect-free so the unit suite exercises the
 * wire logic without a live server.
 */
public final class McpClient {

    private static final Gson GSON = new Gson();
    private static final Map<String, McpClient> CONNS = new ConcurrentHashMap<>();
    private static final Object CONNECT_LOCK = new Object();   // serialises connect() so a server is spawned once
    private static final int INBOX_CAP = 10_000;               // bound the reply queue: a chatty server can't OOM us

    static {
        // Lifecycle (the one owner of WHEN) closes every MCP server at exit — on the clean quit too, which runs
        // before Chromium's Runtime.halt() (that halt skips JVM hooks, so a hook alone used to leak the servers).
        Lifecycle.resource("mcp-servers", Lifecycle.Kind.PROCESS, "MCP tool servers: connected on first use, closed at exit")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return !CONNS.isEmpty(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return !CONNS.isEmpty(); } })
            .stop(new Runnable() { public void run() { shutdownAll(); } })
            .detail(new java.util.function.Supplier<String>() { public String get() {
                return CONNS.isEmpty() ? "" : "servers: " + String.join(", ", new java.util.TreeSet<>(CONNS.keySet())); } })
            .register();
    }

    /** A configured server: the command to launch and its args/env. */
    public record ServerSpec(String name, String command, List<String> args, Map<String, String> env) {}

    /** One tool a server advertises. */
    public record McpToolInfo(String name, String description) {}

    private final ServerSpec spec;
    private Process proc;
    private BufferedWriter toServer;
    private final LinkedBlockingQueue<String> inbox = new LinkedBlockingQueue<>(INBOX_CAP);
    private final AtomicInteger nextId = new AtomicInteger(1);
    private volatile boolean started = false;
    private List<McpToolInfo> cachedTools = new ArrayList<>();

    private McpClient(ServerSpec spec) { this.spec = spec; }

    // ---------- config ----------

    /** Path to the MCP config file ({@code <workspace>/mcp.json}). */
    public static Path configPath() { return Path.of(AppDirs.workspace(), "mcp.json"); }

    /** Parse an {@code mcp.json} body into server specs. Pure + static (unit-tested); tolerant of a missing
     *  "mcpServers" wrapper (accepts a bare map of name -> spec too). */
    public static Map<String, ServerSpec> parseConfig(String json) {
        Map<String, ServerSpec> out = new LinkedHashMap<>();
        if (json == null || json.isBlank()) return out;
        JsonObject root;
        try { root = JsonParser.parseString(json).getAsJsonObject(); }
        catch (Exception e) { return out; }
        JsonObject servers = root.has("mcpServers") && root.get("mcpServers").isJsonObject()
                ? root.getAsJsonObject("mcpServers") : root;
        for (String name : servers.keySet()) {
            JsonElement el = servers.get(name);
            if (!el.isJsonObject()) continue;
            JsonObject s = el.getAsJsonObject();
            if (!s.has("command")) continue;   // a bare map may hold non-server keys; skip them
            String command = s.get("command").getAsString();
            List<String> args = new ArrayList<>();
            if (s.has("args") && s.get("args").isJsonArray())
                for (JsonElement a : s.getAsJsonArray("args")) args.add(a.getAsString());
            Map<String, String> env = new LinkedHashMap<>();
            if (s.has("env") && s.get("env").isJsonObject()) {
                JsonObject e = s.getAsJsonObject("env");
                for (String k : e.keySet()) env.put(k, e.get(k).getAsString());
            }
            out.put(name, new ServerSpec(name, command, args, env));
        }
        return out;
    }

    /** Configured servers from disk, or empty if there is no config. */
    public static Map<String, ServerSpec> configuredServers() {
        try {
            Path p = configPath();
            if (!Files.isReadable(p)) return new LinkedHashMap<>();
            return parseConfig(Files.readString(p));
        } catch (Exception e) { return new LinkedHashMap<>(); }
    }

    // ---------- wire parsing (pure, unit-tested) ----------

    /** Tool infos from a {@code tools/list} response body. */
    public static List<McpToolInfo> toolsFrom(String responseBody) {
        List<McpToolInfo> out = new ArrayList<>();
        try {
            JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
            JsonObject result = root.getAsJsonObject("result");
            if (result == null) return out;
            JsonArray tools = result.getAsJsonArray("tools");
            if (tools == null) return out;
            for (JsonElement t : tools) {
                JsonObject o = t.getAsJsonObject();
                String n = o.has("name") ? o.get("name").getAsString() : "?";
                String d = o.has("description") && !o.get("description").isJsonNull()
                        ? o.get("description").getAsString() : "";
                out.add(new McpToolInfo(n, d));
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** Flatten a {@code tools/call} result into readable text: joins any content text parts, or reports the
     *  server's error. Pure + static. */
    public static String textFrom(String responseBody) {
        try {
            JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
            if (root.has("error") && root.get("error").isJsonObject()) {
                JsonObject err = root.getAsJsonObject("error");
                String m = err.has("message") ? err.get("message").getAsString() : err.toString();
                return "ERROR: " + m;
            }
            JsonObject result = root.getAsJsonObject("result");
            if (result == null) return responseBody;
            StringBuilder sb = new StringBuilder();
            JsonArray content = result.getAsJsonArray("content");
            if (content != null) {
                for (JsonElement c : content) {
                    JsonObject o = c.getAsJsonObject();
                    String type = o.has("type") ? o.get("type").getAsString() : "";
                    if ("text".equals(type) && o.has("text")) sb.append(o.get("text").getAsString()).append("\n");
                    else sb.append("[").append(type).append("]\n");
                }
            }
            String text = sb.toString().strip();
            if (result.has("isError") && result.get("isError").getAsBoolean())
                return "ERROR: " + (text.isEmpty() ? "tool reported failure" : text);
            return text.isEmpty() ? result.toString() : text;
        } catch (Exception e) {
            return responseBody;
        }
    }

    // ---------- live connection ----------

    /** Lazily connect (or reuse) the client for a configured server. Throws with a clear message if the
     *  server is not configured or the process cannot start / handshake. */
    public static McpClient connect(String server) throws Exception {
        McpClient existing = CONNS.get(server);
        if (existing != null && existing.isAlive()) return existing;
        // Serialise creation so two callers can't spawn the same server twice (double-check inside the lock).
        synchronized (CONNECT_LOCK) {
            existing = CONNS.get(server);
            if (existing != null && existing.isAlive()) return existing;
            ServerSpec spec = configuredServers().get(server);
            if (spec == null) throw new IllegalArgumentException("no MCP server named '" + server + "' in " + configPath());
            McpClient c = new McpClient(spec);
            c.start();                 // destroys its own process on handshake failure (see start())
            CONNS.put(server, c);      // only cache a fully-started, healthy connection
            return c;
        }
    }

    private boolean isAlive() { return started && proc != null && proc.isAlive(); }

    private synchronized void start() throws Exception {
        try {
            List<String> argv = new ArrayList<>();
            argv.add(spec.command());
            argv.addAll(spec.args());
            ProcessBuilder pb = new ProcessBuilder(argv);
            pb.environment().putAll(spec.env());
            proc = pb.start();

            BufferedReader fromServer = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8));
            toServer = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));

            Thread pump = new Thread(() -> {
                try {
                    String line;
                    while ((line = fromServer.readLine()) != null)
                        if (!inbox.offer(line)) { inbox.poll(); inbox.offer(line); }   // full -> drop oldest, never block/OOM
                } catch (Exception ignored) {}
            }, "mcp-" + spec.name() + "-stdout");
            pump.setDaemon(true); pump.start();

            Thread errDrain = new Thread(() -> {
                try (BufferedReader er = new BufferedReader(new InputStreamReader(proc.getErrorStream(), StandardCharsets.UTF_8))) {
                    while (er.readLine() != null) { /* discard: many servers log to stderr */ }
                } catch (Exception ignored) {}
            }, "mcp-" + spec.name() + "-stderr");
            errDrain.setDaemon(true); errDrain.start();

            // JSON-RPC handshake: initialize -> initialized notification -> cache tools/list.
            JsonObject initParams = new JsonObject();
            initParams.addProperty("protocolVersion", "2024-11-05");
            initParams.add("capabilities", new JsonObject());
            JsonObject clientInfo = new JsonObject();
            clientInfo.addProperty("name", "Vyom");
            clientInfo.addProperty("version", "1.0");
            initParams.add("clientInfo", clientInfo);
            request("initialize", initParams, 20_000);
            notify("notifications/initialized", new JsonObject());

            JsonObject listResp = request("tools/list", new JsonObject(), 15_000);
            cachedTools = toolsFrom(GSON.toJson(listResp));
            started = true;   // only healthy once the full handshake + tools/list succeeded
        } catch (Exception e) {
            // Never leak the child process on a failed handshake.
            if (proc != null) { try { proc.destroyForcibly(); } catch (Exception ignored) {} }
            throw e;
        }
    }

    /** Send a JSON-RPC request and block for its matching reply (skipping notifications/log lines). */
    private synchronized JsonObject request(String method, JsonObject params, long timeoutMs) throws Exception {
        int id = nextId.getAndIncrement();
        JsonObject req = new JsonObject();
        req.addProperty("jsonrpc", "2.0");
        req.addProperty("id", id);
        req.addProperty("method", method);
        req.add("params", params == null ? new JsonObject() : params);
        writeLine(GSON.toJson(req));

        String wantId = String.valueOf(id);
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (Abort.stopped()) throw new IllegalStateException("cancelled");   // voice barge-in / stop
            if (!proc.isAlive() && inbox.isEmpty()) throw new IllegalStateException("MCP server '" + spec.name() + "' exited");
            // Poll in short slices so an Abort or a dead server is noticed promptly, not only at the deadline.
            long remaining = deadline - System.currentTimeMillis();
            String line = inbox.poll(Math.max(1, Math.min(250, remaining)), TimeUnit.MILLISECONDS);
            if (line == null) continue;
            JsonObject msg;
            try { msg = JsonParser.parseString(line).getAsJsonObject(); }
            catch (Exception e) { continue; }   // non-JSON server chatter
            if (!msg.has("id") || msg.get("id").isJsonNull()) continue;   // a notification -> ignore
            String gotId;
            try { gotId = msg.get("id").getAsJsonPrimitive().getAsString(); }   // number or string id, robustly
            catch (Exception e) { continue; }
            if (wantId.equals(gotId)) return msg;
            // else: a reply to another id -> ignore
        }
        throw new IllegalStateException("MCP '" + spec.name() + "." + method + "' timed out after " + timeoutMs + "ms");
    }

    private void notify(String method, JsonObject params) throws Exception {
        JsonObject n = new JsonObject();
        n.addProperty("jsonrpc", "2.0");
        n.addProperty("method", method);
        n.add("params", params == null ? new JsonObject() : params);
        writeLine(GSON.toJson(n));
    }

    private void writeLine(String json) throws Exception {
        toServer.write(json);
        toServer.write("\n");
        toServer.flush();
    }

    /** The tools this server advertises (cached at connect). */
    public List<McpToolInfo> tools() { return cachedTools; }

    /** Call a tool. {@code argsJson} is a JSON object string (or null/blank for no args). Returns readable text. */
    public String call(String tool, String argsJson) throws Exception {
        JsonObject arguments = new JsonObject();
        if (argsJson != null && !argsJson.isBlank()) {
            try { arguments = JsonParser.parseString(argsJson).getAsJsonObject(); }
            catch (Exception e) { throw new IllegalArgumentException("args must be a JSON object: " + e.getMessage()); }
        }
        JsonObject params = new JsonObject();
        params.addProperty("name", tool);
        params.add("arguments", arguments);
        JsonObject resp = request("tools/call", params, 60_000);
        return textFrom(GSON.toJson(resp));
    }

    /** Close every open connection (best-effort). */
    public static void shutdownAll() {
        for (McpClient c : CONNS.values()) {
            try { if (c.proc != null) c.proc.destroy(); } catch (Exception ignored) {}
        }
        CONNS.clear();
    }
}
