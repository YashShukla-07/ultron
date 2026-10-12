import java.util.List;
import java.util.Map;

public class AskTool implements Tool {

    private final Ai ai;
    private final AiRouter router;             // for Nirnay's model-backed triage check (may be null in tests)
    private final Conversation conversation;   // recent dialogue, for continuity (may be null)
    private final Bodh bodh;             // multi-model deliberation for hard questions (may be null)
    private final Knowledge knowledge;         // Vyom's gathered world-knowledge base, for grounding (may be null)
    private final Registry registry;           // for web.search - grounds even the fast answer (may be null)
    private final Ahamkara ahamkara;           // metacognition: grades each answer's confidence, files gaps to learn (may be null)
    private final Pratibha pratibha;           // intuition/reflex: instant recall of settled answers, no model call (may be null)
    private final Atma atma;                   // soul/identity: grounds answers about who Vyom is (may be null)
    private final Smriti smriti;               // episodic memory: grounds answers about what has happened before (may be null)
    private final Prerna prerna;               // reward/drive: his OWN inner state (self-mood) colours the voice (may be null)
    private final Antara antara;               // theory of mind: what YASH knows, so answer depth tracks him (may be null)
    private final Samiksha samiksha;           // cross-examination: a different model judges a confident answer (may be null)
    private final Antahkarana antahkarana;     // inner life: prior thinking Vyom did on this while idle (may be null)
    private final Timeline timeline;           // life-timeline that Hetu reads to trace a causal lead-up (may be null)

    public AskTool(AiRouter router) { this(router, null, null, null, null); }

    /**
     * The real constructor: the externals it needs (recent {@code conversation}, the tool {@code registry} for web
     * grounding, and the {@code timeline} Hetu traces a lead-up from) plus {@link Buddhi} - the mind - which AskTool
     * reads its faculties from (bodh, knowledge, ahamkara, pratibha, atma, smriti, antara). Passing the whole mind
     * (instead of a long list of organs) means a new faculty wires in for free. All fields stay null-safe, so a
     * bare {@code AskTool(router)} still works for tests.
     */
    public AskTool(AiRouter router, Conversation conversation, Registry registry, Buddhi buddhi, Timeline timeline) {
        this.ai = new Ai(router);
        this.router = router;
        this.conversation = conversation;
        this.registry = registry;
        this.timeline  = timeline;
        this.bodh      = buddhi == null ? null : buddhi.bodh;
        this.knowledge = buddhi == null ? null : buddhi.knowledge;
        this.ahamkara  = buddhi == null ? null : buddhi.ahamkara;
        this.pratibha  = buddhi == null ? null : buddhi.pratibha;
        this.atma      = buddhi == null ? null : buddhi.atma;
        this.smriti    = buddhi == null ? null : buddhi.smriti;
        this.prerna    = buddhi == null ? null : buddhi.prerna;
        this.antara    = buddhi == null ? null : buddhi.antara;
        this.samiksha  = buddhi == null ? null : buddhi.samiksha;
        this.antahkarana = buddhi == null ? null : buddhi.antahkarana;
    }

    public String name() { return "ask"; }

    public String description() {
        return "Answer a question or explain something using reasoning. Use for questions, explanations, summaries.";
    }

    public List<String> argNames() { return List.of("question"); }

    public Risk risk() { return Risk.SAFE; }

