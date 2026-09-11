import java.net.URI;
import java.net.http.WebSocket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;

/**
 * ws - a real WebSocket client (persistent, bidirectional), closing the "only one-off HTTP, no
 * WebSocket / real-time push" gap. Built on the JDK's java.net.http.WebSocket via the shared
 * {@link Http#CLIENT}. A connection is kept open server-side; inbound frames buffer until drained with
 * op=recv. WRITE: it opens an outbound connection and can send data, so it is gated.
 */
public class WebSocketTool implements Tool {

    private static final int MAX_BUFFER = 500;

    private static final class Conn implements WebSocket.Listener {
        WebSocket ws;
        final ConcurrentLinkedQueue<String> inbox = new ConcurrentLinkedQueue<>();
        final StringBuilder partial = new StringBuilder();
        volatile boolean closed = false;

        public void onOpen(WebSocket webSocket) { webSocket.request(1); }

        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partial.append(data);
            if (last) {
                if (inbox.size() < MAX_BUFFER) inbox.add(partial.toString());
                partial.setLength(0);
            }
            webSocket.request(1);
            return null;
        }

        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            closed = true; return null;
        }
        public void onError(WebSocket webSocket, Throwable error) {
            closed = true;
            if (inbox.size() < MAX_BUFFER) inbox.add("[error] " + error.getMessage());
        }
    }

    private static final Map<String, Conn> CONNS = new ConcurrentHashMap<>();

    public String name() { return "ws"; }

    public String description() {
        return "Use a WebSocket connection. Args: op (connect|send|recv|close). connect: url (ws:// or "
             + "wss://) -> returns a connection id. send: id, text. recv: id -> drains buffered inbound "
             + "messages. close: id. Keeps the socket open across calls for real-time streams.";
    }

    public List<String> argNames() { return List.of("op", "url", "id", "text"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (connect|send|recv|close)");

        switch (op.toLowerCase()) {
            case "connect" -> {
                String url = Proc.str(args, "url");
                if (url == null) return ToolResult.fail("connect needs 'url'");
                try {
                    Conn c = new Conn();
                    WebSocket ws = Http.CLIENT.newWebSocketBuilder()
                            .buildAsync(URI.create(url), c).get(15, TimeUnit.SECONDS);
                    c.ws = ws;
                    String id = "ws" + Long.toHexString(System.nanoTime());
                    CONNS.put(id, c);
                    return ToolResult.ok("connected " + id + " -> " + url);
                } catch (Exception e) {
                    return ToolResult.fail("connect failed: " + rootMsg(e));
                }
            }
            case "send" -> {
                Conn c = conn(args);
                if (c == null) return ToolResult.fail("no such connection");
                if (c.closed) return ToolResult.fail("connection is closed");
                String text = Proc.str(args, "text");
                if (text == null) return ToolResult.fail("send needs 'text'");
                try {
                    c.ws.sendText(text, true).get(10, TimeUnit.SECONDS);
                    return ToolResult.ok("sent " + text.length() + " chars");
                } catch (Exception e) { return ToolResult.fail("send failed: " + rootMsg(e)); }
            }
            case "recv" -> {
                Conn c = conn(args);
                if (c == null) return ToolResult.fail("no such connection");
                StringBuilder sb = new StringBuilder();
                String m; int n = 0;
                while ((m = c.inbox.poll()) != null) { sb.append(m).append('\n'); n++; }
                if (n == 0) return ToolResult.ok(c.closed ? "(closed, no messages)" : "(no messages yet)");
                return ToolResult.ok(sb.toString().strip());
            }
            case "close" -> {
                String id = Proc.str(args, "id");
                Conn c = id == null ? null : CONNS.remove(id);
                if (c == null) return ToolResult.fail("no such connection");
                try { c.ws.sendClose(WebSocket.NORMAL_CLOSURE, "bye"); } catch (Exception ignored) {}
                return ToolResult.ok("closed " + id);
            }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
    }

    private Conn conn(Map<String, Object> args) {
        String id = Proc.str(args, "id");
        return id == null ? null : CONNS.get(id);
    }

    private static String rootMsg(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null) t = t.getCause();
        return t.getMessage() == null ? t.toString() : t.getMessage();
    }
}
