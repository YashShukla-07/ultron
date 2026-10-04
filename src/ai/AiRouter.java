import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public class AiRouter {

    private final HttpClient http = Http.AI;   // shared AI-path client (see core/Http.AI)
    private final List<String> localModels = new ArrayList<>();
    private final List<CloudModel> clouds = new ArrayList<>();
    
    /** Shared daemon pool for concurrent cloud probing and racing — avoids per-call thread creation/teardown. */
    private final ExecutorService ioPool = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "vyom-net"); t.setDaemon(true); return t;
    });

    private volatile String lastCloudWinner = "";
    /** name of the cloud model that produced the most recent race/askClouds answer. */
    public String lastCloudWinner() { return lastCloudWinner; }

    // Phase 9 (BRAIN-ROADMAP §D): the most recent cloud-ROUTING decision — which health tier served the turn
    // (cloud=HEALTHY/DEGRADED/DOWN + the models raced). Surfaced on the LAP line and here so a degraded/dead
    // cloud is a DETECTED, reportable event, never a silent fall-through to the slow local tier
    // (11-cingulate-acc.md §11, "Checking nothing ... → silent failures"). "" until the first cloud routing.
    private volatile String lastRouteReason = "";
    public String lastRouteReason() { return lastRouteReason; }

    // optional health watchdog (Prahari). null -> every model is usable (safe default).
    private volatile ModelHealth health;
    public void setHealth(ModelHealth h) { this.health = h; }

    public AiRouter add(String model) {
        localModels.add(model);
        return this;
    }

    public AiRouter addCloud(CloudModel cloud) {
        clouds.add(cloud);
        return this;
    }

    public List<String> models() { return localModels; }
    public List<CloudModel> clouds() { return clouds; }

    // ---- Brain pin: the user's manual override of local-vs-cloud MODEL routing (a real control, not a label) ----
    /** AUTO: use the cloud brains when they'd help. LOCAL: stay fully on-device (private, offline-capable). */
    public enum Brain { 
        ONLINE, AUTO, LOCAL; 
        public Brain next() { 
            if (this == ONLINE) return AUTO;
            if (this == AUTO) return LOCAL;
            return ONLINE; 
        } 
    }

    private final java.nio.file.Path brainFile;   // where the brain pin persists (test seam points it at a temp file)
    private volatile Brain brain;                 // set in the constructor, once brainFile is known

    public AiRouter() { this(java.nio.file.Paths.get(AppDirs.workspace(), "brain.txt")); }

    /** test seam: back the brain-pin store with an explicit file so unit tests never touch the real one. */
    AiRouter(java.nio.file.Path brainFile) { this.brainFile = brainFile; this.brain = loadBrain(); }

    /** the current brain setting (never null). */
    public Brain brain() { return brain; }

    /** set + persist the brain pin. Does NOT touch {@link #online()} - web search / world-state stay live even
     *  when LOCAL is pinned; this governs cloud MODEL calls only. */
    public synchronized void setBrain(Brain b) {
        brain = (b == null) ? Brain.AUTO : b;
        try { AppDirs.writeAtomic(brainFile, brain.name() + "\n"); } catch (Exception ignored) {}
    }

    /** may cloud MODELS be used right now? False only when the user pinned LOCAL. Distinct from online(). */
    public boolean cloudEnabled() { return brain != Brain.LOCAL; }
    
    /** may local MODELS be used right now? False only when the user pinned ONLINE. */
    public boolean localEnabled() { return brain != Brain.ONLINE; }

    private Brain loadBrain() {
        try { if (java.nio.file.Files.exists(brainFile)) return Brain.valueOf(java.nio.file.Files.readString(brainFile).strip()); }
        catch (Exception ignored) {}
        return Brain.AUTO;
    }

    private volatile boolean lastOnline = false;
    private volatile long lastOnlineAt = 0;

    private static final int PROBE_PORT = 443;
    private static final int PROBE_TIMEOUT_MS = 1500;
    private static final int MAX_PROBES = 4;
    // Neutral anchors used ONLY when no cloud provider is keyed, so online() still reflects real internet
    // reachability for the paths that don't need a key (web.search grounding, Gyan/Manthan). Two provider
    // hosts + Cloudflare's resolver (1.1.1.1 answers on 443 whenever the internet is up).
    private static final List<String> FALLBACK_HOSTS =
            List.of("generativelanguage.googleapis.com", "api.groq.com", "1.1.1.1");

    /**
     * Are we online? Probes the hosts of the KEYED cloud providers in PARALLEL and is online if ANY of them
     * answers - so one unreachable provider (a groq outage, a regional block) can NO LONGER declare the whole
     * roster offline and silently downshift every answer to the local 7B. Cached 15s so the hot path (every
     * plan + answer) never pays for a probe.
     */
    public boolean online() {
        long now = System.currentTimeMillis();
        if (now - lastOnlineAt < 15_000) return lastOnline;
        boolean up = probeAny(probeHosts());
        lastOnline = up; lastOnlineAt = now;
        return up;
    }

    /** Distinct endpoint hosts to probe: the keyed providers we'd actually use, capped; falls back to a few
     *  neutral anchors when nothing is keyed, so online() still reflects real internet reachability. */
    private List<String> probeHosts() {
        List<String> keyed = new ArrayList<>();
        for (CloudModel c : clouds) if (c.hasKey()) keyed.add(c.host());
        return chooseProbeHosts(keyed, FALLBACK_HOSTS, MAX_PROBES);
    }

    /** Pick the distinct hosts to probe: the keyed hosts (blanks dropped, de-duplicated, capped), or the
     *  fallback anchors when none are keyed. Pure + static so the selection is unit-testable off the network. */
    static List<String> chooseProbeHosts(List<String> keyedHosts, List<String> fallback, int cap) {
        java.util.LinkedHashSet<String> hosts = new java.util.LinkedHashSet<>();
        if (keyedHosts != null)
            for (String h : keyedHosts) {
                if (hosts.size() >= cap) break;
                if (h != null && !h.isBlank()) hosts.add(h);
            }
        if (hosts.isEmpty() && fallback != null) hosts.addAll(fallback);
        return new ArrayList<>(hosts);
    }

    /** True if ANY host accepts a TCP connection within the probe window. The hosts are probed in PARALLEL and
     *  the first success wins, so a single unreachable provider never declares us offline while others are fine. */
    private boolean probeAny(List<String> hosts) {
        if (hosts.isEmpty()) return false;
        if (hosts.size() == 1) return probe(hosts.get(0));
        CompletableFuture<Boolean> up = new CompletableFuture<>();
        AtomicInteger remaining = new AtomicInteger(hosts.size());
        for (String h : hosts) {
            ioPool.submit(() -> {
                if (probe(h)) up.complete(true);
                if (remaining.decrementAndGet() == 0) up.complete(false);   // every host failed
            });
        }
        boolean result;
        try { result = up.get(PROBE_TIMEOUT_MS + 500L, TimeUnit.MILLISECONDS); }
        catch (Exception e) { result = false; }
        return result;
    }

    private static boolean probe(String host) {
        try (java.net.Socket s = new java.net.Socket()) {
            s.connect(new java.net.InetSocketAddress(host, PROBE_PORT), PROBE_TIMEOUT_MS);
            return true;
        } catch (Exception e) { return false; }
    }

    /**
     * Best answer path: race the top models CloudPicker recommends for THIS goal,
     * so hard / factual / code / list questions get the stronger models instead of
     * whatever fast model replies first. Returns "" if offline or no cloud keys, so
     * the caller can fall back to local ollama.
     */
    public String askBest(String prompt, String goalHint) {
        if (brain == Brain.LOCAL || clouds.isEmpty() || !online()) return "";   // LOCAL pin -> local fallback
        return askCloudsRace(prompt, CloudPicker.order(goalHint));
    }

    /** Ask a specific local model. */
    public String askModel(String model, String prompt) {
        return callOllama(model, prompt);
    }

    /** Ask a specific local model, streaming tokens to onToken as they arrive. */
    public String askModel(String model, String prompt, java.util.function.Consumer<String> onToken) {
        return callOllamaStream(model, prompt, onToken);
    }

    /** Default cloud order. */
    public String askClouds(String prompt) {
        return askClouds(prompt, List.of("groq", "openrouter", "mistral", "gemini"));
    }

    /**
     * Health-tier a goal-ranked name order for the SEQUENTIAL (first-valid-wins) cloud paths — the planner and
     * Bodh's debate seats. Prefers the healthy brains and de-ranks the degraded ones (Phase 9), so a debate seat
     * or a planning call routes AROUND a slow/failing provider instead of stalling on whoever is first in the
     * goal list. With no watchdog (health == null) or the knob off this is the identity of {@code order}, so the
     * sequential paths stay byte-parity with pre-Phase-9. Research: 06-basal-ganglia.md §11 "arbitrate ... by
     * reliability"; it never DROPS a model here (first-valid-wins already stops at the first good answer), it
     * only reorders, so a reachable-but-unranked model is still a fallback.
     */
    private List<String> tiered(List<String> order) {
        ModelHealth h = health;
        if (h == null || Env.i("VYOM_ROUTE_HEALTH_TIERS", 1) == 0) return order;
        return CloudRoute.tier(order, h::grade);
    }

    /** Try clouds in the given name-order; first non-empty answer wins. */
    public String askClouds(String prompt, List<String> order) {
        if (brain == Brain.LOCAL) return "";   // LOCAL pin -> caller falls back to local ollama
        for (String wantName : tiered(order)) {
            for (CloudModel c : clouds) {
                if (!c.name.equals(wantName)) continue;
                if (!c.available()) continue;   // skip un-keyed or rate-limit-cooling models
                long t0 = System.nanoTime();
                String reply = c.ask(prompt);
                reportOutcome(c.name, reply, (System.nanoTime() - t0) / 1_000_000);
                if (reply != null && !reply.isBlank()) {
                    lastCloudWinner = c.name;
                    System.out.println("  (answered by cloud: " + c.name + ")");
                    return reply;
                }
            }
        }
        return "";
    }

    /**
     * Like {@link #askClouds}, but STREAMS the answer to {@code onPartial} as it is generated (accumulated
     * text, so the sink can render it live) - for the user-facing seat (Bodh's chair) so a debated answer
     * appears token-by-token instead of landing whole after a silent pause. An OpenAI-compatible model streams;
     * one that can't (Gemini/Claude) falls back to a normal whole-answer call, so it always degrades cleanly.
     * A null sink just delegates to {@link #askClouds}. Returns the full answer (same contract as askClouds).
     */
    public String askCloudsStream(String prompt, List<String> order, java.util.function.Consumer<String> onPartial) {
        if (brain == Brain.LOCAL) return "";   // LOCAL pin -> caller falls back to local ollama
        if (onPartial == null) return askClouds(prompt, order);
        for (String wantName : tiered(order)) {   // health-tiered (Phase 9): the healthy seat streams first
            for (CloudModel c : clouds) {
                if (!c.name.equals(wantName)) continue;
                if (!c.available()) continue;
                long t0 = System.nanoTime();
                String reply = c.supportsOpenAiStream() ? c.askStream(prompt, onPartial) : c.ask(prompt);
                reportOutcome(c.name, reply, (System.nanoTime() - t0) / 1_000_000);
                if (reply != null && !reply.isBlank()) {
                    lastCloudWinner = c.name;
                    System.out.println("  (chair " + (c.supportsOpenAiStream() ? "streamed" : "answered") + " by cloud: " + c.name + ")");
                    return reply;
                }
            }
        }
        return "";
    }

    /*
     * Race the keyed cloud models from `order` in PARALLEL - fire them all at once
     * and return the first valid (non-blank) reply, then stop waiting on the rest.
     * Cuts latency to the fastest responder instead of trying them one by one.
     * Falls back to "" if none of the keyed clouds answer.
     */
    /** how many of the top-priority clouds to race at once (keeps most of the
     *  latency win while limiting wasted quota vs racing every keyed cloud). */
    private static final int RACE_LIMIT = 3;

    public String askCloudsRace(String prompt, List<String> order) {
        if (brain == Brain.LOCAL) return "";   // LOCAL pin -> caller falls back to local ollama
        // Resolve names -> keyed models, capped to RACE_LIMIT, HEALTH-tiered (Phase 9): route to the healthy
        // brains and around the failing ones; never block (resolveCands keeps a DOWN last-resort), and record
        // the route for the LAP so a degraded/dead path is visible, not a silent stall.
        List<CloudModel> cands = resolveCands(order);

        if (cands.isEmpty()) return "";
        if (cands.size() == 1) {                       // nothing to race - call the one healthy model
            CloudModel c = cands.get(0);
            long t0 = System.nanoTime();
            String reply = null;
            try { reply = c.ask(prompt); }
            catch (Exception e) { Fault.note("cloud:" + c.name, e); }   // why THIS provider went silent (401/429/timeout)
            reportOutcome(c.name, reply, (System.nanoTime() - t0) / 1_000_000);
            if (reply != null && !reply.isBlank()) { lastCloudWinner = c.name; return reply; }
            return "";
        }

        CompletableFuture<String> winner = new CompletableFuture<>();
        AtomicInteger remaining = new AtomicInteger(cands.size());
        System.out.println("  (racing " + cands.size() + " clouds: " + names(cands) + ")");
        List<java.util.concurrent.Future<?>> futs = new ArrayList<>();
        for (CloudModel c : cands) {
            futs.add(ioPool.submit(() -> {
                String reply = null;
                long t0 = System.nanoTime();
                // In a race the LOSERS get cancelled (Future.cancel(true) -> interrupt), which is expected and must
                // NOT be logged as a fault - only a real, non-cancellation failure is worth recording here.
                try { reply = c.ask(prompt); }
                catch (Exception e) {
                    if (!Thread.currentThread().isInterrupted() && !(e instanceof InterruptedException))
                        Fault.note("cloud:" + c.name, e);
                }
                reportOutcome(c.name, reply, (System.nanoTime() - t0) / 1_000_000);   // stats + Prahari, per racer
                if (reply != null && !reply.isBlank() && winner.complete(reply)) {
                    lastCloudWinner = c.name;
                    System.out.println("  (race won by cloud: " + c.name + ")");
                }
                if (remaining.decrementAndGet() == 0) winner.complete("");  // all done, none valid
            }));
        }
        String result;
        try { result = winner.get(150, TimeUnit.SECONDS); }
        catch (Exception e) { result = ""; }
        // cancel the losing calls using the Futures
        for (java.util.concurrent.Future<?> f : futs) f.cancel(true);
        return result;
    }

    /**
     * STREAMING race — the user-facing answer path. Fires the top {@link #RACE_LIMIT} clouds for THIS goal in
     * PARALLEL and streams the FIRST one to produce output, cancelling the rest. This is the streaming twin of
     * {@link #askCloudsRace}: same goal-ranked, health-filtered candidate set (so quality still steers which
     * models run), but instead of waiting for a whole answer it races to first-token latency and shows tokens
     * live. Replaces the old sequential {@link #askCloudsStream} on the hot path, where a slow lead provider
     * used to stall every answer until it timed out before the next was even tried.
     *
     * Exactly ONE racer may write to {@code onPartial}: the first to emit a token (or a non-streamer's first
     * whole answer) claims the sink via CAS; the others are silent and then cancelled. A null sink degrades to
     * {@link #askCloudsRace}. Returns the winner's full answer, or "" so the caller falls back to local.
     */
    public String askCloudsRaceStream(String prompt, List<String> order,
                                      java.util.function.Consumer<String> onPartial) {
        if (brain == Brain.LOCAL) return "";                 // LOCAL pin -> caller falls back to local ollama
        if (onPartial == null) return askCloudsRace(prompt, order);
        List<CloudModel> cands = resolveCands(order);        // health-tiered selection (Phase 9); never blocks
        if (cands.isEmpty()) return "";

        if (cands.size() == 1) {                             // nothing to race - stream the one healthy model
            CloudModel c = cands.get(0);
            long t0 = System.nanoTime();
            String reply = null;
            try {
                if (c.supportsOpenAiStream()) reply = c.askStream(prompt, onPartial);
                else { reply = c.ask(prompt); if (reply != null && !reply.isBlank()) onPartial.accept(reply.strip()); }
            } catch (Exception e) { Fault.note("cloud:" + c.name, e); }
            reportOutcome(c.name, reply, (System.nanoTime() - t0) / 1_000_000);
            if (reply != null && !reply.isBlank()) { lastCloudWinner = c.name; return reply; }
            return "";
        }

        CompletableFuture<String> winner = new CompletableFuture<>();
        AtomicInteger remaining = new AtomicInteger(cands.size());
        // Only the FIRST racer to produce output may write to the shared sink, so two models' tokens can never
        // interleave in the UI. The claim is won by CAS on the first token; losers stay silent.
        AtomicReference<CloudModel> claim = new AtomicReference<>(null);
        List<java.util.concurrent.Future<?>> futs = new ArrayList<>();
        System.out.println("  (stream-racing " + cands.size() + " clouds: " + names(cands) + ")");
        for (CloudModel c : cands) {
            futs.add(ioPool.submit(() -> {
                String reply = null;
                long t0 = System.nanoTime();
                try {
                    if (c.supportsOpenAiStream()) {
                        // Forward accumulated text to the real sink ONLY once THIS racer owns the claim.
                        java.util.function.Consumer<String> gated = acc -> {
                            if (claim.get() == c || claim.compareAndSet(null, c)) onPartial.accept(acc);
                        };
                        reply = c.askStream(prompt, gated);
                    } else {
                        reply = c.ask(prompt);   // Gemini/Anthropic can't stream: whole answer, claim if first
                        if (reply != null && !reply.isBlank()
                                && (claim.get() == c || claim.compareAndSet(null, c))) onPartial.accept(reply.strip());
                    }
                } catch (Exception e) {
                    if (!Thread.currentThread().isInterrupted() && !(e instanceof InterruptedException))
                        Fault.note("cloud:" + c.name, e);
                }
                reportOutcome(c.name, reply, (System.nanoTime() - t0) / 1_000_000);
                // Only the racer that actually drove the sink may become the returned answer (no UI/return desync).
                if (reply != null && !reply.isBlank() && claim.get() == c && winner.complete(reply)) {
                    lastCloudWinner = c.name;
                    System.out.println("  (stream race won by cloud: " + c.name + ")");
                }
                if (remaining.decrementAndGet() == 0) winner.complete("");   // all done, none drove the sink
            }));
        }
        String result;
        try { result = winner.get(150, TimeUnit.SECONDS); }
        catch (Exception e) { result = ""; }
        for (java.util.concurrent.Future<?> f : futs) f.cancel(true);   // stop the losers
        return result;
    }

    /**
     * Native tool-calling (JARVIS-ROADMAP #2): ask the ordered OpenAI-compatible clouds WITH tool schemas and
     * return the first raw response body that carries a tool_call (via {@link CloudModel#askWithTools}), or "" if
     * none do - so the caller falls back to the text planner. Sequential (planning isn't latency-critical) and a
     * complete no-op offline.
     */
    public String askWithTools(String prompt, String toolsJson, List<String> order) {
        if (brain == Brain.LOCAL || !online() || toolsJson == null || toolsJson.isBlank()) return "";
        List<CloudModel> cands = resolveCands(order);        // health-tiered selection (Phase 9); never blocks
        for (CloudModel c : cands) {
            if (!c.available() || !c.supportsOpenAiStream()) continue;   // OpenAI-shaped only (excludes gemini/anthropic)
            String body = "";
            try { body = c.askWithTools(prompt, toolsJson); }
            catch (Exception e) { Fault.note("cloud:" + c.name + " (tools)", e); }
            if (body != null && !body.isBlank()) { lastCloudWinner = c.name; return body; }
        }
        return "";
    }

    /**
     * Phase 9 (BRAIN-ROADMAP §D Phase 9): resolve ordered names to the keyed cloud models to race (<= RACE_LIMIT),
     * HEALTH-tiered so the turn routes TO the best available brain and AROUND the failing one.
     *
     * <p>The goal order (from {@link CloudPicker}) is re-partitioned by the watchdog's grade via
     * {@link CloudRoute#tier} (UP, then never-observed, then DEGRADED, then DOWN), preserving goal rank within
     * each tier — quality and reliability composed, not one overriding the other. Then a first pass selects the
     * available non-DOWN models; only if that leaves NOTHING does a last-resort pass include DOWN, so the router
     * NEVER blocks (safe default, the Prahari contract). The chosen set + its health tier is recorded for the
     * LAP via {@link #recordRoute}, so a degraded/dead path is observable, not silent.
     *
     * <p><b>Parity:</b> with no watchdog ({@code health == null}, the offline/un-instrumented case) the grade is
     * uniformly UNKNOWN, {@link CloudRoute#tier} is the identity, the DOWN-skip is a no-op, and this reduces
     * EXACTLY to the pre-Phase-9 selection (goal order, available models, capped at RACE_LIMIT). Reversible:
     * {@code VYOM_ROUTE_HEALTH_TIERS=0} disables the tiering even when a watchdog is present (grade still gates
     * the DOWN-skip, as before). Research: 06-basal-ganglia.md §11 "arbitrate ... by reliability — use the cache
     * only while it has recently been right"; 11-cingulate-acc.md §11 "abandon [a failing approach] at a
     * threshold ... replaces fixed retry counts".
     */
    private List<CloudModel> resolveCands(List<String> order) {
        ModelHealth h = health;
        boolean tier = Env.i("VYOM_ROUTE_HEALTH_TIERS", 1) != 0;   // default on = the shipped Phase-9 behaviour
        List<String> names = (tier && h != null) ? CloudRoute.tier(order, h::grade) : order;
        List<CloudModel> cands = select(names, h, true);           // pass 1: prefer non-DOWN (abandon the failing path)
        if (cands.isEmpty()) cands = select(names, h, false);      // last resort: never block (try even a DOWN model)
        recordRoute(cands, h);                                     // classify + LAP visibility (no silent failure)
        return cands;
    }

    /** One selection pass: walk {@code names} (already health-tiered), take the available models (keyed AND not
     *  in 429 cooldown), capped at RACE_LIMIT. When {@code skipDown}, a model the watchdog grades DOWN is passed
     *  over (the "abandon the failing approach" rule); with no watchdog this skip is a no-op (full parity). */
    private List<CloudModel> select(List<String> names, ModelHealth h, boolean skipDown) {
        List<CloudModel> cands = new ArrayList<>();
        for (String want : names) {
            if (cands.size() >= RACE_LIMIT) break;
            for (CloudModel c : clouds)
                if (c.name.equals(want) && c.available() && !cands.contains(c)
                        && !(skipDown && h != null && h.grade(c.name) == ModelHealth.Grade.DOWN)) cands.add(c);
        }
        return cands;
    }

    /** Classify the resolved candidate set by health and record the decision for the LAP + {@link #lastRouteReason}.
     *  The DOWN-with-keyed case (every cloud cooling/dead) is the one the research insists must be reported, not
     *  swallowed — so the local fall-through that follows is a detected event. The LAP token is omitted only when
     *  NO cloud is keyed at all (a benign local-by-config box), keeping the LAP line byte-identical there. */
    private void recordRoute(List<CloudModel> cands, ModelHealth h) {
        List<ModelHealth.Grade> grades = new ArrayList<>(cands.size());
        List<String> picked = new ArrayList<>(cands.size());
        for (CloudModel c : cands) {
            grades.add(h == null ? ModelHealth.Grade.UNKNOWN : h.grade(c.name));
            picked.add(c.name);
        }
        int keyed = 0;
        for (CloudModel c : clouds) if (c.hasKey()) keyed++;
        CloudRoute.Cloud state = CloudRoute.classify(grades);
        String reason = CloudRoute.reason(state, picked, keyed);
        lastRouteReason = reason;
        if (keyed > 0) Lap.route(reason);   // only when a cloud path genuinely exists (no LAP change on a local-only box)
    }

    /** record latency/success for stats AND feed Prahari the real outcome (fires for every racer). */
    private void reportOutcome(String name, String reply, long ms) {
        boolean ok = reply != null && !reply.isBlank();
        FastRouter.record(name, ms, ok);
        ModelHealth h = health;
        if (h != null) h.observe(name, ok, ms);
    }

    private static String names(List<CloudModel> cs) {
        StringBuilder b = new StringBuilder();
        for (CloudModel c : cs) { if (b.length()>0) b.append(", "); b.append(c.name); }
        return b.toString();
    }

    private String callOllama(String model, String prompt) {
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("stream", false);
            body.addProperty("keep_alive", FastRouter.keepAlive(model, online() && cloudEnabled()));
            com.google.gson.JsonObject opts = new com.google.gson.JsonObject();
            opts.addProperty("temperature", 0);
            int ctx = 8192; String envCtx = Env.get("VYOM_OLLAMA_CTX"); if (envCtx != null && !envCtx.isBlank()) try { ctx = Integer.parseInt(envCtx.trim()); } catch (Exception ignored) {} opts.addProperty("num_ctx", ctx);
            body.add("options", opts);
            body.addProperty("prompt", prompt);
            
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(Duration.ofMinutes(3))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return "";
            return stripThink(com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject().get("response").getAsString());
        } catch (Exception e) {
            return "";
        }
    }

    /** Strip a local model's {@code <think>…</think>} reasoning block (Qwen3-class models like
     *  vyom-think:30b emit one even under /no_think). Keeps plans and judged answers clean. */
    static String stripThink(String s) {
        if (s == null) return "";
        int open = s.indexOf("<think>");
        if (open < 0) return s;
        int close = s.indexOf("</think>", open);
        if (close < 0) return s;
        return (s.substring(0, open) + s.substring(close + 8)).stripLeading();
    }

    /**
     * Stream a response from a local Ollama model. Each token is fed to {@code onToken} as it arrives,
     * with the accumulated text so far (same contract as cloud streaming). Returns the full response.
     * Falls back to the blocking path if the stream fails partway through.
     */
    String callOllamaStream(String model, String prompt, java.util.function.Consumer<String> onToken) {
        if (onToken == null) return callOllama(model, prompt);
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("stream", true);
            body.addProperty("keep_alive", FastRouter.keepAlive(model, online() && cloudEnabled()));
            com.google.gson.JsonObject opts = new com.google.gson.JsonObject();
            opts.addProperty("temperature", 0);
            int ctx = 8192; String envCtx = Env.get("VYOM_OLLAMA_CTX"); if (envCtx != null && !envCtx.isBlank()) try { ctx = Integer.parseInt(envCtx.trim()); } catch (Exception ignored) {} opts.addProperty("num_ctx", ctx);
            body.add("options", opts);
            body.addProperty("prompt", prompt);

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(Duration.ofMinutes(5))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(new com.google.gson.Gson().toJson(body)))
                    .build();
            HttpResponse<java.io.InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() != 200) return callOllama(model, prompt);
            StringBuilder full = new StringBuilder();
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(res.body(), java.nio.charset.StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (Abort.stopped()) break;
                    if (line.trim().isEmpty()) continue;
                    
                    com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(line).getAsJsonObject();
                    if (json.has("response")) {
                        String token = json.get("response").getAsString();
                        if (!token.isEmpty()) {
                            full.append(token);
                            try { onToken.accept(stripThink(full.toString())); } catch (Exception ignored) {}
                        }
                    }
                    if (json.has("done") && json.get("done").getAsBoolean()) break;
                }
            }
            return stripThink(full.toString());
        } catch (Exception e) {
            return callOllama(model, prompt);
        }
    }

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