    public ToolResult run(Map<String, Object> args) {
        Object question = args.get("question");
        if (question == null) return ToolResult.fail("missing arg: question");
        // A plan step that PRESENTS earlier results (WorkflowEngine marks it with its unfilled wording) is re-framed
        // around the user's own message, so the model DELIVERS the result ("tell me a joke" → tells the joke) instead
        // of reacting to the pasted data as if the user had said it (live: "Nice one, sir — …" to a fetched joke).
        final Object stepTemplate = args.get(WorkflowEngine.TEMPLATE_ARG);
        final String filledQuestion = question.toString();
        if (stepTemplate != null) question = presentingQuestion(filledQuestion, VyomEngine.turnGoal());
        // A presenting step's question is one-off fetched data, not a question worth remembering: it is never answered
        // from, nor stored in, the reflex memory (it used to bank lines like "tell the user the joke http 200 …").
        final boolean reflexable = stepTemplate == null;

        // Pratibha (प्रतिभा - intuition): the reflex, before any thinking. If Vyom has already settled this exact
        // question with full confidence, answer instantly from memory - no model call, no debate. Cautious by
        // design (stable, high-confidence, self-contained questions only), so the fast lane never fires a stale
        // fact; anything time-sensitive or unfamiliar falls straight through to the real answer path below.
        if (pratibha != null && reflexable && !SpeakStream.cancelled()) {
            String reflex = pratibha.recall(question.toString());
            if (reflex != null && !reflex.isBlank()) {
                reflex = Atma.honest(question.toString(), reflex);   // FIX C: a settled reflex can never claim to be human
                var sink = SpeakStream.current();
                if (sink != null) sink.accept(reflex);
                return ToolResult.ok(reflex);
            }
        }

        // NOTE: the self-state reflex ("what are you doing / how sure are you?") is handled upstream as a built-in in
        // VyomEngine.runInner (Phase 7), model-free, so it never reaches the planner/AskTool — see Antahkarana.report().

        // recent dialogue so answers always understand the flow ("it", "that", "the last one"):
        // the FULL rolling memory of the last 20 turns, so Vyom keeps continuity across the chat.
        String flow = conversation != null ? conversation.flowContext() : "";

        // When this ask is the synthesis step of a web lookup, the question already carries freshly
        // fetched DATA (search results / page text). The model must ground in THAT - not fall back to
        // its own (possibly stale) training. This is the fix for "who is president -> Joe Biden": the
        // fetched data said otherwise, but the model trusted its prior. Grounded answers get a hard
        // "use only this data" preamble; ordinary chat keeps the normal voice.
        // The date anchor is essential: the model has NO idea what year it is (Vyom's personality even
        // says so), so "current president" collapses to its ~training-era prior - it answered "Joe Biden"
        // even when the fetched data plainly said "Donald Trump (2025-present) (incumbent)". Telling it
        // today's date + that 'present/incumbent/most-recent-date' wins gives it the anchor to TRUST the
        // data over its memory for time-sensitive facts.
        boolean grounded = looksGrounded(question.toString());
        // LITE PATH: genuine small talk (a greeting, thanks, "kya chal raha hai") is answered by the local
        // voice model in ONE call - no model re-triage, no web grounding, no cross-check. Those passes exist
        // to make HARD, checkable answers trustworthy; on chit-chat they only add latency and burn cloud
        // quota. Narrow by design (FastRouter.isCasualChat excludes anything with a lookup cue), so a real
        // question still gets the full grounded pipeline.
        boolean casual = !grounded && FastRouter.isCasualChat(question.toString());

        // Mood (words + heard tone) is read once up front so the Phase-3 triage EVC seam and Chetana share one
        // read; it is Vivek/Nirnay-independent, so computing it here changes nothing downstream.
        Manas.Mood turnMood = Karna.blend(Manas.read(question.toString()), Karna.recent());

        // Vivek (discernment layer): the CHEAP GIST pass — decide the cognition tier BEFORE answering, then route.
        // The three tiers, ascending: BODH (basic, the fast single-model path below) < UUCH BODH (higher, a light
        // debate) < PARAM BODH (supreme, the deep debate). SIMPLE stays on the fast path; MEDIUM -> uuchBodh; HARD
        // -> paramBodh. Skipped for a web-grounded synthesis step (must answer strictly from the fetched data).
        // P9 (fast gist then recurrent refinement): this cheap, deterministic pass ALWAYS runs; recurrence/debate
        // is spent only on the ambiguous cases the gist can't confidently place (Nirnay, below).
        // A plan step that only PRESENTS a plugin's fetched result ("Tell the user the joke: ${1}" → the question now
        // carries "HTTP 200\n{json}") is the same situation as a grounded synthesis step: answer from the data, no
        // debate. Without this the keyword gist read the raw payload as HARD and a joke went to the debate panel.
        // Judge difficulty from the INTENT: a plan step that presents earlier results (WorkflowEngine marks it) takes the
        // difficulty of the user's own message — "tell me a joke" stays simple, "explain this code in detail" stays
        // deep — never of the raw JSON / HTTP status pasted into it. Direct questions are classified as before.
        String intent = intentOf(filledQuestion, stepTemplate, VyomEngine.turnGoal());
        // Defense-in-depth for callers that bypass the engine: a plugin's raw HTTP payload is still recognised.
        boolean renderStep = !grounded && stepTemplate == null && hasPluginPayload(question.toString());
        Vivek.Level level = (grounded || renderStep) ? Vivek.Level.SIMPLE : Vivek.effective(intent);
        Vivek.Level gist  = level;   // the cheap gist verdict, before any model-checked re-triage

        // Nirnay: have a MODEL second-opinion the keyword triage before anything downstream inherits it. Vivek and
        // Grounding are word lists - fast and usually right, but they fail FALSE-SIMPLE: a hard question phrased
        // plainly hits no cue, is graded SIMPLE, and is then locked out of the debate, the depth rubric AND the web
        // grounding all at once. Nirnay can only ever RAISE the verdict, so the worst case is a little extra
        // thinking; it can never make an answer shallower. Skipped when the user pinned effort to QUICK (that's an
        // explicit "stay snappy" instruction and it outranks the router), for a grounded synthesis step, and for
        // anything too short to be worth the round-trip. Cached, and a no-op offline or on any failure.
        //
        // PHASE 3 — TRIAGE AS HIERARCHY (BRAIN-ROADMAP §D Phase 3): the escalation from the fast gist to this
        // re-triage is now an EXPLICIT, TRACEABLE decision (Nirnay.decide) driven by AMBIGUITY, never a keyword
        // (P9; Part 11 ACC conflict→control). The decision carries its reason + the EVC of the re-check (the
        // Phase-5 Bhaav seam, recorded but not yet gating) onto this turn's LAP line via Lap.triage, so a
        // plainly-worded hard question shows WHY it escalated while a greeting stays fast-tier (the casual branch
        // above skips this whole block). The re-check itself (Nirnay.check) is unchanged: upgrade-only, cached,
        // fail-safe offline.
        boolean forceFresh = false;
        if (!grounded && !renderStep && !casual && Vivek.effort() != Vivek.Effort.QUICK) {
            long tTriage = TurnLap.mark();   // A0: the triage stage (Nirnay's model re-check)
            boolean kwFresh = Grounding.needsFresh(intent);
            Nirnay.Escalation esc = Nirnay.decide(intent, gist, kwFresh,
                    Dhyaan.salience(intent, turnMood, gist));
            Nirnay.Read nr = Nirnay.check(intent, level, kwFresh, router);
            level = nr.level();
            forceFresh = nr.fresh();
            Lap.triage(Nirnay.traceLine(gist, level, esc));
            TurnLap.add("triage", tTriage);
        }

        // PHASE 5 — NEUROMODULATION (BRAIN-ROADMAP §D Phase 5; Part 02 §3 / §C.3). Fold this turn's SOURCE
        // observations into the one global Bhaav bus, then let the gain RETUNE the effort tier (one seam,
        // neuromodulate, shared with the integration test). Every read is cheap + in-memory; with no urgency, no
        // low battery, no resource pressure and NO genuine reward context the bus stays NEUTRAL and the tier is
        // unchanged (BRAIN-AUDIT #1: neutral momentum used to be read as half-strength "calm" every turn).
        if (!grounded && !renderStep && !casual) {
            String battery = null; boolean pressure = false;
            try {
                // BRAIN-AUDIT #8 — the NE battery source is an AGED read (§B.1), not the bare un-aged Jagat.now():
                // Jagat.battery(false) hands back a Fresh re-sampled past its horizon, so NE can never be driven by a
                // stale battery value presented as "now". A no-reading datum simply leaves NE unmoved.
                Fresh<String> bat = Jagat.I.battery(false);
                battery = bat.present() ? bat.value() : null;
                pressure = FastRouter.underPressure();
            } catch (Exception ignored) { /* a source hiccup must never change the answer path */ }
            Vivek.Level tuned = neuromodulate(Bhaav.I, turnMood, prerna, gist, level, battery, pressure);
            if (tuned != level) System.out.println("BHAAV tier " + level + "→" + tuned
                    + " (ne=" + fmt2(Bhaav.I.ne()) + " sht=" + fmt2(Bhaav.I.sht()) + ")");
            level = tuned;
        }
        // Surface the per-turn gain state on THIS turn's LAP line (set before ai.ask, which creates + emits the Lap).
        Lap.bhaav(Bhaav.I.trace());

        // Chetana (global workspace): make this the shared "now" - the goal, how it feels, how hard it is - so
        // every faculty acts with awareness of the whole turn, not just its own narrow input. Dhyaan weighs how
        // much it matters, into the same shared focus.
        Chetana.I.attend(question.toString(), turnMood, level);
        Chetana.I.weigh(Dhyaan.salience(question.toString(), turnMood, level));

        // PHASE 7 — INTEGRATION (BRAIN-ROADMAP §D Phase 7; Part 18/19/23, P10). A live user turn is TASK-execution:
        // engage the mode switch (the arbiter flips INTERNAL→TASK the instant a request arrives — "idle→active flips
        // internal→task"; anticorrelation: the default/internal mode stands down while a task is live, Part 18). Then
        // consider the focus for IGNITION: a routine turn stays LOCAL (sub-threshold salience, NO global broadcast —
        // common-path parity), a salient one ignites as the single coherent global winner (Part 23). Both are cheap,
        // in-memory reads; nothing on the warm path depends on the result, so answers are byte-identical. The mode
        // transition + ignition ride THIS turn's LAP line (set before ai.ask, which creates + emits the Lap).
        try {
            Dwar.I.arbitrate(true, false);
            Chetana.I.igniteNow();
            // Phase 11 (self-diagnosis & active self-repair, Part 11/ACC): read the live health signals, and if a
            // faculty is malfunctioning (a thrashing mode, a spike of internal faults) NOTICE it and correct it
            // (reset the arbiter / raise caution) instead of silently degrading. Silent on a healthy turn (the answer
            // path is unchanged); a repair rides this turn's LAP and is acknowledged honestly by the self-model.
            Chikitsa.Diagnosis dx = Chikitsa.I.selfCheckLive(System.currentTimeMillis());
            Lap.mind("mode=" + Dwar.I.modeTrace() + " ign=" + Chetana.I.ignitionTrace()
                   + (dx.degraded ? " selfcheck=" + dx.action + "(" + dx.issue + ")" : ""));
        } catch (Exception ignored) { /* integration state is observability — it never changes the answer path */ }

        // Dwar (द्वार — the thalamic relay + gate): the ONE place context reaches a turn. The faculties that used to
        // hard-inject here — Atma, Smriti(episodic), Hetu, Prerna, Chetana.arc, Antara, Jagat, Sankalp, Sambandh,
        // Antahkarana — now PUBLISH aged contributions to the gate (see Enrich), and the answer path reads only what
        // the gate ADMITS (default-closed, P4; freshness in one place, P2/Part 05; firing discipline, Phase 2 — the
        // priority field salience×relevance sorts, thresholds and budgets, so a loud-but-irrelevant item is
        // SUPPRESSED, Part 19). The gate is cheap + in-memory and calls the expensive contribute() only for a
        // contribution that clears it, so the warm-path latency envelope holds.
        //
        // BRAIN-AUDIT #7 — the gate is computed HERE, BEFORE the Bodh debate, so a MEDIUM/HARD (debate) turn receives
        // the SAME gated faculty context (episodic memory, identity, causal lead-up, situational Jagat, …) and emits
        // the SAME faculty-trace as a SIMPLE turn. Previously the debate returned before Dwar.admit, so every
        // non-SIMPLE answer was blind to that context and left no trace (the gate covered SIMPLE turns only).
        long tGate = TurnLap.mark();   // A0: the gate stage (Dwar.admit + the faculty contributions it calls)
        Dwar.TurnContext tc = new Dwar.TurnContext(
                question.toString(), grounded, casual, level, turnMood,
                Chetana.I.now() != null ? Chetana.I.now().salience : 0.0);
        Dwar.Admit admit = Dwar.I.admit(
                tc, Enrich.standard(timeline, smriti, antara, antahkarana, prerna, atma),
                Dwar.ADMIT_BUDGET, Dwar.ADMIT_THRESHOLD);
        TurnLap.add("gate", tGate);
        // Faculty-trace (§B.2): per turn, for each faculty {fired?, relevance, datum age, source, admitted/
        // suppressed}. Handed to the per-turn Lap so it rides THIS turn's LAP line — the instrument Phase 2+ are
        // judged by. Set before ai.ask / the debate (the Lap is created inside ask); a thread-local seam keeps it nil.
        Lap.trace(admit.trace);

        if (bodh != null && level != Vivek.Level.SIMPLE && !SpeakStream.cancelled()) {
            // BRAIN-AUDIT #7: the debate reasons over the gated context too — the admitted faculty context is
            // prepended to the conversation flow it receives (the same context the single-model path gets below),
            // so episodic/identity/causal/situational context reaches the deepest answers, not just the shallow ones.
            String debateFlow = admit.context.isBlank() ? flow : admit.context + flow;
            long tDebate = TurnLap.mark();   // A0: the debate stage (Bodh, incl. the local fallback debate)
            String verdict = (level == Vivek.Level.HARD)
                    ? bodh.paramBodh(question.toString(), debateFlow)
                    : bodh.uuchBodh(question.toString(), debateFlow);
            // OFFLINE: debate across LOCAL models. ONLINE (the cloud is the brain): a dead/rate-limited cloud panel must
            // NOT pull the local 7B + 30B into RAM (live repro: a "tell me a joke" turn on AUTO loaded 11 GB and took
            // 131 s) — fall through to the single-model answer below, which tries the remaining cloud providers and
            // only then the light local fallback it already has. VYOM_ONLINE_LOCAL_DEBATE=1 restores the old fallback.
            if ((verdict == null || verdict.isBlank()) && !SpeakStream.cancelled() && localDebateAllowed(Powertrain.cloudPrimaryNow()))
                verdict = bodh.localBodh(question.toString(), debateFlow);
            TurnLap.add("debate", tDebate);
            if (verdict != null && !AnswerQuality.languageOk(question.toString(), verdict)) {   // never ship a wrong-language verdict
                Fault.note("language", "the debate's verdict was in the wrong language/script — answering on the single-model path");
                verdict = null;
            }
            if (verdict != null && !verdict.isBlank() && !SpeakStream.cancelled()) {
                var sink = SpeakStream.current();
                if (sink != null) sink.accept(verdict.strip());
                if (ahamkara != null) ahamkara.noteAnswer(question.toString(), verdict);   // self-assess even the debated answer
                if (pratibha != null && reflexable) pratibha.learn(question.toString(), verdict);   // remember a confident, stable answer as a reflex
                noticeCharacter(question.toString(), verdict);                             // catch a value lived out in this answer
                Chetana.I.reachedConfidence(Ahamkara.assess(verdict));                     // close the loop: how sure the mind ended up
                // BRAIN-AUDIT #7: the debate path returns here WITHOUT going through Ai.ask, so it must emit its OWN
                // LAP line — otherwise a MEDIUM/HARD turn leaves no faculty-trace (the §B.2 instrument) AND the
                // thread-local trace/triage/bhaav/mind tokens leak, stale, onto the next turn's lap (audit §7). One
                // println; consumes the thread-locals exactly like Ai.ask's emit.
                Lap debateLap = new Lap(FastRouter.complexity(question.toString()));
                debateLap.won("debate:" + (level == Vivek.Level.HARD ? "param" : "uuch"), "-");
                debateLap.emit(true);
                return ToolResult.ok(Atma.honest(question.toString(),
                        withUncertainty(question.toString(), verdict.strip(), grounded)));
            }
        }

        // Evidence gathered for a non-grounded answer - refined knowledge (Gyan/Manthan) + live web when the
        // question needs it - kept as locals so Ahamkara can tell whether a confident answer actually had any
        // backing (evidence-aware calibration: confident-but-unbacked is not the same as confident-and-grounded).
        long tGround = TurnLap.mark();   // A0: the ground stage (refined knowledge + live web)
        String kFacts  = (!grounded && knowledge != null) ? knowledge.forPrompt(question.toString(), 6) : "";
        String webData = (!grounded && !casual) ? Grounding.web(registry, question.toString(), forceFresh) : "";
        boolean backed = !kFacts.isBlank() || !webData.isBlank();
        // Graceful degradation (BRAIN-ROADMAP §D Phase 6; Part 16 §110/§117): when the gathered knowledge gives
        // only THIN support AND there is no live web backing, tell the model to stay GENERAL rather than fabricate
        // a confident specific. degradeDirective() returns "" unless support is genuinely thin, so this is empty
        // (parity) when support is rich/absent or the web already backs the answer.
        String kDegrade = (!grounded && webData.isBlank() && knowledge != null)
                        ? knowledge.degradeDirective(question.toString()) : "";
        TurnLap.add("ground", tGround);

        String today = java.time.LocalDate.now().toString();   // e.g. 2026-08-31
        // Depth calibration: make the answer match (or exceed) the question's level. Uses the TRUE question
        // level even when grounded (grounding forces `level` to SIMPLE to skip the debate, but a grounded factual
        // question can still be a deep one that deserves a complete answer).
        Vivek.Level depth = grounded ? Vivek.effective(question.toString()) : level;
        String prompt;
        if (PromptCache.enabled()) {
            // A1 — PREFIX-STABLE (SPEED-AND-MULTIMODAL-ROADMAP A1): the persona CORE + this path's preamble form ONE
            // byte-identical block at the FRONT (only the date varies, daily), registered for provider caching and
            // reused from Ollama's KV cache; everything that varies per turn — the mood, the depth rubric, the gated
            // faculty context, the evidence, the conversation, the question — follows it. Same sections as before;
            // only their order changes (the reorder was A/B'd: docs/latency-baseline.md § A1). A casual turn carries
            // just the last few exchanges (casualFlowTurns), so its volatile tail stays small enough that the whole
            // prompt FITS the local window — the pre-A1 casual prompt (~5k tokens) was silently truncated by Ollama
            // to its last ~1k tokens, dropping the persona and making every turn's prefix different.
            // ...and its gated context is capped to casualContextChars, keeping the HEAD (Dwar orders admitted
            // fragments by priority) — a 25 KB self-context once pushed a "how are you" past the window, where Ollama
            // keeps only the prompt's TAIL and the turn timed out.
            String turnFlow = (casual && conversation != null) ? conversation.recentFlow(casualFlowTurns()) : flow;
            String turnContext = casual ? headOf(admit.context, casualContextChars()) : admit.context;
            String tail = depthRubric(depth) + turnContext
                    + (grounded ? turnFlow + "\n\n" + question
                                : kFacts + webData + kDegrade + turnFlow + "\n\nQuestion: " + question);
            prompt = Personality.voiceStable(question.toString(), grounded ? groundedPreamble(today) : answerPreamble(today), tail);
        } else {
            // Pre-A1 order (VYOM_PROMPT_CACHE=0): CORE, mood, depth rubric, gated context, preamble, evidence, flow.
            String task = grounded
                ? groundedPreamble(today) + flow + "\n\n" + question
                : answerPreamble(today)
                  + kFacts        // refined knowledge (Gyan/Manthan), gathered above
                  + webData       // + live web when the question needs it, gathered above
                  + kDegrade      // specific→general degradation directive when support is thin (Phase 6)
                  + flow
                  + "\n\nQuestion: " + question;
            // The admitted gated context (computed once above, before the debate — BRAIN-AUDIT #7) prefixes the task
            // for the single-model answer path, exactly as it is prepended to the debate's flow above. One gate per turn.
            task = admit.context + task;
            task = depthRubric(depth) + task;
            prompt = Personality.voice(question.toString(), task);
        }
        long tAnswer = TurnLap.mark();   // A0: the answer stage (the one streamed model call)
        // A4: on a SELF turn the live stream is identity-guarded too (Atma.honestStream: closed clauses only, a
        // human-claim never reaches the screen/voice); on every other turn this is the very same sink.
        java.util.function.Consumer<String> live = Atma.honestStream(question.toString(), SpeakStream.current());
        String answer = ai.ask(prompt, question.toString(), live);
        if (!SpeakStream.cancelled()) Atma.flushStream(live);   // release the guarded stream's held-back last clause
        TurnLap.add("answer", tAnswer);

        if (SpeakStream.cancelled()) {
            if (answer == null || answer.isBlank()) return ToolResult.fail("stopped");
            return ToolResult.ok(Atma.honest(question.toString(), answer.strip()));
        }
        if (answer == null || answer.isBlank()) return ToolResult.fail("no answer");
        // Language gate at the SOURCE: a model that answered in the wrong language/script (e.g. "Hindi: क्या आप हाँ?"
        // to an English greeting) gets ONE retry with an explicit instruction; the retry replaces the streamed text.
        if (!AnswerQuality.languageOk(question.toString(), answer) && !SpeakStream.cancelled()) {
            Fault.note("language", "the model answered in the wrong language/script — retried once with an explicit instruction");
            String retry = ai.ask(prompt + "\n\n" + AnswerQuality.languageDirective(), question.toString(), live);
            if (retry != null && !retry.isBlank() && AnswerQuality.languageOk(question.toString(), retry)) answer = retry;
        }

        // U3 - synchronous metacognition (Reflexion): if the fast answer came out UNSURE, don't just file a gap
        // for LATER - reconsider NOW via a light Bodh debate (grounded + cross-checked) and take the better one.
        // "I wasn't sure, let me think harder," in the moment. Guarded to the non-streaming path (no live sink)
        // so the GUI's already-streamed reply is never double-spoken; a streaming revise-in-place is a follow-up.
        if (!grounded && !casual && bodh != null && level == Vivek.Level.SIMPLE
                && SpeakStream.current() == null && !SpeakStream.cancelled()
                && Ahamkara.assess(answer) == Ahamkara.Confidence.LOW) {
            long tDebate = TurnLap.mark();
            String reconsidered = bodh.uuchBodh(question.toString(), flow);
            TurnLap.add("debate", tDebate);
            if (reconsidered != null && !reconsidered.isBlank()) answer = reconsidered;
        }

        // A confident, checkable, factual answer gets a second opinion - but HOW depends on whether it had any
        // external backing, because that determines which "fundamental" failure is in play:
        //
        //  * UNBACKED (answered purely from model memory, no web/knowledge behind it) -> the danger is a SHARED
        //    BLIND SPOT: model-vs-model checking can't catch an error the two models make the SAME way, and a
        //    confident hallucination is exactly that. The only escape is a source OUTSIDE their shared training,
        //    so verify against the LIVE WEB and reconcile - correct to the web-backed fact on a conflict, leave it
        //    if the web can't settle it. This is the strongest honest mitigation for the "you can't self-detect a
        //    confident hallucination" limit: don't ask the models, ask the world.
        //  * BACKED (already grounded in web/knowledge evidence) -> a different-family model cross-check is enough;
        //    the evidence already broke the parametric blind spot.
        //
        // Both are gated to a real, confident, checkable question (never chatter) and run on the live streaming path
        // too (the app renders the RETURNED text as authoritative). Live-test note: on a correction the spoken
        // preview can differ from the final text.
        // Under heavy rate-limiting, the second-opinion cross-check (potentially a forced web lookup + a judge
        // call) yields its quota to the live answer - it's a quality luxury, and the answer is already in hand.
        // Self-restoring: the moment the 429 burst passes, full verification resumes.
        // PHASE 5 — EVC GATE (BRAIN-ROADMAP §D Phase 5 scope item 3; P13 "spend control where it pays"). The
        // confident-answer cross-check is EXPENSIVE (a forced web lookup + a judge call), so it now gates on the
        // Expected Value of Control = stakes (Dhyaan salience) × DOUBT (1 − Ahamkara evidence-aware confidence).
        // A genuinely TRIVIAL turn (low salience, no real doubt) is SKIPPED — the latency win — while a
        // substantial or doubtful one still RUNS (no quality regression: a confident-but-UNBACKED claim scores as
        // MEDIUM, so it clears the bar on any non-trivial turn). The spend bar is Bhaav/ACh-tuned (novelty lowers
        // it → check more); at neutral it is Dhyaan.SPEND_THRESHOLD. Only reached on an already-HIGH-confidence,
        // checkable, non-casual answer — exactly the Phase-2 condition, now spent where it pays.
        boolean highCheckable = !grounded && !casual && samiksha != null && !SpeakStream.cancelled()
                && !FastRouter.underPressure()
                && Ahamkara.assess(answer) == Ahamkara.Confidence.HIGH && worthChecking(question.toString());
        boolean confidentCheckable = highCheckable;
        if (highCheckable) {
            double stakes = Dhyaan.salience(question.toString(), turnMood, level);
            double conf   = Ahamkara.score(answer, backed);
            double thr    = Dhyaan.spendThreshold();
            double evc    = Dhyaan.expectedValueOfControl(stakes, conf);
            confidentCheckable = Dhyaan.worthSpending(stakes, conf, thr);
            System.out.println("EVC samiksha=" + (confidentCheckable ? "ran" : "skipped(EVC)")
                    + " evc=" + fmt2(evc) + (confidentCheckable ? ">=" : "<") + "thr=" + fmt2(thr)
                    + " stakes=" + fmt2(stakes) + " conf=" + fmt2(conf) + " ach=" + fmt2(Bhaav.I.ach()));
        }
        long tVerify = TurnLap.mark();   // A0: the verify stage (Samiksha, incl. its forced web lookup)
        if (confidentCheckable && !backed && registry != null) {
            String web = Grounding.web(registry, question.toString(), true);   // FORCE a lookup even w/o a fresh cue
            if (web != null && !web.isBlank()) {
                Samiksha.Check chk = samiksha.faithful("Question: " + question + "\n" + web, answer);
                if (chk.verdict == Samiksha.Verdict.DISAGREE && !chk.correction.isBlank()) answer = chk.correction;
            } else {
                // web unreachable/silent -> fall back to the model cross-check (better than no check at all)
                Samiksha.Check chk = samiksha.verify(question.toString(), answer);
                if (chk.verdict == Samiksha.Verdict.DISAGREE && !chk.correction.isBlank()) answer = chk.correction;
            }
        } else if (confidentCheckable) {
            Samiksha.Check chk = samiksha.verify(question.toString(), answer);
            if (chk.verdict == Samiksha.Verdict.DISAGREE) {
                answer = chk.correction.isBlank()
                    ? answer + "\n\n(On a second check I'm not fully certain of this — worth verifying.)"
                    : chk.correction;
            }
        }

        // Grounded check (faithful + complete): a web-synthesis answer must FOLLOW FROM the fetched data (not
        // misread a table or invent a figure) AND actually COVER every part of the question the data can answer -
        // this is where depth is ENFORCED for grounded answers, not just encouraged. The world-fact check above is
        // wrong here (the data is fresher than any model's memory), so a second model reads the SAME data and, on a
        // mismatch, returns an answer that is both faithful and complete. Ground truth is in hand -> the safest
        // verification there is. On DISAGREE we swap in the corrected answer (never nag), only for a substantial one.
        boolean groundedCheck = grounded && samiksha != null && !SpeakStream.cancelled() && answer.strip().length() >= 40;
        if (groundedCheck) {
            Samiksha.Check chk = samiksha.faithful(question.toString(), answer);
            if (chk.verdict == Samiksha.Verdict.DISAGREE && !chk.correction.isBlank())
                answer = chk.correction;
        }
        if (confidentCheckable || groundedCheck) TurnLap.add("verify", tVerify);   // only when a check actually ran

        // Ahamkara watches Vyom's own answer: grade the confidence, and if he hedged/was unsure, file this
        // question as a gap for Gyan to research - so he learns exactly where he was weak. Skipped for a
        // web-grounded synthesis step (the "question" there is a data blob, not a researchable question).
        if (ahamkara != null && !grounded) ahamkara.noteAnswer(question.toString(), answer);
        if (pratibha != null && !grounded && reflexable) pratibha.learn(question.toString(), answer);   // settle it as a reflex if confident + stable
        // BACKGROUND QUALITY FLYWHEEL: the live (streaming) path never blocks to re-think, so a weak answer would
        // otherwise never improve. When THIS answer came out less-than-confident on a STABLE, cacheable question,
        // quietly churn a stronger cross-model answer (Bodh's light debate) in the BACKGROUND and settle it as a
        // reflex - so the NEXT time this is asked, Pratibha serves the better answer instantly, at zero latency.
        // Never touches the answer already shown; fires only where it can help (skips grounded/casual/already-
        // confident/volatile), so it can't waste quota on chit-chat or a fast fact that was already solid.
        if (!grounded && !casual && reflexable && SpeakStream.current() != null && !SpeakStream.cancelled())
            refineInBackground(question.toString(), answer, flow);
        // EVERY answer feeds the field pool - a simple lookup AND a web-grounded synthesis alike - so what you
        // ask and what Vyom searches both grow his knowledge. Knowledge.learn gates it (durable + confident only).
        if (knowledge != null && reflexable) knowledge.learn(question.toString(), answer);
        noticeCharacter(question.toString(), answer);   // catch a value lived out in this answer (honesty / steadiness)
        Chetana.I.reachedConfidence(Ahamkara.assess(answer));   // close the loop into the shared workspace
        String finalAnswer = withUncertainty(question.toString(), answer.strip(), grounded, backed);
        if (grounded) finalAnswer = withSources(finalAnswer, question.toString());   // Praman: cite the web sources
        // FIX C — identity guard: the authoritative returned text can never claim to be a real person on a SELF
        // question, whatever the model emitted. A no-op on every other turn and on a normal identity answer.
        finalAnswer = Atma.honest(question.toString(), finalAnswer);
        return ToolResult.ok(finalAnswer);
    }

