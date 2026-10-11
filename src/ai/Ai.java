import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

public class Ai {

    private final HttpClient http = Http.AI;   // shared AI-path client (one selector thread + one warm pool)
    private final AiRouter router;   // may be null (then local-only)
    // Preferred OFFLINE brain: colibrì (Qwen3.6-35B streamed from disk) — a bigger local model than any
    // Ollama tier that fits 16 GB. Costs nothing until up() finds a running `coli serve`; see Colibri.java.
    private final Colibri colibri = new Colibri();
    // HEAVY OFFLINE streamer: a SECOND colibrì instance on its own port (VYOM_COLIBRI_HEAVY_URL, default :8001),
    // running the 35B-A3B MoE with experts STREAMED from disk (~4 GB resident vs the Ollama 30B's ~17 GB). Behind
    // the VYOM_STREAM_HEAVY flag (OFF by default -> zero behaviour change), offline-only, with the Ollama 30B kept
    // as the fallback. Costs nothing until up() finds `COLI_PORT=8001 ./colibri.sh serve`; see Colibri.java.
    private final Colibri heavyColibri = new Colibri(heavyUrl());

    /** Heavy streamer endpoint: VYOM_COLIBRI_HEAVY_URL, else :8001 (its OWN port, so it never collides with
     *  the fast 4B tier on :8000). */
    static String heavyUrl() {
        String u = Env.get("VYOM_COLIBRI_HEAVY_URL");
        return (u == null || u.isBlank()) ? "http://127.0.0.1:8001" : u.trim();
    }

    /** Is disk-streaming of the offline heavy tier enabled? Env VYOM_STREAM_HEAVY in {1,true,yes,on}.
     *  OFF by default: the heavy-streamer path is never taken and behaviour is identical to before. */
    static boolean streamHeavy() { return truthy(Env.get("VYOM_STREAM_HEAVY")); }

    /** Parse a boolean-ish flag value: true iff 1/true/yes/on (case-insensitive, trimmed); null/blank/other -> false. */
    static boolean truthy(String v) {
        if (v == null) return false;
        String s = v.trim().toLowerCase();
        return s.equals("1") || s.equals("true") || s.equals("yes") || s.equals("on");
    }

    // OFFLINE model tiers, chosen by FastRouter.complexity so there's ONE source of truth for
    // "smallest capable model wins": simple -> 3b, normal -> 7b, code -> coder:7b, complex -> 14b.
    // The 14B is the heavy OFFLINE-ONLY brain (never online); when online the cloud answers instead.
    private static java.util.List<String> localFor(String goal) {
        switch (FastRouter.complexity(goal)) {
            // Dedicated per-tier models (models/*.Modelfile: base + Vyom instructions, no
            // training). Their raw bases are deleted (weights live on inside the dedicated
            // model - shared blob), so each falls back to the general 7B, never a base.
            // NOTE: when VYOM_STREAM_HEAVY is ON, the 35B disk-streamer answers COMPLEX/CODE FIRST (see ask()),
            // so the resident vyom-think:30b never loads in the normal case — the RAM win. It's kept in the list
            // as the graceful-degrade FALLBACK for when the streamer is down/missing (and it's the sole heavy tier
            // when the flag is OFF, i.e. zero change by default).
            case CODE:    return java.util.List.of("vyom-code:7b",   "vyom-think:30b", "qwen2.5:7b");
            case COMPLEX: return java.util.List.of("vyom-think:30b", "qwen2.5:7b");   // heavy offline -> Qwen3-30B-A3B MoE (bigger + faster than the old 14b)
            // SIMPLE = greetings / quick chit-chat, where VOICE is everything and no tool recall is needed:
            // use the LoRA-fine-tuned Vyom 3B (models/train/) - it speaks in his voice natively. Falls back to
            // the prompt-wrapped vyom-fast:3b, then the 7B, if the trained model isn't built on this machine.
            case SIMPLE:  return simpleRoster();
            default:      return java.util.List.of("qwen2.5:7b", "qwen2.5:7b");
        }
    }

    /** The trained fast model's default tag (Q8_0). */
    static final String DEFAULT_FAST = "vyom-fast-trained:3b";

