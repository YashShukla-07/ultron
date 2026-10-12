import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OllamaModels — the models resident inside Ollama, as one {@link Lifecycle} resource. Ollama's own
 * {@code keep_alive} timers stay the idle policy (fast 5m / heavy 30s / cloud-primary 30s / VLM 2m — unchanged);
 * this adds the two things a timer can't do:
 * <ul>
 *   <li><b>know which models are OURS</b> — every model Vyom asks Ollama to hold resident is noted here (via
 *       {@link FastRouter#keepAlive} and the VLM call), so a model someone else loaded into a shared server is never
 *       touched;</li>
 *   <li><b>release on a mode flip</b> — when the cloud becomes the brain, OUR non-embedding models are unloaded
 *       right away ({@code keep_alive:0}) instead of sitting out their window. Embeddings stay: semantic memory uses
 *       them online too.</li>
 * </ul>
 */
final class OllamaModels {
    private OllamaModels() {}

    private static final Set<String> OURS = ConcurrentHashMap.newKeySet();

    /** Record that Vyom asked Ollama to keep {@code model} resident. Cheap; safe from any thread. */
    static void noteOurs(String model) { if (model != null && !model.isBlank()) OURS.add(norm(model)); }

    /** Did Vyom load this model? (test seam + readout) */
    static boolean isOurs(String model) { return model != null && !model.isBlank() && OURS.contains(norm(model)); }

    /** Ollama's canonical name: an untagged request ("vyom") is listed by /api/ps as "vyom:latest", so both sides are
     *  compared with ":latest" appended when the last path segment carries no tag ("host:5000/x" is still untagged). */
    static String norm(String model) {
        String m = model.trim();
        return m.substring(m.lastIndexOf('/') + 1).contains(":") ? m : m + ":latest";
    }

    /** test seam */
    static void forgetForTest() { OURS.clear(); }

    /** Embedding models are never released by a mode flip — semantic recall needs them online and offline. */
    static boolean isEmbed(String model) { return model != null && model.toLowerCase().contains("embed"); }

    /** One resident model as Ollama reports it. {@code expiresInMs} is wall-clock based (a sleeping Mac pauses
     *  Ollama's timer, so after a wake it can read negative until Ollama's scheduler catches up). */
    record Loaded(String name, long expiresInMs, long vramMb) {}

    /** The models Ollama holds right now ({@code GET /api/ps}); empty on any failure. */
    static List<Loaded> resident() {
        List<Loaded> out = new ArrayList<>();
        try {
            HttpRequest r = HttpRequest.newBuilder().uri(URI.create(OllamaManager.base() + "/api/ps"))
                    .timeout(Duration.ofSeconds(2)).GET().build();
            HttpResponse<String> res = Http.AI.send(r, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return out;
            var models = com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject().getAsJsonArray("models");
            if (models == null) return out;
            long now = System.currentTimeMillis();
            for (var el : models) {
                var o = el.getAsJsonObject();
                String name = o.has("name") ? o.get("name").getAsString() : null;
                if (name == null) continue;
                long exp = -1;
                try { exp = java.time.OffsetDateTime.parse(o.get("expires_at").getAsString()).toInstant().toEpochMilli() - now; }
                catch (Exception ignored) {}
                long vram = o.has("size_vram") ? o.get("size_vram").getAsLong() >> 20 : 0;
                out.add(new Loaded(name, exp, vram));
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** VYOM_OFFLINE_ONE_HEAVY (default ON): an offline turn holds at most ONE big local model at a time. Reversible. */
    static boolean oneHeavyEnabled() {
        String v = Env.get("VYOM_OFFLINE_ONE_HEAVY");
        if (v == null || v.isBlank()) return true;
        v = v.trim().toLowerCase();
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no"));
    }

    /**
     * VYOM_LOCAL_DEBATE_ONE_HEAVY: an offline DEBATED turn runs on ONE big local model. When the local debate's chair
     * is the heavy 30B, the 30B also writes the proposal (instead of the 7B), and Nirnay's offline triage uses a model
     * that is ALREADY resident — so a COMPLEX offline turn never loads the 7B next to (or just before) the 30B.
     * Unset/blank ⇒ {@code def}; {@code 0/off/false/no} ⇒ off, anything else ⇒ on. Reversible.
     */
    static boolean localDebateOneHeavy() {
        String v = Env.get("VYOM_LOCAL_DEBATE_ONE_HEAVY");
        if (v == null || v.isBlank()) return LOCAL_DEBATE_ONE_HEAVY_DEFAULT;
        v = v.trim().toLowerCase();
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no"));
    }
    static final boolean LOCAL_DEBATE_ONE_HEAVY_DEFAULT = false;

    /** The heavy 30B: the offline planner, and — unless {@link #localChairModel} says otherwise — the offline answer roles. */
    static final String DEFAULT_LOCAL_CHAIR = "vyom-think:30b";

    /**
     * VYOM_LOCAL_CHAIR_MODEL: the local model for the offline ANSWER-producing roles — the local debate's chair
     * ({@code Bodh.localBodh}) and the offline second-opinion judge ({@code Samiksha}). Unset/blank ⇒
     * {@link #DEFAULT_LOCAL_CHAIR} (today's model, byte-identical). Meant for {@code vyom-think:30b-chat}
     * (models/vyom-think-30b-chat.Modelfile): the SAME 30B weights with Vyom's chat persona instead of the planning-engine
     * prompt + tool-plan few-shots, which made the chair's answers terse. The planner is unaffected (stays on
     * vyom-think:30b). Reversible: unset it.
     */
    static String localChairModel() {
        String v = Env.get("VYOM_LOCAL_CHAIR_MODEL");
        return (v == null || v.isBlank()) ? DEFAULT_LOCAL_CHAIR : v.trim();
    }

    // ---- two tags, one runner: Ollama keys a loaded runner by its WEIGHTS blob, not by tag ----------------------
    // Measured (Ollama 0.32.5): with vyom-think:30b loaded, a call to vyom-think:30b-chat (same blob) loads in 0.2 s on
    // the SAME runner and /api/ps keeps listing only "vyom-think:30b". So a name-only residency check misses it, and a
    // naive "evict the other heavy" would throw away the very runner the next call reuses (a ~20 s reload).

    /** tag (canonical) → its weights blob ("sha256-<hex>"), from {@code /api/show}. Only successful lookups are cached. */
    private static final java.util.Map<String, String> WEIGHTS = new ConcurrentHashMap<>();

    /** The live weights lookup ({@code /api/show}, cached); null when unknown. */
    static final java.util.function.Function<String, String> LIVE_WEIGHTS = OllamaModels::weightsOf;

    /** The weights blob a tag loads ({@code POST /api/show} → its modelfile's FROM line); null on any failure. Cached. */
    static String weightsOf(String model) {
        if (model == null || model.isBlank()) return null;
        String key = norm(model), hit = WEIGHTS.get(key);
        if (hit != null) return hit;
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            HttpRequest r = HttpRequest.newBuilder().uri(URI.create(OllamaManager.base() + "/api/show"))
                    .timeout(Duration.ofSeconds(2)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            HttpResponse<String> res = Http.AI.send(r, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) return null;
            var o = com.google.gson.JsonParser.parseString(res.body()).getAsJsonObject();
            String w = weightsFrom(o.has("modelfile") ? o.get("modelfile").getAsString() : null);
            if (w != null) WEIGHTS.put(key, w);
            return w;
        } catch (Exception e) { return null; }
    }

    /** PURE: the weights blob named by a modelfile's first FROM line ({@code FROM /…/blobs/sha256-<hex>}), else null. */
    static String weightsFrom(String modelfile) {
        if (modelfile == null) return null;
        for (String line : modelfile.split("\n")) {
            String t = line.strip();
            if (!t.regionMatches(true, 0, "FROM ", 0, 5)) continue;
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("sha256[-:]([0-9a-f]{64})").matcher(t);
            return m.find() ? "sha256-" + m.group(1) : null;
        }
        return null;
    }

    /** PURE given {@code weights}: do two HEAVY tags load the same weights blob (= share one runner)? Unknown ⇒ false. */
    static boolean sameWeights(String a, String b, java.util.function.Function<String, String> weights) {
        if (a == null || b == null || weights == null) return false;
        String wa = weights.apply(a), wb = weights.apply(b);
        return wa != null && wa.equals(wb);
    }

    /** PURE given {@code weights}: do two HEAVY tags load DIFFERENT weights (= two runners)? Unknown ⇒ false. */
    static boolean differentWeights(String a, String b, java.util.function.Function<String, String> weights) {
        if (a == null || b == null || weights == null) return false;
        String wa = weights.apply(a), wb = weights.apply(b);
        return wa != null && wb != null && !wa.equals(wb);
    }

    /** test seam */
    static void forgetWeightsForTest() { WEIGHTS.clear(); }

    /** The resident models' names ({@code GET /api/ps}); empty on any failure. */
    static List<String> residentNames() {
        List<String> out = new ArrayList<>();
        for (Loaded m : resident()) out.add(m.name());
        return out;
    }

    /** Is {@code model} among {@code residentNames} (canonical-name compare)? Pure. */
    static boolean isResident(String model, List<String> residentNames) {
        if (model == null || residentNames == null) return false;
        for (String n : residentNames) if (n != null && norm(n).equals(norm(model))) return true;
        return false;
    }

    /**
     * Is {@code model} resident, counting a HEAVY tag that rides another resident heavy tag's runner (same weights
     * blob — e.g. vyom-think:30b-chat while /api/ps lists vyom-think:30b)? The weights are only looked up for a heavy
     * model whose name is NOT listed, against resident heavies — so a name hit or a small model never costs a lookup.
     * Pure given {@code weights}.
     */
    static boolean isResidentShared(String model, List<String> residentNames, java.util.function.Function<String, String> weights) {
        if (isResident(model, residentNames)) return true;
        if (model == null || residentNames == null || !FastRouter.isOfflineOnly(model)) return false;
        for (String n : residentNames)
            if (n != null && FastRouter.isOfflineOnly(n) && sameWeights(n, model, weights)) return true;
        return false;
    }

    /** {@link #isResidentShared} with the live weights lookup. */
    static boolean isResidentShared(String model, List<String> residentNames) {
        return isResidentShared(model, residentNames, LIVE_WEIGHTS);
    }

    /**
     * PURE: which local model Nirnay's offline triage should use under {@link #localDebateOneHeavy}. A model that is
     * ALREADY resident wins — the heavy first (it is this line of work's brain), then the usual triage model, then any
     * other resident local chat model (never an embedding or vision model) — so the triage never loads anything.
     * Nothing resident: a non-SIMPLE keyword verdict will run the offline debate, which loads the heavy anyway, so
     * triage on the heavy (no extra load); a SIMPLE verdict keeps the usual small triage model (loading the heavy
     * for a maybe-greeting would be the waste).
     */
    static String triageModelFor(List<String> residentNames, boolean kwNonSimple, String heavy, String usual) {
        return triageModelFor(residentNames, kwNonSimple, heavy, usual, LIVE_WEIGHTS);
    }

    /** {@link #triageModelFor} with an explicit weights lookup: the heavy counts as resident when another heavy tag on
     *  the SAME weights holds the runner (VYOM_LOCAL_CHAIR_MODEL=vyom-think:30b-chat) — triage then asks for the heavy
     *  and rides that runner, instead of falling through to whatever name /api/ps happens to list. Pure. */
    static String triageModelFor(List<String> residentNames, boolean kwNonSimple, String heavy, String usual,
                                 java.util.function.Function<String, String> weights) {
        if (isResidentShared(heavy, residentNames, weights)) return heavy;
        if (isResident(usual, residentNames)) return usual;
        if (residentNames != null)
            for (String n : residentNames) {
                if (n == null || n.isBlank() || isEmbed(n)) continue;
                String l = n.toLowerCase();
                if (l.contains("-vl") || l.contains("vision") || l.contains("llava")) continue;
                return n;
            }
        return kwNonSimple ? heavy : usual;
    }

    /**
     * OFFLINE "one heavy at a time" (VYOM_OFFLINE_ONE_HEAVY, default ON). Before a HEAVY local model
     * ({@link FastRouter#isOfflineOnly} — the 30B, the real RAM hog) is loaded, release OUR resident SMALL
     * (non-heavy) non-embedding models so the heavy model loads into a slot already free of them. Measured
     * (docs/latency-baseline.md): an offline COMPLEX turn runs the 7B proposer (≈5 GB) for ~150 s, then loads the
     * 30B (≈13.6 GB) chair; letting Ollama decide the handoff left a non-deterministic window where the just-freed
     * 7B pages and the loading 30B drove free memory to ~14 MB. Evicting the small model EXPLICITLY first (its
     * {@code keep_alive:0}) makes the handoff deterministic — the heavy load never fights the 7B for pages, and the
     * turn's resident set is one big model, not two.
     *
     * <p>Deliberately ONE-DIRECTIONAL: it NEVER evicts a warm heavy before a small (L3: a cold heavy reload costs
     * 5–20 s — the small is the cheap one to reload later), nor a warm heavy on the incoming heavy's own weights (one
     * shared runner); only OUR heavy on DIFFERENT weights gives way to the incoming heavy. No-op online ({@code cloudPrimary}), when the flag is
     * off, or when the incoming model isn't heavy. Embeddings stay (semantic recall needs them). A model someone
     * else loaded is never touched. Returns the names released.
     */
    static List<String> oneHeavyBefore(String incoming, boolean cloudPrimary) {
        List<String> residentNames = new ArrayList<>();
        // Only pay a /api/ps round-trip when a HEAVY load is actually incoming offline — the common small-model
        // path short-circuits here (toReleaseForHeavy would return empty anyway), so no extra HTTP on the hot path.
        if (!cloudPrimary && oneHeavyEnabled() && incoming != null && FastRouter.isOfflineOnly(incoming))
            for (Loaded m : resident()) residentNames.add(m.name());
        List<String> released = new ArrayList<>();
        for (String name : toReleaseForHeavy(incoming, cloudPrimary, residentNames))
            if (unload(name)) released.add(name);
        if (!released.isEmpty())
            System.out.println("LIFECYCLE one-heavy: released " + released + " before loading " + incoming);
        return released;
    }

    /**
     * PURE decision (unit-tested without a model): which of {@code residentNames} must be unloaded before the
     * incoming heavy model loads. Empty online, when the flag is off, when the incoming model isn't heavy, or when
     * nothing resident qualifies. A name qualifies only if it is a SMALL (non-heavy) model that is OURS and not an
     * embedding model — never a warm heavy (one-directional; the one exception is OUR heavy on different weights, see
     * the 4-arg form), never embeddings, never someone else's model.
     */
    static List<String> toReleaseForHeavy(String incoming, boolean cloudPrimary, List<String> residentNames) {
        return toReleaseForHeavy(incoming, cloudPrimary, residentNames, LIVE_WEIGHTS);
    }

    /**
     * {@link #toReleaseForHeavy} with an explicit weights lookup. A resident HEAVY is still never released for a small
     * model, and never when it is the incoming model's own runner — the same tag, or another tag on the SAME weights
     * (planner vyom-think:30b → chair vyom-think:30b-chat share one runner; releasing it would force a ~20 s reload).
     * The one heavy it DOES release is OUR heavy on DIFFERENT weights (a VYOM_LOCAL_CHAIR_MODEL pointing at another
     * big model): two of those can't both fit, so the old one goes first instead of Ollama juggling both. Unknown
     * weights ⇒ left alone. The weights are looked up only for an OUR heavy under a different name, so with one heavy
     * tag in use (the default) this never costs a lookup. Pure given {@code weights}.
     */
    static List<String> toReleaseForHeavy(String incoming, boolean cloudPrimary, List<String> residentNames,
                                          java.util.function.Function<String, String> weights) {
        if (cloudPrimary || !oneHeavyEnabled()) return List.of();
        if (incoming == null || !FastRouter.isOfflineOnly(incoming)) return List.of();
        List<String> out = new ArrayList<>();
        if (residentNames == null) return out;
        for (String name : residentNames) {
            if (name == null || name.isBlank()) continue;
            if (FastRouter.isOfflineOnly(name)) {             // a warm heavy: kept unless it is OUR other-weights heavy
                if (isOurs(name) && !norm(name).equals(norm(incoming)) && differentWeights(name, incoming, weights))
                    out.add(name);
                continue;
            }
            if (isEmbed(name) || !isOurs(name)) continue;     // keep embeddings; never touch someone else's model
            if (norm(name).equals(norm(incoming))) continue;  // (incoming is heavy, so this never matches — be exact)
            out.add(name);
        }
        return out;
    }

    /** Unload every resident model that is OURS and not an embedding model. Returns the names released. */
    static List<String> releaseOurs() {
        List<String> released = new ArrayList<>();
        for (Loaded m : resident()) {
            if (!isOurs(m.name()) || isEmbed(m.name())) continue;
            if (unload(m.name())) released.add(m.name());
        }
        if (!released.isEmpty()) System.out.println("LIFECYCLE released local models (cloud is the brain): " + released);
        return released;
    }

    /** Ask Ollama to drop one model now ({@code keep_alive:0}, no prompt = load/unload only). */
    private static boolean unload(String model) {
        try {
            com.google.gson.JsonObject body = new com.google.gson.JsonObject();
            body.addProperty("model", model);
            body.addProperty("keep_alive", 0);
            HttpRequest r = HttpRequest.newBuilder().uri(URI.create(OllamaManager.base() + "/api/generate"))
                    .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body.toString())).build();
            return Http.AI.send(r, HttpResponse.BodyHandlers.discarding()).statusCode() == 200;
        } catch (Exception e) { return false; }
    }

    /** Readout: each resident model, whose it is, its VRAM and how long until Ollama releases it on its own. */
    static String detail() {
        List<Loaded> res = resident();
        if (res.isEmpty()) return "none resident";
        StringBuilder sb = new StringBuilder();
        for (Loaded m : res) {
            if (sb.length() > 0) sb.append("; ");
            sb.append(m.name()).append(" (").append(isOurs(m.name()) ? "mine" : "not mine")
              .append(isEmbed(m.name()) ? ", embeddings" : "").append(", ").append(m.vramMb()).append(" MB, keep_alive ")
              .append(m.expiresInMs() < 0 ? "expired/pending" : Lifecycle.human(m.expiresInMs()) + " left").append(')');
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ heavy admission (the user's order: low pressure)

    /** VYOM_HEAVY_ADMISSION (default ON): refuse to START loading a heavy model while memory pressure is critical. */
    static boolean admissionEnabled() {
        String v = Env.get("VYOM_HEAVY_ADMISSION");
        if (v == null || v.isBlank()) return true;
        v = v.trim().toLowerCase();
        return !(v.equals("0") || v.equals("false") || v.equals("off") || v.equals("no"));
    }

    /** The kernel's memory-pressure level (1 normal, 2 warn, 4 critical); 1 when unreadable. Test seam: replaceable. */
    static volatile java.util.function.IntSupplier pressureProbe = new java.util.function.IntSupplier() {
        public int getAsInt() {
            try {
                Process p = new ProcessBuilder("sysctl", "-n", "kern.memorystatus_vm_pressure_level").redirectErrorStream(true).start();
                String o = new String(p.getInputStream().readAllBytes()).trim();
                p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS);
                return Integer.parseInt(o);
            } catch (Exception e) { return 1; }
        }
    };

    /**
     * May this local call LOAD {@code model} now? Measured (docs/latency-baseline.md): loading the ~13 GB 30B on this
     * 16 GB Mac drives pressure to critical and the whole machine stalls; doing it while pressure is ALREADY critical
     * (another app is using the memory) freezes it. So, offline only, for a HEAVY model that is NOT already resident:
     * if pressure reads critical twice a second apart, refuse — the caller falls back to its lighter path exactly as
     * on any failed local call — and say why. A resident heavy is always admitted (no new memory needed).
     */
    static boolean admitHeavy(String model, boolean cloudPrimary) {
        if (cloudPrimary || !admissionEnabled() || model == null || !FastRouter.isOfflineOnly(model)) return true;
        if (pressureProbe.getAsInt() < 4) return true;
        try { Thread.sleep(1_000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        if (pressureProbe.getAsInt() < 4) return true;
        List<String> names = new ArrayList<>();
        for (Loaded m : resident()) names.add(m.name());
        if (isResidentShared(model, names)) return true;            // already loaded (any tag on the same weights)
        Fault.note("heavy-admission", "memory pressure is critical — not loading " + model
                + " now (it would freeze the Mac); using the lighter model for this step");
        return false;
    }

    /** Register as a child of the "ollama" server row. Online policy: release OUR non-embedding models. */
    static void register() {
        Lifecycle.resource("ollama-models", Lifecycle.Kind.MODEL,
                "keep_alive offline fast 5m / heavy 30s, online 30s, vision 2m; ONLINE flip: my non-embedding models unloaded now")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return !resident().isEmpty(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() {
                for (Loaded m : resident()) if (isOurs(m.name())) return true;
                return false; } })
            .detail(OllamaModels::detail)
            .onCloudPrimary(new Runnable() { public void run() { releaseOurs(); } })
            .under("ollama")
            .register();
    }
}