    /**
     * Background quality flywheel (the "answer fast now, get smarter for next time" loop). The turn already
     * returned the fast answer; this spends 3-4s of BACKGROUND churning to bank a better one for next time.
     * Gated so it never wastes work: only when the fast answer wasn't already confident (nothing to improve if
     * it was), only on a STABLE / cacheable question (a volatile "latest X" is never cached anyway), and only if
     * there's no settled reflex yet. Bodh's light debate cross-examines several strong models; Pratibha.learn
     * then banks the result ONLY if it comes back HIGH-confidence + stable, so a shaky refinement is discarded,
     * never cached. Fully async + daemon: it can't slow the current turn and dies with the process.
     */
    private void refineInBackground(String question, String answer, String flow) {
        if (bodh == null || pratibha == null || question == null) return;
        if (FastRouter.underPressure()) return;                            // cloud quota scarce -> don't spend it on a next-time polish
        if (Ahamkara.assess(answer) == Ahamkara.Confidence.HIGH) return;   // already solid -> already cached above
        if (!Pratibha.stable(question)) return;                            // volatile / too short|long -> not worth it
        if (pratibha.recall(question) != null) return;                     // a settled reflex already exists -> don't re-spend
        Thread t = new Thread(() -> {
            try {
                if (SpeakStream.cancelled()) return;
                String better = bodh.uuchBodh(question, flow);             // churn several strong models, cross-examined
                if (better == null || better.isBlank() || SpeakStream.cancelled()) return;
                pratibha.learn(question, better);                          // banks it ONLY if HIGH-confidence + stable
                if (knowledge != null) knowledge.learn(question, better);  // and feed the knowledge pool
            } catch (Exception e) { Fault.note("refine", e); }             // background polish failed - record, don't vanish
        }, "vyom-refine");
        t.setDaemon(true);
        t.start();
    }