    /**
     * The trained fast model the SIMPLE tier answers with: {@code VYOM_FAST_OLLAMA_MODEL} when set (opt-in — e.g. the
     * lighter {@code vyom-fast-trained:3b-q4}), else {@link #DEFAULT_FAST}. The SAME setting {@link Powertrain} keeps
     * warm, so the warmed model is the one that answers (before, the setting only steered the warmer).
     */
    static String fastModel() {
        String env = Env.get("VYOM_FAST_OLLAMA_MODEL");
        return (env == null || env.isBlank()) ? DEFAULT_FAST : env.trim();
    }

    /** The SIMPLE-tier roster. Unset setting ⇒ exactly the old list; an opt-in model leads, and the old list stays
     *  behind it as the fallback (a missing/broken opt-in tag degrades to today's model, never to nothing). */
    static java.util.List<String> simpleRoster() {
        String fast = fastModel();
        if (fast.equals(DEFAULT_FAST)) return java.util.List.of(DEFAULT_FAST, "vyom-fast:3b", "qwen2.5:7b");
        java.util.List<String> out = new java.util.ArrayList<>(java.util.List.of(fast));
        for (String m : new String[]{DEFAULT_FAST, "vyom-fast:3b", "qwen2.5:7b"}) if (!m.equals(fast)) out.add(m);
        return java.util.List.copyOf(out);
    }

    public Ai() { this(null); }
    public Ai(AiRouter router) { this.router = router; }

    /** true when the cloud is the primary brain (online AND not LOCAL-pinned) - so a local model used here is only
     *  a fallback and should unload promptly instead of pinning GB. Cheap: online() is cached ~15s. */
    private boolean cloudPrimary() { return router != null && router.online() && router.cloudEnabled(); }

    public String ask(String prompt) { return ask(prompt, prompt); }

    /** @param goalHint the raw question/goal, used to pick the best models for the task. */
    public String ask(String prompt, String goalHint) {
        return ask(prompt, goalHint, null);
    }

