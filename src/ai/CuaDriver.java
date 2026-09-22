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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * CuaDriver - Vyom's bridge to the cua desktop-automation engine (https://github.com/trycua/cua).
 *
 * cua Driver is the HANDS: it inspects native macOS apps and clicks/types/scrolls on them in the BACKGROUND
 * (without stealing the pointer or focus). Vyom is the BRAIN - a vision model looks at what cua sees and decides
 * the next action. They speak over cua's stable MCP interface (`cua-driver mcp`, JSON-RPC 2.0 over stdio).
 *
 * Two deliberate design choices:
 *   1. RUNTIME DISCOVERY, NOT KEYWORDS. The available actions are read live from the driver (tools/list) - never
 *      hardcoded here - so Vyom adapts to whatever this driver version exposes and the model reasons over the real
 *      capabilities, instead of matching fixed trigger words. Routing to the desktop tools is likewise semantic
 *      (the planner chooses them by understanding the request), never a keyword rule.
 *   2. FULLY OPTIONAL. Every method degrades to a clear "not installed" result when the `cua-driver` binary is
 *      absent, so the app is completely unaffected until the user installs it:
 *          curl -fsSL https://cua.ai/driver/install.sh | bash
 *
 * A fresh short-lived `cua-driver mcp` process backs each call for now (simple + robust); a persistent session is
 * a later optimization. Nothing here performs an action on its own - the tools above gate every write.
 */
public class CuaDriver {

    /** MCP revision cua Driver retains for compatibility (see its mcp-protocol-and-skills.md). */
    private static final String PROTOCOL = "2025-06-18";
    private static final Gson GSON = new Gson();

    private static volatile String cachedBin;      // resolved binary path ("" = looked and found none)
    private static volatile long lastProbe;         // when availability was last checked
    private static volatile boolean lastAvailable;
    private static final long PROBE_TTL_MS = 30_000; // don't re-scan the filesystem on every call

    /** The install hint shown wherever the driver is missing - one place, so every tool says the same thing. */
    public static final String INSTALL_HINT =
        "cua-driver isn't installed yet. Install it (once) with:\n"
      + "  curl -fsSL https://cua.ai/driver/install.sh | bash\n"
      + "then grant Accessibility permission when macOS asks. (Set CUA_DRIVER_BIN if it's on an unusual path.)";

    /** Resolve the cua-driver executable: explicit env override, then PATH, then the usual install locations. */
    private static String binary() {
        String c = cachedBin;
        if (c != null) return c.isEmpty() ? null : c;
        String found = resolveBinary();
        cachedBin = found == null ? "" : found;
        return found;
    }

    private static String resolveBinary() {
        String env = Env.get("CUA_DRIVER_BIN");
        if (env != null && !env.isBlank() && new java.io.File(env.trim()).canExecute()) return env.trim();
        // command -v honours the user's PATH (works from a Finder launch via the login shell)
        try {
            Process p = new ProcessBuilder("sh", "-lc", "command -v cua-driver").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            p.waitFor(3, TimeUnit.SECONDS);
            if (!out.isBlank() && new java.io.File(out).canExecute()) return out;
        } catch (Exception ignored) {}
        for (String dir : List.of("/opt/homebrew/bin", "/usr/local/bin",
                System.getProperty("user.home") + "/.local/bin",
                System.getProperty("user.home") + "/.cua/bin")) {
            java.io.File f = new java.io.File(dir, "cua-driver");
            if (f.canExecute()) return f.getAbsolutePath();
        }
        return null;
    }

    /** Is the driver installed and runnable right now? Cached briefly so the hot path never re-scans. */
    public static boolean available() {
        long now = System.currentTimeMillis();
        if (now - lastProbe < PROBE_TTL_MS) return lastAvailable;
        lastProbe = now;
        String bin = binary();
        boolean ok = false;
        if (bin != null) {
            try {
                Process p = new ProcessBuilder(bin, "--version").redirectErrorStream(true).start();
                ok = p.waitFor(4, TimeUnit.SECONDS) && p.exitValue() == 0;
                if (!ok) p.destroyForcibly();
            } catch (Exception e) { ok = false; }
        }
        lastAvailable = ok;
        return ok;
    }

    /** The action verbs this driver build exposes right now (name + one-line description), read live via MCP.
     *  Returns an empty list when the driver is missing or discovery fails - the caller decides what to say. */
    public static List<Cap> discover() {
        List<Cap> caps = new ArrayList<>();
        if (!available()) return caps;
        try (Session s = Session.open(binary())) {
            if (s == null) return caps;
            s.initialize(6);
            JsonObject res = s.request("tools/list", new JsonObject(), 6);
            if (res != null && res.has("tools") && res.get("tools").isJsonArray())
                for (JsonElement e : res.getAsJsonArray("tools")) {
                    JsonObject t = e.getAsJsonObject();
                    caps.add(new Cap(str(t, "name"), str(t, "description")));
                }
        } catch (Exception e) { Fault.note("cua.discover", e); }
        return caps;
    }