    /** Evidence (Praman): when the answer was synthesised from live web data, attach a compact citation of the
     *  real sources that data came from, so a fact carries its provenance. A no-op when there are no web sources. */
    private static String withSources(String answer, String groundedData) {
        String cite = Praman.cite(groundedData, 3);
        return cite.isEmpty() ? answer : answer + cite;
    }

    /**
     * Notice a value Vyom just LIVED OUT, from real signals in this turn, so Atma can come to know his character
     * from what he actually does: an honestly-hedged answer (he owned up rather than guessing) is honesty; a
     * confident answer while the user was stressed (Manas) is steadiness. Atma only folds a trait into his soul
     * once it's a genuine recurring pattern, so this never becomes self-flattery.
     */
    private void noticeCharacter(String question, String answer) {
        if (atma == null || answer == null) return;
        Ahamkara.Confidence c = Ahamkara.assess(answer);
        if (c == Ahamkara.Confidence.LOW) atma.observe(Atma.Trait.HONESTY);
        else if (c == Ahamkara.Confidence.HIGH && Manas.overrides(Manas.read(question))) atma.observe(Atma.Trait.STEADINESS);
    }

    /** The grounded (web-synthesis) answer preamble — stable per day. Part of the cacheable prefix (A1). */
    static String groundedPreamble(String today) {
        return "Today's date is " + today + ". Treat this as the present moment - do NOT rely on any date "
             + "you remember from training. The request below includes DATA just fetched live from the web "
             + "for the user. That data is MORE CURRENT than your own training, so treat it as the source of "
             + "truth: answer using ONLY the facts in it, and do NOT override or 'correct' it with your prior "
             + "knowledge. For a 'current/latest/now/who is' question, the entry the data marks as 'present', "
             + "'incumbent', or carrying the MOST RECENT date IS the answer - even if it differs from what you "
             + "recall. Write a direct, concise answer in your own words - NEVER paste, list, or repeat the "
             + "search results, page titles, or URLs back to the user; they are your source, not your reply. "
             + "State the answer as plain fact - do NOT refer to 'the data', 'the table provided', 'the "
             + "results', or 'the page' in your reply; the user never saw those. "
             + "If the data is only a list of links or website names WITHOUT the actual answer, or doesn't "
             + "contain what was asked, say plainly that you couldn't find it and offer to look again - never "
             + "guess, never fall back to a remembered value, and never dump the raw results. "
             + "If this request is a short follow-up, read it in light of the recent conversation and answer the "
             + "SPECIFIC thing it refers to (after discussing ISRO, 'mars mission' means ISRO's Mars mission), "
             + "not a generic survey.";
    }

