import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * OllamaCall — the ONE way Vyom calls a local model. Root fix for two opposite failures:
 * <ul>
 *   <li><b>A healthy-but-slow model was abandoned.</b> The blocking calls had one TOTAL timeout (3 min, then patched to
 *       8): the offline 30B chair needs 199–223 s, so it was cut off seconds before finishing and the turn silently
 *       fell back to the 7B's (wrong) draft. A total timeout can't tell "slow" from "stuck".</li>
 *   <li><b>A stuck model could hang Vyom forever.</b> The streaming calls' request timeout only covers the response
 *       HEADERS; once tokens flow, nothing bounded a stall mid-answer.</li>
 * </ul>
 * Now every local call STREAMS and is bounded by what actually distinguishes slow from stuck: a FIRST-TOKEN budget
 * (covers the cold model load + prompt evaluation), then a STALL budget between chunks (a model still producing
 * tokens is never abandoned), and a generous absolute CEILING as the last safety net. A stall aborts promptly and
 * reports {@code stalled}; the caller falls back exactly as it did on a timeout before. Same request body otherwise
 * ({@code stream:true} returns the same text as {@code stream:false} at temperature 0).
 */
final class OllamaCall {
    private OllamaCall() {}

    /** The three budgets. */
    record Budget(long firstTokenMs, long stallMs, long ceilingMs) {
        /** A model's budgets: the first-token budget is {@code smallFirstTokenMs} for a small model and the heavy
         *  budget for a heavy one ({@link FastRouter#isOfflineOnly}); stall + ceiling are shared. Env-tunable. */
        static Budget forModel(String model, long smallFirstTokenMs) {
            long first = FastRouter.isOfflineOnly(model)
                    ? Math.max(smallFirstTokenMs, Env.l("VYOM_OLLAMA_HEAVY_TIMEOUT_MS", 6 * 60_000L))
                    : smallFirstTokenMs;
            // Ceiling = the last safety net against a RUNAWAY generation (a model looping forever keeps producing tokens,
            // so the stall budget never fires — measured live: the 3B looped 700+ chunks of shell text). A healthy small
            // model always finishes well inside 4 min; the heavy 30B needs up to ~8 under pressure.
            long ceiling = FastRouter.isOfflineOnly(model) ? Env.l("VYOM_OLLAMA_CEILING_MS", 20 * 60_000L)
                                                          : Env.l("VYOM_OLLAMA_SMALL_CEILING_MS", 4 * 60_000L);
            return new Budget(first, Env.l("VYOM_OLLAMA_STALL_MS", 90_000L), Math.max(ceiling, first));
        }
    }

    /** What came back. {@code ok} = the model finished (its done line arrived). Durations are Ollama's (ns), -1 if absent. */
    record Result(String text, boolean ok, boolean stalled, boolean stopped, int status,
                  long loadNs, long pevalNs, long evalNs, long evalCount) {
        static Result failed(int status) { return new Result("", false, false, false, status, -1, -1, -1, -1); }
    }

    /**
     * Stream {@code body} (its {@code stream} is forced to true) to {@code <base>/api/generate}. {@code onToken} (may be
     * null) gets the ACCUMULATED raw text after each chunk. {@code keepGoing} (may be null) is polled per chunk —
     * false stops early (user abort / barge-in). Never throws.
     */
    static Result generate(HttpClient http, String baseUrl, com.google.gson.JsonObject body, Budget b,
                           Consumer<String> onToken, BooleanSupplier keepGoing) {
        body.addProperty("stream", true);
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/api/generate"))
                .timeout(Duration.ofMillis(Math.max(1, b.firstTokenMs())))   // headers arrive with the first chunk
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();
        HttpResponse<InputStream> res;
        try { res = http.send(req, HttpResponse.BodyHandlers.ofInputStream()); }
        catch (java.net.http.HttpTimeoutException te) { return new Result("", false, true, false, -1, -1, -1, -1, -1); }
        catch (InterruptedException ie) { Thread.currentThread().interrupt(); return Result.failed(-1); }
        catch (Exception e) { return Result.failed(-1); }
        if (res.statusCode() != 200) { closeQuietly(res.body()); return Result.failed(res.statusCode()); }

        InputStream in = res.body();
        long start = System.currentTimeMillis();
        AtomicLong last = new AtomicLong(start);
        AtomicBoolean stalled = new AtomicBoolean(), done = new AtomicBoolean(), gotFirst = new AtomicBoolean();
        // Watchdog: closing the stream unblocks the reader the moment the stall or ceiling budget is spent.
        Thread dog = new Thread(new Runnable() { public void run() {
            while (!done.get()) {
                long now = System.currentTimeMillis();
                // Before the first token: the first-token budget (cold load + prompt eval) from the start, whenever the
                // headers arrived. After it: the stall budget between chunks. Always: the absolute ceiling.
                boolean over = gotFirst.get() ? now - last.get() > b.stallMs() : now - start > b.firstTokenMs();
                if (over || now - start > b.ceilingMs()) { stalled.set(true); closeQuietly(in); return; }
                try { Thread.sleep(Math.min(1_000, Math.max(50, b.stallMs() / 4))); } catch (InterruptedException e) { return; }
            }
        } }, "vyom-ollama-watchdog");
        dog.setDaemon(true);
        dog.start();

        StringBuilder acc = new StringBuilder();
        long loadNs = -1, pevalNs = -1, evalNs = -1, evalCount = -1;
        boolean finished = false, stopped = false;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                last.set(System.currentTimeMillis());
                if (keepGoing != null && !keepGoing.getAsBoolean()) { stopped = true; break; }
                if (line.isBlank()) continue;
                com.google.gson.JsonObject j;
                try { j = com.google.gson.JsonParser.parseString(line).getAsJsonObject(); } catch (Exception bad) { continue; }
                if (j.has("response") && !j.get("response").isJsonNull()) {
                    String t = j.get("response").getAsString();
                    if (!t.isEmpty()) {
                        gotFirst.set(true);
                        acc.append(t);
                        if (onToken != null) { try { onToken.accept(acc.toString()); } catch (Exception ignored) {} }
                    }
                }
                if (j.has("done") && j.get("done").getAsBoolean()) {
                    loadNs = Ai.ollamaLong(j, "load_duration"); pevalNs = Ai.ollamaLong(j, "prompt_eval_duration");
                    evalNs = Ai.ollamaLong(j, "eval_duration"); evalCount = Ai.ollamaLong(j, "eval_count");
                    finished = true;
                    break;
                }
            }
        } catch (Exception readEnded) { /* closed by the watchdog, or the connection dropped */ }
        finally { done.set(true); dog.interrupt(); }
        boolean st = stalled.get() && !finished;
        if (st) Fault.note("ollama-stall", (body.has("model") ? body.get("model").getAsString() : "?")
                + (acc.length() == 0 ? " produced no first token within " + b.firstTokenMs() / 1000 + " s"
                                     : " went silent for " + b.stallMs() / 1000 + " s (or passed the " + b.ceilingMs() / 60_000 + " min ceiling)")
                + " — aborted after " + acc.length() + " chars");
        return new Result(acc.toString(), finished, st, stopped, 200, loadNs, pevalNs, evalNs, evalCount);
    }

    private static void closeQuietly(InputStream in) { try { if (in != null) in.close(); } catch (Exception ignored) {} }
}
