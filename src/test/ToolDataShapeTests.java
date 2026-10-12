import java.net.InetSocketAddress;

/**
 * Item 3 root fix: a tool DECLARES raw machine output (ToolResult#data) instead of the engine guessing from the text.
 * A no-code HTTP plugin (a content API like joke.now) returns just the payload on success, declared data — so the
 * final reply is always written as prose and a later ${n} step receives clean content; a failure keeps its status.
 * The declaration rides the run trace into VyomEngine's synthesis decision. No lambdas; helpers take parameters.
 */
public class ToolDataShapeTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static com.sun.net.httpserver.HttpServer api(final int status, final String body) throws Exception {
        com.sun.net.httpserver.HttpServer s = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.createContext("/random_joke", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                byte[] b = body.getBytes(); ex.sendResponseHeaders(status, b.length); ex.getResponseBody().write(b); ex.close();
            }
        });
        s.start();
        return s;
    }

    public static void a_content_plugin_returns_clean_declared_data() throws Exception {
        com.sun.net.httpserver.HttpServer s = api(200, "{\"setup\":\"Why?\",\"punchline\":\"Because.\"}");
        try {
            PluginSpec spec = PluginSpec.http("joke.now", Tool.Risk.SAFE, true, "a joke", "GET",
                    "http://127.0.0.1:" + s.getAddress().getPort() + "/random_joke", "", "");
            ToolResult r = new PluginTool(spec, new Backends()).run(java.util.Map.of());
            check("data: a plugin success is ok (" + r.error() + ")", r.ok());
            check("data: …its output is the payload only — no 'HTTP 200' line", r.output() != null && r.output().startsWith("{\"setup\""));
            check("data: …declared machine data, so the reply is always written as prose", r.data());
        } finally { s.stop(0); }
        com.sun.net.httpserver.HttpServer f = api(404, "not found");
        try {
            PluginSpec spec = PluginSpec.http("joke.now", Tool.Risk.SAFE, true, "a joke", "GET",
                    "http://127.0.0.1:" + f.getAddress().getPort() + "/random_joke", "", "");
            ToolResult r = new PluginTool(spec, new Backends()).run(java.util.Map.of());
            check("data: a plugin failure keeps its status (it carries the meaning)", !r.ok() && r.error().startsWith("HTTP 404"));
        } finally { f.stop(0); }
    }

    public static void the_declaration_reaches_the_reply_decision() {
        RunContext ctx = new RunContext(new java.util.LinkedHashMap<>(), StepBudget.unlimited());
        ctx.record("joke.now", java.util.Map.of(), true, "{\"a\":1}", true);
        check("data: the run trace carries the tool's declaration", ctx.trace().get(0).data());
        check("data: declared data is rewritten even when short and prose-looking",
                VyomEngine.shouldSynthesize("Paris", "capital.api", true));
        check("data: undeclared short prose is left alone (unchanged behaviour)", !VyomEngine.shouldSynthesize("Paris", "capital.api", false));
        check("data: a chat tool is never rewritten, declared or not", !VyomEngine.shouldSynthesize("{\"a\":1}", "ask", true));
        check("data: older 4-arg trace entries default to not-data", !new RunContext.Executed("t", java.util.Map.of(), true, "x").data());
    }
}