    /** The general answer preamble — stable per day. Part of the cacheable prefix (A1). */
    static String answerPreamble(String today) {
        return "Today's date is " + today + " - treat this as the present moment; do NOT assume an earlier year "
             + "from your training. If the honest answer depends on something that CHANGES over time (a current "
             + "office-holder, a price, a version, standings, 'the latest X') and no fresh data is provided below, "
             + "answer with what you know but plainly flag that it may be out of date and offer to look it up - "
             + "never assert a possibly-stale fact as if it were definitely current.\n"
             + "First understand precisely what the user really wants - the intent behind the words, not just "
             + "the literal phrasing. If it is a short or vague follow-up, resolve it against the recent "
             + "conversation and answer the SPECIFIC thing it refers to - e.g. after discussing ISRO, 'about "
             + "mars mission' means ISRO's Mars mission (Mangalyaan), NOT a generic list of every country's Mars "
             + "missions. A generic answer to a specific follow-up is a failure. Then give a direct, complete, well-organised answer in your own voice: "
             + "lead with the answer, add the key supporting detail, cut filler, and be honest about anything "
             + "you are unsure of. Draw on the gathered knowledge below when it helps. "
             + "You are an AGENT with REAL tools on this Mac: you can read, edit, find and list files and "
             + "directories, run shell commands, search and open the web, and see images and the screen. So "
             + "NEVER claim you cannot access his files, folders, screen, or the internet - that is false. If "
             + "fulfilling this needs a tool and no tool result is shown here, don't refuse or say you lack "
             + "access: say you'll do it, and ask only for the specific file or target if it's genuinely unclear.";
    }