    /** @param onPartial accumulated answer so far (TTS can start on the first sentence). */
    public String ask(String prompt, String goalHint, java.util.function.Consumer<String> onPartial) {
        // ONE routing decision, computed once (Route), and ONE per-turn telemetry trace (Lap). The sink is wrapped
        // so the first streamed token is timed automatically no matter which brain answers.
        final Route route = Route.of(goalHint, router);
        final Lap lap = new Lap(route.complexity);
        if (onPartial != null) { final var op = onPartial; onPartial = t -> { lap.firstToken(); TurnLap.firstToken(); op.accept(t); }; }
        boolean answered = false;
        try {
        // ONLINE: stream in GOAL-AWARE priority order (CloudPicker.order) so the model that answers is the
        // BEST one for THIS question - a strong reasoner for a hard/understanding goal, a fast one for chit-chat -
        // not just whichever cloud happened to be first. Reasoners that can't stream degrade to a whole answer.
        if (router != null) {
            if (onPartial != null) {
                // SIMPLE HEDGE: a greeting/ack feels instant when the warm local 4B (the trained Vyom voice)
                // answers with no network at all. Try local FIRST; only if it's slow to first-token do we ALSO
                // fire the cloud as a safety net. Near-zero cloud quota on the common case, robust if local stalls.
                if (route.online && route.localAllowed
                        && route.complexity == FastRouter.Complexity.SIMPLE && colibri.up()) {
                    String hedged = askSimpleHedged(prompt, goalHint, onPartial);
                    if (hedged != null && !hedged.isBlank()) { lap.won("hedge", "local/cloud"); answered = true; return hedged.strip(); }
                }
                // RACE the top clouds and stream the fastest-to-first-token, instead of trying them one by one
                // (a slow lead provider used to stall the whole answer until it timed out). Same goal-ranked,
                // health-filtered candidates as askBest — quality still steers which models run.
                String streamed = router.askCloudsRaceStream(prompt, CloudPicker.order(goalHint), onPartial);
                if (streamed != null && !streamed.isBlank()) { lap.won("cloud-race", "cloud"); answered = true; return streamed.strip(); }
            }
            String cloud = router.askBest(prompt, goalHint);
            if (cloud != null && !cloud.isBlank()) {
                if (onPartial != null) onPartial.accept(cloud.strip());
                lap.won("cloud-best", "cloud"); answered = true; return cloud.strip();
            }
        }
        // "online" here means cloud is the primary brain, so the local tier only needs the light 7B fallback.
        // Under a LOCAL pin (cloudEnabled == false) we're on-device by choice: use the FULL local roster
        // (localFor includes the heavy 14B for complex asks), even though the network itself is still up.
        boolean online = route.online;
        boolean localAllowed = route.localAllowed;
        // When online, the cloud is the primary brain and the local roster is only a FALLBACK for when every
        // cloud key is rate-limited or unreachable. For SIMPLE/chit-chat that fallback used to be the 3B alone,
        // whose Hindi is broken ("कै. इत्या कोई भी, सर."); adding the 7B means a cloud-exhausted greeting still
        // gets a coherent reply fast instead of gibberish or a hang. Heavier asks keep no online fallback (the
        // cloud is far better there, and a wrong local answer is worse than retrying the cloud).
        java.util.List<String> models = !localAllowed ? java.util.List.of()
                : (online ? (route.complexity == FastRouter.Complexity.SIMPLE
                        ? simpleRoster()
                        : java.util.List.of())
                   : localFor(goalHint));
        // FAST LOCAL BRAIN: the configurable local engine (VYOM_COLIBRI_URL). It now points at Rapid-MLX
        // (an OpenAI-compatible server running a small 4B ~4× faster than Ollama, ~2.4 GB, kept warm), so it
        // carries the FAST tier — SIMPLE greetings AND NORMAL everyday questions — for instant answers at a low,
        // steady RAM floor. COMPLEX (and CODE) are deliberately NOT sent here: those want the bigger Ollama 30B /
        // dedicated coder, loaded ON DEMAND in the tier loop below and unloaded promptly after. This keeps only
        // one small model resident on the hot path and reserves the heavy model's RAM for when it's truly needed.
        // (The old routing assumed this slot was a big-but-slow 35B and skipped it for "hi" while using it for hard
        // asks — the opposite of what a fast 4B wants.) Falls straight through to Ollama if the engine is down.
        boolean fastTier = route.fastTier;
        if (localAllowed && fastTier && colibri.up()) {
            String r = onPartial != null ? colibri.askStream(prompt, onPartial) : colibri.ask(prompt);
            if (r != null && !r.isBlank()) { lap.won("fast:8000", "colibri"); answered = true; return r.strip(); }
            lap.fallback();
        }
        // HEAVY OFFLINE tier via disk-STREAMING (flag VYOM_STREAM_HEAVY, default OFF). For COMPLEX/CODE, before the
        // Ollama fallback loop, try the 35B streamer: it holds only ~4 GB resident (experts streamed from disk)
        // instead of the Ollama 30B's ~17 GB. OFFLINE-ONLY (mirrors the 30B): only when the cloud is NOT the primary
        // brain (!online) and local is allowed. Flag OFF or streamer down -> falls straight through to the unchanged
        // Ollama loop below, so behaviour is identical until enabled. Streaming reads the same weights -> same answer.
        boolean heavyTier = route.heavyTier;
        if (localAllowed && !online && streamHeavy() && heavyTier && heavyColibri.up()) {
            String r = onPartial != null ? heavyColibri.askStream(prompt, onPartial) : heavyColibri.ask(prompt);
            if (r != null && !r.isBlank()) { lap.won("heavy:8001", "colibri-35b"); answered = true; return r.strip(); }
            lap.fallback();
        }
        // A fast-tier goal that reached the Ollama loop (the :8000 engine was down or absent) is a real use of the
        // fast tier — tell the Powertrain so its keep-warm stays active while you're using it (and idles otherwise).
        if (localAllowed && fastTier && !models.isEmpty()) Powertrain.noteFastUse();
        for (String model : models) {
            if (online && FastRouter.isOfflineOnly(model)) continue;
            String r = onPartial != null ? callOllamaStream(model, prompt, goalHint, onPartial) : callOllama(model, prompt, goalHint);
            if (r != null && !r.isBlank()) { lap.won("ollama:" + model, model); answered = true; return r.strip(); }
            lap.fallback();
        }
        return "";
        } finally { lap.emit(answered); }
    }