    /** Call one discovered tool by name with the given arguments; returns the raw result JSON, or null on failure.
     *  Callers pass the EXACT tool name discovered at runtime - this class never invents or matches verbs itself. */
    public static JsonObject callTool(String name, JsonObject arguments, int timeoutSec) {
        if (name == null || name.isBlank() || !available()) return null;
        try (Session s = Session.open(binary())) {
            if (s == null) return null;
            s.initialize(timeoutSec);
            JsonObject params = new JsonObject();
            params.addProperty("name", name);
            params.add("arguments", arguments == null ? new JsonObject() : arguments);
            return s.request("tools/call", params, timeoutSec);
        } catch (Exception e) { Fault.note("cua.call:" + name, e); return null; }
    }

    /** A discovered capability: the driver's own tool name + its self-described purpose (data for the model). */
    public static final class Cap {
        public final String name, description;
        Cap(String name, String description) { this.name = name; this.description = description == null ? "" : description; }
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    // ---- a minimal, self-contained JSON-RPC-over-stdio MCP session (one short-lived driver process) ----------

    /** One `cua-driver mcp` process: writes newline-delimited JSON-RPC to stdin, reads responses off a queue fed
     *  by a background reader thread so every await is bounded by a real timeout (a stalled driver can't hang us). */
    private static final class Session implements AutoCloseable {
        private final Process proc;
        private final BufferedWriter in;
        private final BlockingQueue<JsonObject> responses = new ArrayBlockingQueue<>(64);
        private final Thread reader;
        private int nextId = 1;

        private Session(Process proc) {
            this.proc = proc;
            this.in = new BufferedWriter(new OutputStreamWriter(proc.getOutputStream(), StandardCharsets.UTF_8));
            this.reader = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = r.readLine()) != null) {
                        line = line.strip();
                        if (line.isEmpty() || line.charAt(0) != '{') continue;      // skip banners / non-JSON noise
                        try { responses.offer(JsonParser.parseString(line).getAsJsonObject()); } catch (Exception ignored) {}
                    }
                } catch (Exception ignored) {}
            }, "cua-mcp-reader");
            this.reader.setDaemon(true);
            this.reader.start();
        }

        static Session open(String bin) {
            try {
                ProcessBuilder pb = new ProcessBuilder(bin, "mcp");     // stdout = protocol; keep stderr separate
                pb.redirectError(ProcessBuilder.Redirect.DISCARD);
                return new Session(pb.start());
            } catch (Exception e) { Fault.note("cua.spawn", e); return null; }
        }

        /** MCP handshake: initialize, then the initialized notification. Best-effort; failures surface on use. */
        void initialize(int timeoutSec) {
            JsonObject params = new JsonObject();
            params.addProperty("protocolVersion", PROTOCOL);
            params.add("capabilities", new JsonObject());
            JsonObject client = new JsonObject();
            client.addProperty("name", "vyom");
            client.addProperty("version", "1");
            params.add("clientInfo", client);
            request("initialize", params, timeoutSec);
            notify("notifications/initialized", new JsonObject());
        }

        /** Send a request and wait (bounded) for the response whose id matches. Returns the "result" object, or null. */
        JsonObject request(String method, JsonObject params, int timeoutSec) {
            int id = nextId++;
            JsonObject msg = new JsonObject();
            msg.addProperty("jsonrpc", "2.0");
            msg.addProperty("id", id);
            msg.addProperty("method", method);
            msg.add("params", params);
            if (!write(msg)) return null;
            long deadline = System.currentTimeMillis() + timeoutSec * 1000L;
            while (System.currentTimeMillis() < deadline) {
                JsonObject r;
                try { r = responses.poll(250, TimeUnit.MILLISECONDS); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); return null; }
                if (r == null) continue;
                if (r.has("id") && r.get("id").isJsonPrimitive() && r.get("id").getAsInt() == id)
                    return r.has("result") && r.get("result").isJsonObject() ? r.getAsJsonObject("result") : null;
            }
            return null;   // timed out - the caller degrades gracefully
        }

        private void notify(String method, JsonObject params) {
            JsonObject msg = new JsonObject();
            msg.addProperty("jsonrpc", "2.0");
            msg.addProperty("method", method);
            msg.add("params", params);
            write(msg);
        }

        private boolean write(JsonObject msg) {
            try { in.write(GSON.toJson(msg)); in.write("\n"); in.flush(); return true; }
            catch (Exception e) { return false; }
        }

        @Override public void close() {
            try { in.close(); } catch (Exception ignored) {}
            try { proc.destroy(); if (!proc.waitFor(2, TimeUnit.SECONDS)) proc.destroyForcibly(); }
            catch (Exception ignored) { proc.destroyForcibly(); }
        }
    }
}