    /** A1: how many recent exchanges a CASUAL turn carries (VYOM_CASUAL_FLOW_TURNS, default 12). Roughly what the
     *  model actually saw pre-A1 (the ~1k-token tail Ollama kept); the A/B showed a 6-exchange window was too short
     *  — a "hii" after a "never mind" read as a sign-off ("Goodnight, sir") — while 12 answers it correctly. */
    static int casualFlowTurns() { return Math.max(0, Env.i("VYOM_CASUAL_FLOW_TURNS", 12)); }

    /** A1: max chars of gated faculty context a CASUAL turn carries (VYOM_CASUAL_CONTEXT_CHARS, default 2400 ≈ 550
     *  tokens) — enough for the top-priority fragments (identity, values) without bloating a greeting's tail. */
    static int casualContextChars() { return Math.max(0, Env.i("VYOM_CASUAL_CONTEXT_CHARS", 2400)); }

    /** The first {@code max} chars of {@code s}, cut back to the last line break so no fragment line is split. */
    static String headOf(String s, int max) {
        if (s == null || s.length() <= max) return s == null ? "" : s;
        int cut = s.lastIndexOf('\n', max);
        return s.substring(0, cut > 0 ? cut + 1 : max);
    }

    /** A1 seam (tests, the Powertrain prefix pre-fill): the stable block today's (grounded or general) answer prompt starts with. */
    static String stablePrefix(boolean grounded) {
        String today = java.time.LocalDate.now().toString();
        return Personality.stableBlock(grounded ? groundedPreamble(today) : answerPreamble(today));
    }

    /**
     * Depth calibration - the answer must MEET OR EXCEED the level of the question. A demanding, multi-part or
     * analytical question answered shallowly is a failure even if what it says is correct as far as it goes.
     * Vivek has already graded the question's level; this turns that grade into an explicit instruction so the
     * answer is generated at the right depth from the first token - it works on the live streaming path and
     * costs no extra model call. SIMPLE stays crisp on purpose (a padded greeting is its own kind of failure).
     */
    /** The question a PRESENTING plan step is answered as: the user's own message + the step's filled instruction
     *  (which carries the fetched result), with a plain directive to deliver the result. No turn in progress → the
     *  filled instruction unchanged. */
    static String presentingQuestion(String filled, String turnGoal) {
        if (turnGoal == null || turnGoal.isBlank()) return filled;
        return "The user asked: \"" + turnGoal.strip() + "\"\n"
             + "An earlier step already fetched what this needs. The plan's instruction, with that result:\n"
             + filled.strip() + "\n\n"
             + "Now answer the user's request directly, using that result: deliver it in your own words (asked for a "
             + "joke — tell it; asked a question — answer it). Don't react to it as if the user had said it, and never "
             + "mention steps, data, JSON or HTTP.";
    }