    /** How long to give the warm local engine to produce its first token before ALSO firing the cloud as a
     *  hedge. Small (the local 4B is on localhost) so a real stall is caught fast; env-tunable VYOM_HEDGE_MS. */
    private static long hedgeMs() {
        String v = Env.get("VYOM_HEDGE_MS");
        if (v != null && !v.isBlank()) try { return Long.parseLong(v.trim()); } catch (Exception ignored) {}
        // Adapt from the fast tier's MEASURED latency once we have data (precision from the dyno, not a guess):
        // a warm 3B that reliably answers in ~300ms shouldn't wait the full 700ms before hedging; a slower box
        // gets a bit more room. Clamp to a sane band, and fall back to 700ms cold (no measurements yet).
        double avg = Math.max(FastRouter.avgMs(fastModel()), FastRouter.avgMs("vyom-fast:3b"));
        if (avg > 0) return Math.max(400, Math.min(1500, Math.round(avg * 1.2)));
        return 700;
    }

    /**
     * SIMPLE hedge (greetings / chit-chat only). Fire the warm local engine (colibrì / Rapid-MLX 4B — the
     * trained Vyom voice, the intended tier for greetings) FIRST. If it produces a token within {@link #hedgeMs()}
     * it owns the answer and NO cloud call is made — instant, private, zero quota. If it's slow to first-token
     * (stalled / cold), we ALSO start the cloud race as a safety net and stream whichever side claims first.
     *
     * Exactly ONE side may write the sink: the first to emit a token wins the {@code claim} via CAS; the other is
     * silent (no interleaving, no UI/return desync). Returns the winning side's full answer, or "" so the caller
     * falls through to the normal cloud/local path (which replaces via onPartial's accumulate-and-replace sink).
     */
    private String askSimpleHedged(String prompt, String goalHint, java.util.function.Consumer<String> onPartial) {
        final AtomicReference<String> claim = new AtomicReference<>(null);          // "local" | "cloud"
        final CompletableFuture<Boolean> localClaimed = new CompletableFuture<>();  // local produced its first token
        final CompletableFuture<String>  localResult  = new CompletableFuture<>();  // local's full answer (or "")

        java.util.function.Consumer<String> localGate = acc -> {
            if ("local".equals(claim.get()) || claim.compareAndSet(null, "local")) {
                localClaimed.complete(true);
                onPartial.accept(acc);
            }
        };
        Thread localT = new Thread(() -> {
            String r = "";
            try { r = colibri.askStream(prompt, localGate); } catch (Exception ignored) {}
            localResult.complete(r == null ? "" : r);
        }, "vyom-hedge-local");
        localT.setDaemon(true);
        localT.start();

        boolean localFirst;
        try { localFirst = localClaimed.get(hedgeMs(), TimeUnit.MILLISECONDS); }
        catch (Exception e) { localFirst = false; }   // TimeoutException = local hasn't produced a token yet

        if (localFirst) {   // local owns the sink and is streaming with NO network cost — let it finish
            try { String r = localResult.get(150, TimeUnit.SECONDS); return r == null ? "" : r; }
            catch (Exception e) { return ""; }
        }

        // Local is slow / stalled -> fire the cloud race as a hedge. Whichever side claims first drives the sink.
        final CompletableFuture<String> cloudResult = new CompletableFuture<>();
        java.util.function.Consumer<String> cloudGate = acc -> {
            if ("cloud".equals(claim.get()) || claim.compareAndSet(null, "cloud")) onPartial.accept(acc);
        };
        Thread cloudT = new Thread(() -> {
            String r = "";
            try { r = router.askCloudsRaceStream(prompt, CloudPicker.order(goalHint), cloudGate); } catch (Exception ignored) {}
            cloudResult.complete(r == null ? "" : r);
        }, "vyom-hedge-cloud");
        cloudT.setDaemon(true);
        cloudT.start();

        // Return the CLAIMANT's full answer. Once a side claims, block on that side's result; if BOTH finish
        // without ever producing a token, there's nothing to show -> "" (caller falls through). Bounded wait.
        long deadline = System.currentTimeMillis() + 150_000;
        while (System.currentTimeMillis() < deadline) {
            String who = claim.get();
            if ("local".equals(who)) { try { String r = localResult.get(150, TimeUnit.SECONDS); return r == null ? "" : r; } catch (Exception e) { return ""; } }
            if ("cloud".equals(who)) { try { String r = cloudResult.get(150, TimeUnit.SECONDS); return r == null ? "" : r; } catch (Exception e) { return ""; } }
            if (localResult.isDone() && cloudResult.isDone()) return "";   // neither ever claimed -> nothing to show
            try { Thread.sleep(15); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); return ""; }
        }
        return "";
    }

    /** Tier-aware Ollama request timeout: a stalled fast model is abandoned in seconds, while a genuine
     *  COMPLEX/CODE generation keeps a long budget. VYOM_OLLAMA_TIMEOUT_MS overrides all tiers. Precision means
     *  the wait matches the work — the old fixed 3-minute timeout let a dead fast model hang a greeting for minutes. */
    private static Duration ollamaTimeout(String goalHint) {
        String env = Env.get("VYOM_OLLAMA_TIMEOUT_MS");
        if (env != null && !env.isBlank()) try { return Duration.ofMillis(Long.parseLong(env.trim())); } catch (Exception ignored) {}
        switch (FastRouter.complexity(goalHint)) {
            case SIMPLE: return Duration.ofSeconds(25);
            case NORMAL: return Duration.ofSeconds(60);
            default:     return Duration.ofMinutes(3);   // COMPLEX / CODE genuinely take longer — keep the headroom
        }
    }

    /** Add the tier-aware {@code num_ctx}/{@code num_predict} for THIS goal to an Ollama options object. */
    private static void tierOptions(com.google.gson.JsonObject opts, String goalHint) {
        opts.addProperty("num_ctx", FastRouter.numCtx(goalHint));
        int np = FastRouter.numPredict(goalHint);
        if (np > 0) opts.addProperty("num_predict", np);
    }

    private String callOllama(String model, String prompt, String goalHint) {
        long t0 = System.nanoTime();
        try {
            OllamaModels.oneHeavyBefore(model, cloudPrimary());   // offline one-heavy-at-a-time (no-op for a small model)
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("stream", false);
            body.addProperty("keep_alive", FastRouter.keepAlive(model, cloudPrimary()));
            com.google.gson.JsonObject opts = new com.google.gson.JsonObject();
            opts.addProperty("temperature", 0);
            tierOptions(opts, goalHint);
            body.add("options", opts);
            body.addProperty("prompt", prompt);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(ollamaTimeout(goalHint))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
                    .build();

            HttpResponse<String> response =
                    http.send(request, HttpResponse.BodyHandlers.ofString());

            boolean ok = response.statusCode() == 200;
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, ok);
            if (!ok) {
                System.out.println("  ollama error " + response.statusCode() + " (" + model + ")");
                return "";
            }
            com.google.gson.JsonObject jo = com.google.gson.JsonParser.parseString(response.body()).getAsJsonObject();
            // A0.1: this is the ANSWER path's local brain — record the cold-load vs generation split + keep_alive.
            TurnLap.model(model, "answer", cloudPrimary(), ollamaLong(jo, "load_duration"),
                    ollamaLong(jo, "prompt_eval_duration"), ollamaLong(jo, "eval_duration"),
                    ollamaLong(jo, "eval_count"), FastRouter.keepAlive(model, cloudPrimary()));
            return stripThink(jo.get("response").getAsString());

        } catch (Exception e) {
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, false);
            System.out.println("  ollama not reachable: " + e.getMessage());
            return "";
        }
    }

    /** Remove a model's reasoning block from an answer. Qwen3-class local models (vyom-think:30b) emit
     *  a leading {@code <think>…</think>} even under /no_think (often empty); it must never reach the
     *  spoken answer or the plan parser. Handles the streaming case too: an unclosed {@code <think>}
     *  hides everything after it until the closing tag arrives. No think tag -> returned unchanged. */
    static String stripThink(String s) {
        if (s == null) return "";
        int open = s.indexOf("<think>");
        if (open < 0) return s;
        int close = s.indexOf("</think>", open);
        if (close < 0) return s;            // still inside the block (mid-stream): SHOW it so the UI doesn't hang
        return (s.substring(0, open) + s.substring(close + 8)).stripLeading();
    }

    private String callOllamaStream(String model, String prompt, String goalHint, java.util.function.Consumer<String> onPartial) {
        long t0 = System.nanoTime();
        try {
            OllamaModels.oneHeavyBefore(model, cloudPrimary());   // offline one-heavy-at-a-time (see callOllama)
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("stream", true);
            body.addProperty("keep_alive", FastRouter.keepAlive(model, cloudPrimary()));
            com.google.gson.JsonObject opts = new com.google.gson.JsonObject();
            opts.addProperty("temperature", 0);
            tierOptions(opts, goalHint);
            body.add("options", opts);
            body.addProperty("prompt", prompt);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(ollamaTimeout(goalHint))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
                    .build();
            HttpResponse<java.util.stream.Stream<String>> response =
                    http.send(request, HttpResponse.BodyHandlers.ofLines());
            boolean ok = response.statusCode() == 200;
            StringBuilder acc = new StringBuilder();
            long loadNs = -1, pevalNs = -1, evalNs = -1, evalCount = -1;   // A0.1/A0.2: carried by the final (done) NDJSON line
            if (ok) {
                long gen = SpeakStream.epoch();
                try (java.util.stream.Stream<String> lines = response.body()) {
                    var it = lines.iterator();
                    while (it.hasNext() && SpeakStream.live(gen)) {
                        String line = it.next();
                        String piece = field(line, "response");
                        if (!piece.isEmpty()) {
                            acc.append(piece);
                            onPartial.accept(stripThink(acc.toString()));   // hide the <think> block as it streams
                        }
                        if (line.contains("\"done\":true")) {   // the metrics line closes the stream
                            try {
                                com.google.gson.JsonObject d = com.google.gson.JsonParser.parseString(line).getAsJsonObject();
                                loadNs = ollamaLong(d, "load_duration"); pevalNs = ollamaLong(d, "prompt_eval_duration");
                                evalNs = ollamaLong(d, "eval_duration"); evalCount = ollamaLong(d, "eval_count");
                            } catch (Exception ignored) {}
                        }
                    }
                }
            }
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, ok && acc.length() > 0);
            // A0.1: the ANSWER path's streamed local brain — same cold-load/gen split as the blocking path.
            if (ok && acc.length() > 0)
                TurnLap.model(model, "answer", cloudPrimary(), loadNs, pevalNs, evalNs, evalCount,
                        FastRouter.keepAlive(model, cloudPrimary()));
            return stripThink(acc.toString());
        } catch (Exception e) {
            FastRouter.record(model, (System.nanoTime() - t0) / 1_000_000, false);
            return callOllama(model, prompt, goalHint);
        }
    }

    /** Escape a string for embedding in a JSON string value. Handles all JSON-mandated escapes:
     *  quote, backslash, control characters U+0000-U+001F, and Unicode line/paragraph separators. */
    static String escape(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"':  b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                case '\b': b.append("\\b"); break;
                case '\f': b.append("\\f"); break;
                default:
                    if (c < 0x20 || c == 0x2028 || c == 0x2029) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
            }
        }
        return b.toString();
    }

    /** Extract a string field value from a JSON object. Handles escaped characters including \\uXXXX.
     *  Falls back gracefully: returns "" when the field is absent or not a string. */
    /** A0.1: read a numeric field (ns counts like load_duration/eval_duration, or eval_count) from an Ollama
     *  response object; -1 when absent or non-numeric. Never throws. */
    static long ollamaLong(com.google.gson.JsonObject jo, String name) {
        try { return (jo != null && jo.has(name) && jo.get(name).isJsonPrimitive()) ? jo.get(name).getAsLong() : -1; }
        catch (Exception e) { return -1; }
    }

    static String field(String json, String name) {
        if (json == null || name == null) return "";
        String key = "\"" + name + "\"";
        int ki = json.indexOf(key);
        if (ki < 0) return "";
        // skip past the key, then past the colon and any whitespace
        int ci = json.indexOf(':', ki + key.length());
        if (ci < 0) return "";
        int vi = ci + 1;
        while (vi < json.length() && json.charAt(vi) <= ' ') vi++;
        if (vi >= json.length() || json.charAt(vi) != '"') return "";   // not a string value
        vi++;   // skip the opening quote
        StringBuilder b = new StringBuilder();
        for (int i = vi; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(++i);
                switch (n) {
                    case 'n': b.append('\n'); break;
                    case 't': b.append('\t'); break;
                    case 'r': b.append('\r'); break;
                    case 'b': b.append('\b'); break;
                    case 'f': b.append('\f'); break;
                    case '"': b.append('"'); break;
                    case '\\': b.append('\\'); break;
                    case '/': b.append('/'); break;
                    case 'u':
                        if (i + 4 < json.length()) {
                            try {
                                b.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException e) { b.append('u'); }
                        } else { b.append('u'); }
                        break;
                    default: b.append(n);
                }
            } else if (c == '"') break;
            else b.append(c);
        }
        return b.toString();
    }
}
