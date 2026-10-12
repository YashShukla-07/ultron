import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Bodh (बोध - "cognition / understanding") - Vyom's multi-model deliberation chamber, and the LIVE half of
 * the churning principle (Manthan is the idle half). A medium-or-hard question isn't answered by whichever
 * cloud replies first; it is put to a small bodh of models that COOPERATE: a proposer drafts, a critic tears
 * it apart, and a chair (the sharpest model) synthesises the final reply in Vyom's voice. Different model
 * families lead each seat, so the answer is cross-checked by genuinely different reasoners.
 *
 * Bodh has a direct line to both of Vyom's knowledge sources:
 *   - GYAN: it injects the refined per-field {@link Knowledge} into every seat, so the debate reasons WITH
 *     everything Vyom has already learned.
 *   - THE INTERNET: for a question that needs fresh or precise facts, it pulls live web.search results into
 *     the debate (as untrusted DATA), so the answer is grounded in current reality, not just model priors.
 *
 * Two feedback loops close the circle:
 *   - a one-line insight per debate -> {@link Manthan} folds it into the {@link Playbook} (reusable approach).
 *   - the final answer itself -> filed into the raw {@link Knowledge} pool, so Manthan RE-REFINES it into
 *     durable knowledge. Bodh's own conclusions become part of what Vyom knows.
 *
 * A complete no-op when offline/un-keyed ({@link #deliberate} returns null, caller falls back to one model).
 *
 * <p>PHASE 3 (BRAIN-ROADMAP §D Phase 3) — the higher tiers ({@link #uuchBodh}, {@link #paramBodh}) ARE the
 * "recurrent refinement" of the fast→escalate hierarchy (P9): they run only when the cheap gist (Vivek) plus
 * the ambiguity-gated re-triage (Nirnay) escalated the turn past SIMPLE, so depth is spent on hard cases, not
 * a keyword. The escalation trigger is explicit and traceable upstream (Nirnay.decide → the LAP {@code triage=}
 * token); Bodh simply honours the level it is handed.
 */
public class Bodh {

    // Distinct seats by DESIGN: each role leads with a different model family, so the debate is a real
    // cross-check instead of one family marking its own work. The chair (CloudPicker.planOrder) leads with
    // Groq's gpt-oss-120b, so the proposer leads with MiniMax-M3 and the critic with GLM-5.2 / Nemotron.
    private static final List<String> PROPOSE_ORDER  = List.of("or-deepseek", "gemini-3.1-pro", "or-minimax27", "mistral-medium", "or-gemma-flash");
    // a SECOND, deliberately different proposer lineup - Param Bodh gets two diverse first answers to weigh.
    private static final List<String> PROPOSE_ALT_ORDER = List.of("hf-glm53", "or-super", "gemini-3.8", "hf-kimi-k3", "groq");
    private static final List<String> CRITIQUE_ORDER = List.of("or-qwen", "magistral", "or-super", "gemini-3.1-pro", "or-lightning");
    // the chair uses the sharpest-first planning order (Claude leads when keyed, else gpt-oss-120b).

    private static final int MAX_INSIGHTS = 200;

    private final AiRouter router;
    private final Knowledge knowledge;   // Gyan's refined knowledge, injected into the debate (may be null)
    private final Registry registry;     // for web.search - Bodh's direct line to the internet (may be null)
    private final Deque<String> insights = new ArrayDeque<>();   // drained by Manthan into the Playbook

    private volatile String lastTranscript = "";

    public Bodh(AiRouter router) { this(router, null, null); }
    public Bodh(AiRouter router, Knowledge knowledge, Registry registry) {
        this.router = router;
        this.knowledge = knowledge;
        this.registry = registry;
    }

    public synchronized boolean hasInsights() { return !insights.isEmpty(); }

    public synchronized List<String> drainInsights() {
        List<String> out = new java.util.ArrayList<>(insights);
        insights.clear();
        return out;
    }

    public String lastTranscript() { return lastTranscript; }

    /** back-compat: the full (Param Bodh) debate. */
    public String deliberate(String question, String flow) { return paramBodh(question, flow); }

    /**
     * UUCH BODH (उच्च - "higher") - MEDIUM cognition (a light debate). One proposer drafts, the chair
     * finalises, both grounded in Gyan's knowledge (+ fresh web when the question needs it). Two model calls:
     * still cross-checked (the chair is a different, sharper model than the proposer) and grounded, but quick.
     * The middle of the three cognition tiers: Bodh (basic, one model) < Uuch Bodh (higher) < Param Bodh
     * (supreme). Returns null on the usual no-op conditions so the caller falls back to a single-model answer.
     */
    public String uuchBodh(String question, String flow) {
        if (!cloudUsable()) return null;   // debate needs cloud brains; LOCAL pin / offline -> caller answers locally
        if (panelDead()) return null;      // FAST-FAIL: whole debate panel down/429/402 -> skip, single model answers
        String[] g = begin(question, flow);
        if (g == null) return null;
        String grounding = g[0], ctx = g[1];

        String proposal = router.askClouds(proposePrompt(question, ctx, grounding), PROPOSE_ORDER);
        if (proposal == null || proposal.isBlank() || SpeakStream.cancelled()) return null;

        String verdict = router.askCloudsStream(judgePrompt(question, proposal, "", grounding, ctx), CloudPicker.planOrder(), SpeakStream.current());
        return record(question, "PROPOSAL:\n" + proposal.strip(),
                      (verdict == null || verdict.isBlank()) ? proposal : verdict);
    }

    /**
     * PARAM BODH (परम - "supreme") - HARD cognition (the deep debate). TWO proposers from DIFFERENT model
     * families draft independently, a critic weighs BOTH and finds the flaws, and the chair synthesises the
     * best final answer - all grounded in Gyan's knowledge + live web facts. More minds, more scrutiny: this
     * is the full churn reserved for genuinely hard questions. Four model calls; HARD-only, so it stays rare.
     */
    public String paramBodh(String question, String flow) {
        if (!cloudUsable()) return null;   // debate needs cloud brains; LOCAL pin / offline -> caller answers locally
        if (panelDead()) return null;      // FAST-FAIL: whole debate panel down/429/402 -> skip, single model answers
        String[] g = begin(question, flow);
        if (g == null) return null;
        String grounding = g[0], ctx = g[1];

        // The two proposers are INDEPENDENT (different model families, same prompt), so run them concurrently
        // instead of one-after-another: proposer B races on a background thread while proposer A runs here, so
        // Param Bodh pays one proposer's latency, not two. The critic and chair below still run in sequence -
        // they genuinely depend on what came before.
        String pp = proposePrompt(question, ctx, grounding);
        CompletableFuture<String> fB = CompletableFuture.supplyAsync(() -> safeAsk(pp, PROPOSE_ALT_ORDER));
        String propA = router.askClouds(pp, PROPOSE_ORDER);
        String propB = join(fB);
        if (propA == null || propA.isBlank() || SpeakStream.cancelled()) return null;
        String combined = "Proposal A:\n" + propA.strip()
                + (propB == null || propB.isBlank() ? "" : "\n\nProposal B:\n" + propB.strip());
        if (SpeakStream.cancelled()) return null;

        // INVESTIGATION: the bodh acts to CHECK ITSELF. Having drafted, it names the few factual claims most
        // worth verifying and runs live read-only searches on them, then the critic and chair reason over that
        // fresh evidence instead of only over model priors. Bounded + safe; "" when nothing needs checking.
        String evidence = investigate(question, combined);
        String groundingPlus = grounding + evidence;
        if (SpeakStream.cancelled()) return null;

        String critique = router.askClouds(critiquePrompt(question, combined, groundingPlus, ctx), CRITIQUE_ORDER);
        if (SpeakStream.cancelled()) return null;

        String verdict = router.askCloudsStream(judgePrompt(question, combined, critique, groundingPlus, ctx), CloudPicker.planOrder(), SpeakStream.current());
        String transcript = combined + (critique == null || critique.isBlank() ? "" : "\n\nCRITIQUE:\n" + critique.strip())
                + (evidence.isBlank() ? "" : "\n" + evidence);
        return record(question, transcript, (verdict == null || verdict.isBlank()) ? propA : verdict);
    }

    // ---- INVESTIGATION: tool-using deliberation (the debate gathers its own evidence) --------------------

    /** Tools the debate may invoke ON ITS OWN - strictly READ-ONLY and external, so an autonomous background
     *  debate can never write, delete, send, or read local files it wasn't handed. Extending this set is the one
     *  place to widen what Bodh can check with; every entry must be SAFE (verified again at call time). */
    private static final java.util.Set<String> INVESTIGATE_TOOLS = java.util.Set.of("web.search");
    private static final int MAX_CHECKS = 2;   // at most this many verification searches per debate (cost + latency)

    /**
     * Let the bodh verify its own drafts: ask which factual claims most need checking, then run the allowlisted
     * read-only tool (web.search) on each and return a compact evidence block for the critic + chair. Safe by
     * construction - only allowlisted SAFE tools, at most {@link #MAX_CHECKS} calls, cancel/offline aware, every
     * failure swallowed - so it can never act on the world or slow a debate that shouldn't run. "" adds nothing.
     */
    private String investigate(String question, String drafts) {
        if (registry == null || !cloudUsable() || SpeakStream.cancelled()) return "";
        Tool search = registry.get("web.search");
        if (search == null || !INVESTIGATE_TOOLS.contains(search.name()) || search.risk() != Tool.Risk.SAFE) return "";

        List<String> queries = parseQueries(safeAsk(investigatePrompt(question, drafts), CRITIQUE_ORDER), MAX_CHECKS);
        if (queries.isEmpty()) return "";

        StringBuilder ev = new StringBuilder();
        for (String q : queries) {
            if (SpeakStream.cancelled()) break;
            try {
                ToolResult r = search.run(Map.of("query", q));
                if (r != null && r.ok() && r.output() != null && !r.output().isBlank())
                    ev.append("\n• ").append(q).append(" → ").append(trim(r.output(), 500));
            } catch (Exception ignored) {
                // a failed check just contributes no evidence; the debate proceeds on what it has.
            }
        }
        return ev.length() == 0 ? "" : "\n\nVERIFIED EVIDENCE (the bodh checked these live - trust it over priors):" + ev;
    }

    /** the fact-checker prompt: name up to MAX_CHECKS claims worth a live search, or NONE. Pure + static. */
    static String investigatePrompt(String question, String drafts) {
        return "You are the fact-checker on an expert bodh. Below are draft answers to the user's question. List "
             + "up to " + MAX_CHECKS + " SPECIFIC factual claims in them most worth verifying with a live web "
             + "search - each as a short search query, one per line, no numbering or commentary. Only claims "
             + "where being wrong would matter and a search could settle it (names, dates, numbers, current "
             + "facts). If nothing needs checking, reply with exactly: NONE\n\nQuestion: " + question
             + "\n\nDrafts:\n" + (drafts == null ? "" : drafts) + "\n";
    }

    /** parse the fact-checker's reply into clean search queries (bounded), stopping at NONE. Pure + static. */
    static List<String> parseQueries(String raw, int max) {
        List<String> out = new java.util.ArrayList<>();
        if (raw == null) return out;
        for (String line : raw.split("\\r?\\n")) {
            String s = line.strip().replaceFirst("^[-*\\d.)\\s]+", "").strip();   // drop bullets / numbering
            if (s.isEmpty()) continue;
            if (s.equalsIgnoreCase("none") || s.toUpperCase().startsWith("NONE")) break;
            s = s.replaceFirst("(?i)^query:\\s*", "").replaceAll("^[\"']+|[\"']+$", "").strip();   // strip label/quotes
            if (s.length() < 3 || s.length() > 120) continue;
            out.add(s);
            if (out.size() >= max) break;
        }
        return out;
    }

    /** length-cap a tool's output so one noisy result can't swamp the debate prompt. Pure + static. */
    static String trim(String s, int max) {
        String t = s.strip().replaceAll("\\s+", " ");
        return t.length() <= max ? t : t.substring(0, max) + " …";
    }

    // ---- OFFLINE debate: a real cross-check across LOCAL models when the cloud can't run -------------------

    /** a smaller/faster local model drafts; the first reachable one wins. */
    private static final List<String> LOCAL_PROPOSERS = List.of("qwen2.5:7b", "vyom-fast-trained:3b", "vyom-code:7b");
    /** a DIFFERENT, stronger local model reviews + finalises - the cross-check that makes it a debate, not one voice.
     *  This is the heavy 30B (also Nirnay's offline "heavy"); the chair actually seated is {@link #localChair}. */
    static final String LOCAL_CHAIR = OllamaModels.DEFAULT_LOCAL_CHAIR;

    /** The chair seated for this turn: VYOM_LOCAL_CHAIR_MODEL (e.g. vyom-think:30b-chat — the same 30B weights with
     *  Vyom's chat persona instead of the planning-engine prompt), else {@link #LOCAL_CHAIR}. */
    static String localChair() { return OllamaModels.localChairModel(); }

    /**
     * LOCAL BODH - the offline debate. When the cloud can't run (offline, LOCAL pin, or every cloud failed), Vyom
     * still doesn't answer a hard question with a single model: a smaller local model PROPOSES, then a different,
     * stronger local model ({@link #localChair}) reviews and finalises it, grounded in local Knowledge (no web
     * offline). Two local minds cross-checking beat one - the honest way offline reasoning gets DEEPER, not just
     * more reliable. Returns null when local models are pinned off or unreachable, so the caller falls back to a
     * single-model answer.
     */
    public String localBodh(String question, String flow) {
        if (router == null || question == null || question.isBlank() || !router.localEnabled()) return null;
        TurnLap.faculty("bodh");   // A0.1: tag the local debate's model calls

        if (SpeakStream.cancelled()) return null;
        String grounding = (knowledge != null ? knowledge.forPrompt(question, 6) : "");   // local RAG only; no web offline
        String ctx = flow == null ? "" : flow;
        String chair = localChair();

        String proposal = null;
        // VYOM_LOCAL_DEBATE_ONE_HEAVY: when the chair is the heavy 30B, the 30B drafts too — one big model per turn,
        // never the 7B proposer (~5 GB) loaded and run before the 30B (~13 GB). If the heavy can't draft, fall back
        // to the small proposers ONLY when the heavy is not resident (missing/unreachable): loading the 7B next to a
        // resident 30B is exactly the stack this avoids, so then the caller's single-model answer takes over.
        if (OllamaModels.localDebateOneHeavy() && FastRouter.isOfflineOnly(chair)) {
            try { proposal = router.askModel(chair, proposePrompt(question, ctx, grounding)); }
            catch (Exception e) { proposal = null; }
            // "resident" counts a chair tag riding another heavy tag's runner (same weights; /api/ps lists only one name)
            if ((proposal == null || proposal.isBlank())
                    && OllamaModels.isResidentShared(chair, OllamaModels.residentNames())) return null;
        }
        if (proposal == null || proposal.isBlank()) for (String m : LOCAL_PROPOSERS) {
            if (SpeakStream.cancelled()) return null;
            try { proposal = router.askModel(m, proposePrompt(question, ctx, grounding)); }
            catch (Exception e) { proposal = null; }
            if (proposal != null && !proposal.isBlank()) break;   // first reachable proposer wins
        }
        if (proposal == null || proposal.isBlank() || SpeakStream.cancelled()) return null;

        String verdict;
        try { verdict = router.askModel(chair, judgePrompt(question, proposal, "", grounding, ctx)); }
        catch (Exception e) { verdict = null; }
        return record(question, "LOCAL PROPOSAL:\n" + proposal.strip(),
                      (verdict == null || verdict.isBlank()) ? proposal : verdict);
    }

    /** can the debate run right now? It needs cloud brains: not when the user pinned LOCAL, none are keyed, or
     *  we're offline. When false the caller answers locally instead. */
    private boolean cloudUsable() {
        return router != null && router.cloudEnabled() && !router.clouds().isEmpty() && router.online();
    }

    /**
     * ONLINE FAST-FAIL (docs/latency-baseline.md §A1.1 #2): the whole debate panel is unavailable — no proposer
     * can draft (both proposer lineups down/429/402) AND the chair can't finalise — so the debate could only walk
     * dead providers for 1–20 s and return null. When that's the case, skip it and let the single-model answer
     * (which runs anyway) stand. Quality-neutral: both tiers REQUIRE a first proposal (uuchBodh's single proposer,
     * paramBodh's proposer A) and return null the moment it's blank — so if no proposer can be seated the debate
     * cannot contribute anything, whatever the chair's state. A no-op (never skips) when fast-fail is off —
     * {@link AiRouter#anyAvailable} returns true there. */
    private boolean panelDead() {
        return !router.anyAvailable(PROPOSE_ORDER);
    }

    /** shared setup: guard the no-op conditions and build the grounding. Returns {grounding, ctx} or null. */
    private String[] begin(String question, String flow) {
        if (question == null || question.isBlank()) return null;
        if (!cloudUsable()) return null;   // no-op when a debate can't run (LOCAL pin / no keys / offline)
        if (SpeakStream.cancelled()) return null;
        String ctx = flow == null ? "" : flow;
        String grounding = (knowledge != null ? knowledge.forPrompt(question, 6) : "") + Grounding.web(registry, question);
        return new String[]{grounding, ctx};
    }

    /** shared wrap-up: record the transcript, feed both learning loops (Playbook + Knowledge), return the verdict. */
    private String record(String question, String transcript, String verdict) {
        verdict = verdict.strip();
        lastTranscript = transcript;
        enqueue(distillInsight(question, verdict));   // -> Manthan -> Playbook (reusable approach)
        learn(question, verdict);                     // -> Knowledge raw pool -> Manthan re-refines (durable fact)
        return verdict;
    }

    /** feedback loop: file Bodh's own conclusion into the Knowledge pool (via the shared, gated learn) so
     *  Manthan re-refines it. Confidence + volatility + field routing all live in {@link Knowledge#learn}. */
    private void learn(String question, String verdict) {
        if (knowledge != null) knowledge.learn(question, verdict);
    }

    /** ask a cloud order, swallowing any failure to null - for the background (parallel proposer) branch. */
    private String safeAsk(String prompt, List<String> order) {
        try { return router.askClouds(prompt, order); } catch (Exception e) { return null; }
    }

    /** wait for a background proposer, returning null on any failure so the debate proceeds on the other one. */
    private static String join(CompletableFuture<String> f) {
        try { return f.get(); } catch (Exception e) { return null; }
    }

    private synchronized void enqueue(String insight) {
        if (insight == null || insight.isBlank()) return;
        insights.remove(insight);
        insights.addLast(insight);
        while (insights.size() > MAX_INSIGHTS) insights.removeFirst();
    }

    // ---- prompts (pure & static so the deliberation logic is unit-testable without a live model) ----

    static String proposePrompt(String question, String flow, String grounding) {
        return "You are one expert member of a bodh answering a user's question as accurately as possible.\n"
             + "Give your best answer with brief, honest reasoning. If you are unsure of a fact, say so rather "
             + "than inventing one - the bodh values truth over confidence."
             + (grounding == null ? "" : grounding)
             + (flow == null || flow.isBlank() ? "" : flow)
             + "\n\nQuestion: " + question + "\n";
    }

    static String critiquePrompt(String question, String proposal, String grounding, String flow) {
        return "You are the CRITIC on an expert bodh. Another member proposed the answer below to the "
             + "user's question. Your job is to make the final answer better: point out any factual errors, "
             + "flawed reasoning, missing nuance, or a clearer framing - checking it against the knowledge "
             + "and the conversation below where relevant. Be specific and concise. If the proposal is already "
             + "fully correct and complete, reply with exactly: SOUND\n"
             + (grounding == null ? "" : grounding)
             + (flow == null || flow.isBlank() ? "" : flow)
             + "\nQuestion: " + question + "\n\n"
             + "Proposed answer:\n" + proposal + "\n";
    }

    static String judgePrompt(String question, String proposal, String critique, String grounding, String flow) {
        String task = "You are the CHAIR of an expert bodh. A member proposed an answer and a critic "
             + "reviewed it. Produce the FINAL answer for the user: keep what is right, correct whatever the "
             + "critique legitimately caught, use the knowledge below where it makes the answer more precise, "
             + "and drop anything uncertain. Answer the user directly and concisely - do NOT mention the bodh, "
             + "the proposal, the critique, or that any review happened. Never invent facts; if something "
             + "genuinely can't be pinned down, say so plainly. Use the recent conversation below to resolve "
             + "references and to recall what the user already told you - do not claim you have no record of "
             + "something that is stated there.\n"
             + (grounding == null ? "" : grounding)
             + (flow == null || flow.isBlank() ? "" : flow)
             + "\nQuestion: " + question + "\n\n"
             + "Proposed answer:\n" + proposal + "\n\n"
             + "Critique:\n" + (critique == null || critique.isBlank() ? "(none)" : critique) + "\n";
        return Personality.voice(question, task);
    }

    /** Distil a resolved debate into one reusable Playbook line. Pure + static for testing. */
    static String distillInsight(String question, String answer) {
        if (question == null || answer == null) return "";
        String q = question.strip().replaceAll("\\s+", " ");
        if (q.length() > 90) q = q.substring(0, 90) + "…";
        String a = essence(answer);
        if (q.isEmpty() || a.isEmpty()) return "";
        return "Bodh settled '" + q + "' -> " + a;
    }

    /** the factual essence of an answer: first sentence(s), length-capped. Pure + static for testing. */
    static String essence(String answer) {
        if (answer == null) return "";
        String a = answer.strip().replaceAll("\\s+", " ");
        int dot = a.indexOf(". ");
        if (dot > 0 && dot < 160) a = a.substring(0, dot + 1);
        if (a.length() > 200) a = a.substring(0, 200) + " …";
        return a;
    }
}