    /** The text whose DIFFICULTY this ask is judged by. A direct question: itself. A plan step that presents earlier
     *  results (the engine supplied its unfilled wording): the user's message of this turn — the step exists only
     *  because of it — else (no turn in progress) that wording with its ${n} slots removed. Never the fetched data. */
    static String intentOf(String question, Object template, String turnGoal) {
        if (template == null) return question;                        // a direct question is judged as itself
        if (turnGoal != null && !turnGoal.isBlank()) return turnGoal;  // a presenting step inherits the user's message
        String t = template.toString().replaceAll("\\$\\{\\d+\\}", " ").replaceAll("\\s+", " ").strip();
        return t.isEmpty() ? question : t;                             // no turn (direct caller): its unfilled wording
    }

    /** Does this ask question carry a plugin's raw HTTP result — "HTTP nnn" immediately followed by a line break
     *  (PluginTool's status line, then the body; a plan substitutes it mid-sentence: "Tell the user the joke: ${1}")?
     *  A user's own question ("HTTP 404 error on my site, why?") has text after the code, so it never matches. */
    static boolean hasPluginPayload(String q) {
        return q != null && java.util.regex.Pattern.compile("\\bHTTP \\d{3}\\r?\\n").matcher(q).find();
    }

    /** May a failed cloud debate fall back to the LOCAL debate (7B proposer + 30B chair)? Always offline; online only
     *  with VYOM_ONLINE_LOCAL_DEBATE=1 (online = cloud only, so by default it falls through to the single-model path). */
    static boolean localDebateAllowed(boolean cloudPrimary) {
        if (!cloudPrimary) return true;
        String v = Env.get("VYOM_ONLINE_LOCAL_DEBATE");
        if (v == null || v.isBlank()) return false;
        v = v.trim().toLowerCase();
        return v.equals("1") || v.equals("true") || v.equals("on") || v.equals("yes");
    }

    private static String depthRubric(Vivek.Level level) {
        if (level == null) return "";
        switch (level) {
            case GOD_TIER: case HARD:
                return "DEPTH: this is a demanding question - answer it COMPLETELY and at full depth. Address "
                     + "every part it asks; give the real reasoning, the specifics, the trade-offs and the "
                     + "caveats, not a surface summary. Do not stop short. A shallow or partial answer to a hard "
                     + "question is a failure.\n";
            case MEDIUM:
                return "DEPTH: this question has real substance - cover every part it asks and give the key "
                     + "reasoning and specifics, not a one-line gloss, while staying focused and free of filler.\n";
            default:
                return "";   // SIMPLE: a crisp, direct answer is exactly right - don't pad it.
        }
    }

    /** Surface Vyom's uncertainty: append Ahamkara's honest caveat when he was genuinely unsure, so the written
     *  answer carries a reliable trust signal. A no-op for a confident or grounded answer. */
    private static String withUncertainty(String question, String answer, boolean grounded) {
        String note = Ahamkara.uncertaintyNote(question, answer, grounded);
        return note.isEmpty() ? answer : answer + "\n\n" + note;
    }

    /** Evidence-aware variant: a hedged-but-grounded answer no longer nags; a confident-but-unbacked one still does. */
    private static String withUncertainty(String question, String answer, boolean grounded, boolean supported) {
        String note = Ahamkara.uncertaintyNote(question, answer, grounded, supported);
        return note.isEmpty() ? answer : answer + "\n\n" + note;
    }

    /**
     * True when this ask is a web-grounded SYNTHESIS step - fetched web DATA has been substituted into the
     * question - so it must answer STRICTLY from that data (and skip the mind's from-memory faculties).
     *
     * Detected by the EXPLICIT labels the fetch/search synthesis emits, never by proxies. The old code also
     * treated any question over 600 characters OR merely CONTAINING a URL as grounded - which mis-flagged a
     * long, detailed, or link-mentioning question, stripping it of the whole mind and instructing the model
     * to ignore its own knowledge with no data to use in its place. The markers below are exactly what
     * WebSearchTool / WebFetchTool / Gyan / FastRouter.webUrlPlan / AiPlanner's synthesis prompts embed -
     * "PAGE:" in particular is the ONLY marker a bare "summarize &lt;url&gt;" plan carries, so it must be here.
     */
    static boolean looksGrounded(String q) {
        if (q == null) return false;
        for (String m : GROUNDING_MARKERS) if (q.contains(m)) return true;
        return false;
    }

    /**
     * PHASE 5 — the per-turn Bhaav SOURCE mapping + tier retune: the ONE path {@link #run} takes, and the seam the
     * multi-turn integration test drives with its own clocked Bhaav (BRAIN-AUDIT #1). Sources: urgency (Manas
     * URGENT) → NE↑/5-HT↓; the reward context {@link Bhaav#rewardContext}(Prerna momentum) → 5-HT↑ only when
     * genuinely positive (0 at neutral — never the old {@code (m+1)/2}); escalated/HARD → ACh↑ (novelty); low
     * battery / resource pressure → NE↑. A source hiccup never changes the answer path. Null Bhaav ⇒ {@code level}.
     */
    static Vivek.Level neuromodulate(Bhaav b, Manas.Mood mood, Prerna prerna, Vivek.Level gist, Vivek.Level level,
                                     String battery, boolean resourcePressure) {
        if (b == null) return level;
        try {
            double urgency  = (mood == Manas.Mood.URGENT) ? 0.9 : 0.0;
            double momentum = prerna != null ? Bhaav.rewardContext(prerna.momentum()) : -1.0;   // −1 = not observed
            double novelty  = (gist != level || level == Vivek.Level.HARD) ? 0.6 : 0.0;         // escalated / hard
            boolean rose = b.set(Bhaav.Signal.turn(urgency, momentum, novelty));
            double batPressure = batteryPressure(battery);
            if (batPressure > 0) rose |= b.set(Bhaav.Signal.battery(batPressure));
            if (resourcePressure) rose |= b.set(Bhaav.Signal.resource(1.0));
            // BRAIN-AUDIT #4 — NE's efferent is the re-sample: on the arousal TRANSITION into the aroused band, every
            // held percept is invalidated at the gate so this turn reads the world fresh, not a cached reading (Part 02
            // §11 L201 "drop held beliefs and re-sample the world"; §11 L224 "invalidate cached percepts … the stale-
            // Jagat problem"; Part 03 §11 L159 "On any arousal transition … refresh percepts before speaking"). Lazy +
            // cheap: only a channel actually read is re-sampled. Fires on the rise only, so a sustained arousal does
            // not re-sample every turn (signals are "actively cleared", Part 02 §11 L200).
            if (rose) Dwar.I.invalidatePercepts();
        } catch (Exception ignored) { /* a source hiccup must never change the answer path */ }
        return modulateTier(level, b);
    }

