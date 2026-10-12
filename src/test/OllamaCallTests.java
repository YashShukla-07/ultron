import java.io.OutputStream;
import java.net.InetSocketAddress;

/**
 * OllamaCall — every local model call streams and is bounded by FIRST-TOKEN + STALL budgets (+ a ceiling) instead of
 * one TOTAL timeout. Proven over a fake streaming Ollama: a slow-but-alive model that runs far past every budget
 * except the stall one COMPLETES (the old total timeout killed exactly this — the 30B chair); a model that goes
 * silent mid-answer is cut off promptly (the old streaming path would hang forever); a slow cold load is not
 * mistaken for a stall; the final line's stats are parsed; an early stop (barge-in) ends the read.
 * No lambdas; helpers take parameters.
 */
public class OllamaCallTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** A fake /api/generate that waits {@code firstMs}, then streams {@code n} tokens every {@code gapMs}, optionally
     *  going silent after {@code silentAfter} tokens, then the done line. */
    static com.sun.net.httpserver.HttpServer fake(final long firstMs, final int n, final long gapMs, final int silentAfter) throws Exception {
        com.sun.net.httpserver.HttpServer srv = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        srv.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        srv.createContext("/api/generate", new com.sun.net.httpserver.HttpHandler() {
            public void handle(com.sun.net.httpserver.HttpExchange ex) throws java.io.IOException {
                ex.getRequestBody().readAllBytes();
                try {
                    Thread.sleep(firstMs);
                    ex.sendResponseHeaders(200, 0);
                    OutputStream o = ex.getResponseBody();
                    for (int i = 0; i < n; i++) {
                        if (silentAfter >= 0 && i == silentAfter) Thread.sleep(60_000);   // goes silent (stuck)
                        o.write(("{\"response\":\"t" + i + " \",\"done\":false}\n").getBytes()); o.flush();
                        Thread.sleep(gapMs);
                    }
                    o.write("{\"response\":\"\",\"done\":true,\"load_duration\":11,\"prompt_eval_duration\":22,\"eval_duration\":33,\"eval_count\":44}\n".getBytes());
                    o.flush(); o.close();
                } catch (Exception gone) { try { ex.close(); } catch (Exception ignored) {} }
            }
        });
        srv.start();
        return srv;
    }
    static String base(com.sun.net.httpserver.HttpServer s) { return "http://127.0.0.1:" + s.getAddress().getPort(); }
    static com.google.gson.JsonObject body(String model) { com.google.gson.JsonObject b = new com.google.gson.JsonObject(); b.addProperty("model", model); return b; }

    public static void slow_but_alive_model_completes() throws Exception {
        // 12 tokens 400 ms apart = ~4.8 s total, far past a 1.5 s first-token budget's worth of "total time" — the old
        // total timeout would have abandoned it. Stall budget 1 s is never exceeded, so it must complete.
        com.sun.net.httpserver.HttpServer s = fake(200, 12, 400, -1);
        try {
            OllamaCall.Result r = OllamaCall.generate(java.net.http.HttpClient.newHttpClient(), base(s), body("m"),
                    new OllamaCall.Budget(1_500, 1_000, 60_000), null, null);
            check("ollama-call: a slow-but-alive model completes (ok=" + r.ok() + ")", r.ok() && !r.stalled());
            check("ollama-call: the full text arrives", r.text().startsWith("t0 ") && r.text().contains("t11 "));
            check("ollama-call: the final line's stats are parsed", r.loadNs() == 11 && r.pevalNs() == 22 && r.evalNs() == 33 && r.evalCount() == 44);
        } finally { s.stop(0); }
    }

    public static void a_model_that_goes_silent_is_cut_off_promptly() throws Exception {
        com.sun.net.httpserver.HttpServer s = fake(100, 10, 100, 3);
        try {
            long t0 = System.currentTimeMillis();
            OllamaCall.Result r = OllamaCall.generate(java.net.http.HttpClient.newHttpClient(), base(s), body("m"),
                    new OllamaCall.Budget(5_000, 1_000, 60_000), null, null);
            long ms = System.currentTimeMillis() - t0;
            check("ollama-call: silence mid-answer is detected as a stall (" + ms + " ms)", r.stalled() && !r.ok());
            check("ollama-call: …and cut off within ~the stall budget, not hung (was: forever)", ms < 4_000);
            check("ollama-call: the partial text is kept for the record", r.text().contains("t2 "));
        } finally { s.stop(0); }
    }

    public static void a_slow_cold_load_is_not_a_stall() throws Exception {
        // 2.5 s before the first token (a cold load), stall budget only 1 s: the FIRST-TOKEN budget governs that wait.
        com.sun.net.httpserver.HttpServer s = fake(2_500, 3, 100, -1);
        try {
            OllamaCall.Result r = OllamaCall.generate(java.net.http.HttpClient.newHttpClient(), base(s), body("m"),
                    new OllamaCall.Budget(6_000, 1_000, 60_000), null, null);
            check("ollama-call: a slow cold load within the first-token budget completes", r.ok() && !r.stalled());
        } finally { s.stop(0); }
        com.sun.net.httpserver.HttpServer s2 = fake(3_000, 3, 100, -1);
        try {
            long t0 = System.currentTimeMillis();
            OllamaCall.Result r = OllamaCall.generate(java.net.http.HttpClient.newHttpClient(), base(s2), body("m"),
                    new OllamaCall.Budget(1_000, 5_000, 60_000), null, null);
            check("ollama-call: no first token within its budget → stalled, promptly (" + (System.currentTimeMillis() - t0) + " ms)",
                    r.stalled() && !r.ok() && System.currentTimeMillis() - t0 < 2_800);
        } finally { s2.stop(0); }
    }

    public static void an_early_stop_ends_the_read() throws Exception {
        com.sun.net.httpserver.HttpServer s = fake(100, 50, 100, -1);
        try {
            final int[] seen = {0};
            OllamaCall.Result r = OllamaCall.generate(java.net.http.HttpClient.newHttpClient(), base(s), body("m"),
                    new OllamaCall.Budget(5_000, 2_000, 60_000),
                    new java.util.function.Consumer<String>() { public void accept(String acc) { seen[0]++; } },
                    new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return seen[0] < 3; } });
            check("ollama-call: a barge-in/abort stops the read early (stopped=" + r.stopped() + ", tokens=" + seen[0] + ")",
                    r.stopped() && seen[0] <= 4 && !r.ok());
        } finally { s.stop(0); }
    }
}