    /**
     * PHASE 5 — Bhaav retunes the effort tier. Pure + static so it is fully unit-testable without a model.
     * <b>Neutral-gain parity (§E.4): neutral Bhaav returns {@code base} unchanged.</b> One step, deep end only:
     * clear 5-HT (a sustained genuine reward context, not urgent) lifts MEDIUM→HARD — patience to deliberate deeper
     * (Part 02 §3 L73 "Activating serotonin neurons increases patience"), which routes to the deeper Bodh debate; it
     * never debates a SIMPLE greeting.
     * <p><b>NE no longer trims the tier</b> (BRAIN-AUDIT #4). The old "NE arousal → HARD→MEDIUM, conserve" rested on
     * "NE = faster, shallower, tighter focus", which is in no dossier: Part 02 §3 L85 says high-tonic NE is
     * "distractible, scanning … Supports exploration", §7 L154 makes "takes [PFC] offline" a stress FAILURE mode, and
     * §11 L216 lists "Monotonic effects" as modelling mistake #5. NE's supported efferent is the percept re-sample in
     * {@link #neuromodulate}. A {@code null} Bhaav ⇒ unchanged. */
    static Vivek.Level modulateTier(Vivek.Level base, Bhaav b) {
        if (base == null || b == null) return base;
        if (b.calm() && base == Vivek.Level.MEDIUM) return Vivek.Level.HARD;                           // deliberate
        return base;
    }

    /** Battery pressure 0..1 for the NE source (Jagat §B.1 cached value, no probe): 0 while comfortably charged,
     *  rising only once the level is genuinely low (≤ {@value #BAT_LOW}%), so an ordinary turn drives NE not at
     *  all (parity). A "(charging)" reading is never pressure — plugged in is not arousal. Pure + static. */
    static final int BAT_LOW = 30;
    static double batteryPressure(String battery) {
        if (battery == null) return 0;
        String b = battery.toLowerCase();
        if (b.contains("charging")) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,3})%").matcher(b);
        if (!m.find()) return 0;
        int pct; try { pct = Integer.parseInt(m.group(1)); } catch (NumberFormatException e) { return 0; }
        if (pct >= BAT_LOW) return 0;
        double p = (BAT_LOW - pct) / (double) BAT_LOW;        // 29% → ~0.03 … 0% → 1.0
        return p < 0 ? 0 : (p > 1 ? 1 : p);
    }

    private static String fmt2(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }

    /** The literal labels the web-synthesis path substitutes fetched data behind. A real user question does
     *  not contain these; a fetch/search synthesis step always does. Keep in sync with the producers above. */
    private static final List<String> GROUNDING_MARKERS = List.of(
        "TABLE DATA FROM PAGE", "LIST ITEMS FROM PAGE", "DIRECT ANSWER:", "SEARCH RESULTS:", "PAGE:", "URL:");

    /** the similarity floor a question must clear to be read (by MEANING) as a causal/episodic follow-up. */
    // Phase 8 (BRAIN-ROADMAP §D Phase 8; env VYOM_CTX_MIN): the semantic floor a question must clear for Vichar to
    // read it as causal/episodic/self (→ Hetu/Smriti/Atma grounding fires). HELD at 0.62 and exposed as a reversible
    // env dial: its real effect needs live embeddings (offline Vichar.matches returns false and the keyword path
    // stands), so the "admits the RIGHT grounding context" recall tuning — lowering it a little to catch more
    // paraphrases without false episodic matches — is a measured Mac-side experiment (see PHASE8-LOG checklist),
    // not a blind cloud default change. The OLD/shipped value is 0.62.
    private static final double CTX_MIN = Env.d("VYOM_CTX_MIN", 0.62);

    private static final java.util.List<String> CAUSAL_KEYWORDS = java.util.List.of(
        "what led to", "led up to", "leading up to", "what led up", "what came before",
        "what happened before", "what was i doing before", "what did i do before", "what preceded",
        "how did i end up", "how did i get to", "how did i get here", "what were the steps before");
    private static final java.util.List<String> CAUSAL_ANCHORS = java.util.List.of(
        "what led to this happening", "what was I doing right before that",
        "how did I end up here", "what came just before this");

    /** a real, checkable factual question worth cross-examining - not chatter, an opinion, or an about-Vyom ask
     *  (identity/feelings aren't external facts a second model should overrule). */
    static boolean worthChecking(String q) {
        if (q == null) return false;
        String s = q.strip();
        if (s.length() < 12) return false;
        if (Atma.isSelfQuestion(q)) return false;
        String l = s.toLowerCase();
        return !l.matches(".*\\b(what do you think|in your opinion|should i|how do you feel|do you like)\\b.*");
    }

    /** true when a question asks about CAUSATION / the lead-up to something - so Hetu should trace the timeline.
     *  Keyword-first (fast + precise); when that misses, a semantic read catches paraphrases (a no-op offline). */
    static boolean isCausal(String q) {
        if (q == null) return false;
        if (Words.hasAny(q.toLowerCase(), CAUSAL_KEYWORDS)) return true;
        return q.length() >= 12 && q.length() <= 200 && Vichar.matches(q, CAUSAL_ANCHORS, CTX_MIN);
    }

    /** The target activity a causal question points at (the text after "…to"/"before"), or null to anchor at the
     *  latest activity. Hetu treats it as a substring to find in the timeline; a miss just yields no lead-up. */
    static String causalTarget(String q) {
        if (q == null) return null;
        String g = q.toLowerCase().strip();
        for (String key : java.util.List.of("led up to ", "led to ", "leading up to ", "happened before ",
                                             "doing before ", "did i do before ", "preceded ", "end up ", "before ")) {
            int i = g.indexOf(key);
            if (i >= 0) {
                String t = g.substring(i + key.length()).replaceAll("[?.!,]+$", "").strip();
                if (!t.isBlank() && t.length() <= 60) return t;
            }
        }
        return null;
    }

    /** a concise activity label ("App: window title") from a timeline row [when, app, title], for Hetu's chain.
     *  Package-visible so the Hetu publish-adapter in {@link Enrich} (which feeds the Dwar gate) can reuse it. */
    static String activityLabel(String[] r) {
        String app = (r.length > 1 && r[1] != null) ? r[1].strip() : "";
        String title = (r.length > 2 && r[2] != null) ? r[2].strip() : "";
        if (title.length() > 40) title = title.substring(0, 40).strip() + "…";
        if (title.isEmpty()) return app;
        return app.isEmpty() ? title : app + ": " + title;
    }

    private static final java.util.List<String> EPISODIC_KEYWORDS = java.util.List.of(
        "last time", "earlier", "yesterday", "last week", "last month", "the other day",
        "remember when", "do you remember", "we discussed", "we talked about", "you told me",
        "i told you", "what did we", "what were we", "when did i", "when did we",
        "recall when", "previously", "back then");
    private static final java.util.List<String> EPISODIC_ANCHORS = java.util.List.of(
        "what did we do together before", "remind me what happened last time",
        "recall our earlier conversation about this", "you mentioned this to me before");

    /** true when a question is about the shared PAST - so his episodic memory (Smriti) should ground the answer.
     *  Keyword-first; a semantic fallback catches paraphrases the list misses (a no-op offline). */
    static boolean isEpisodic(String q) {
        if (q == null) return false;
        if (Words.hasAny(q.toLowerCase(), EPISODIC_KEYWORDS)) return true;
        return q.length() >= 12 && q.length() <= 200 && Vichar.matches(q, EPISODIC_ANCHORS, CTX_MIN);
    }
}
