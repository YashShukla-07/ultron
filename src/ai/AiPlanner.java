import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class AiPlanner {

    private final AiRouter router;
    private final Registry registry;
    private final Validator validator;
    private final Memory memory;
    private final Lessons lessons;
    private final Playbook playbook;
    private final Conversation conversation;

    private boolean lastPlanUsedCloud = false;
    public boolean lastPlanUsedCloud() { return lastPlanUsedCloud; }

    // bodh plan-critique: a second model reviews multi-step cloud plans before they run. On by default;
    // flip off to skip the extra review call (e.g. to shave latency) without touching the planning path.
    private boolean planCritique = true;
    public void setPlanCritique(boolean on) { this.planCritique = on; }

    public AiPlanner(Registry registry, Memory memory, Lessons lessons, Playbook playbook,
                     AiRouter router, Conversation conversation) {
        this.registry = registry;
        this.validator = new Validator(registry);
        this.memory = memory;
        this.lessons = lessons;
        this.playbook = playbook;
        this.router = router;
        this.conversation = conversation;
        // Let parse() recognise EVERY registered tool, not just the static seed list. The seed (KNOWN_TOOLS)
        // is kept for the static/test parse path; this folds in the rest (git, email, backup, checkpoint, ...)
        // so the planner's steps for those tools are no longer silently dropped as "stray lines".
        syncVocab();
    }

    /**
     * Refresh parse()'s allowlist from the LIVE registry. Called at construction AND at the top of every
     * entry point that parses fresh model output, so a tool registered AFTER the planner was built - notably
     * a self-tool created this session via tool.create - is recognised too, and never silently dropped. This
     * is the structural guarantee that "registered => parseable" holds for present and FUTURE tools alike.
     * Package-private so the test suite can prove a runtime-registered tool becomes parseable after a sync.
     */
    void syncVocab() {
        java.util.Set<String> reg = new java.util.HashSet<>();
        java.util.Map<String,String> single = new java.util.HashMap<>();
        for (Tool t : registry.all()) {
            reg.add(t.name());
            java.util.List<String> an = t.argNames();
            if (an != null && an.size() == 1) single.put(t.name(), an.get(0));   // sole arg -> for JSON remap
        }
        REGISTERED = java.util.Set.copyOf(reg);
        SINGLE_ARG = java.util.Map.copyOf(single);
    }

    private static final List<String> LOCAL_ACTIONS = List.of(
        "open ", "launch ", "start app",
        "find my", "find file", "locate ", "search my", "search for my",
        "read ", "show me my", "what's in", "whats in", "open file",
        "list files", "list my", "what's on my", "whats on my",
        "move ", "rename ", "delete ", "trash ");

    private static final List<String> WEB_WORDS = List.of(
        "web", "internet", "online", "google", "news", "latest",
        "search the", "browse", "current", "weather", "today", "recent");

    private boolean isLocalAction(String goal) {
        String g = goal.toLowerCase();
        if (WEB_WORDS.stream().anyMatch(g::contains)) return false;
        return LOCAL_ACTIONS.stream().anyMatch(g::contains);
    }

    public List<Step> plan(String goal) {
        TurnLap.faculty("planner");   // A0.1: tag any local-model fallback this planner call makes
        lastPlanUsedCloud = false;
        syncVocab();   // recognise any tool registered since construction (e.g. a runtime self-tool)
        String catalog = catalog();
        boolean online = router.online() && router.cloudEnabled() && !router.clouds().isEmpty();
        boolean localAction = isLocalAction(goal);

        // U4 - native structured tool-calling (JARVIS-ROADMAP #2): the INFRASTRUCTURE is built and tested
        // (ToolSchema, CloudModel.askWithTools, AiRouter.askWithTools), but live testing showed a single native
        // tool_call makes a WORSE seed for compound "do X and tell me" goals - it returns just [web.search] and
        // drops the synthesis step the text planner adds as [web.search, ask], dumping raw results. So native is
        // NOT the primary planner: the proven text path below stays in charge until a multi-tool_call planning
        // design lands. tryNativePlan() IS now wired as the LAST-RESORT fallback (see the end of this method) -
        // it runs only after the text planner fails to produce any valid plan, where a single tool_call can only
        // help and can't touch the compound-goal path it deliberately doesn't own.

        // Model order (OnlineRouting.plannerOrder). ONLINE (cloud primary): the cloud planning chain — for a local
        // action too ("find my…", "open…"), which used to load the ~5 GB local 7B even online (V2) — then the local 7B
        // only where local models are allowed (V4). OFFLINE / LOCAL pin, unchanged: a local action or ordinary goal
        // plans on the 7B; a COMPLEX goal leads with the dedicated heavy planner (vyom-think:30b, Qwen3-30B-A3B MoE —
        // bigger AND faster than the old 14b here), then the 7B. VYOM_ONLINE_ROUTING=0 restores the old order.
        List<String> order = new ArrayList<>(OnlineRouting.plannerOrder(online, localAction, router.localEnabled(),
                FastRouter.complexity(goal) == FastRouter.Complexity.COMPLEX));

        for (int m = 0; m < order.size(); m++) {
            String model = order.get(m);
            String errorNote = "";
            boolean isCloud = model.equals("__CLOUDS__");

            System.out.println("--- using: " + (isCloud ? "clouds" : model) + " ---");

            for (int attempt = 1; attempt <= 2; attempt++) {   // fail over faster, don't hang
                if (SpeakStream.cancelled()) return List.of();

                String prompt = buildPrompt(catalog, goal, errorNote);
                // Planning uses the SHARPEST model in priority order (sequential, not a fastest-wins
                // race) so intent is understood well - a weak-but-fast planner is what forced keywords.
                //
                // ONLINE FAST-FAIL (docs/latency-baseline.md §A1.1 #1): the fix re-ask (attempt 2, after a
                // VALIDATION-rejection) must NOT re-walk the whole provider chain — that is the "plan rejected ->
                // the whole chain again" cost the baseline measured (doubling `plan`). The first pass already found
                // the one live planner; the fix just asks THAT model to correct its own plan. (CloudModel benching
                // from §A1.1 #1 also keeps dead providers out of the re-walk; this makes the cap explicit and
                // order-stable.) Reversible: fast-fail off -> the full chain, exactly as before.
                List<String> cloudOrder = CloudPicker.planOrder();
                if (isCloud && attempt > 1 && CloudModel.fastFail()) {
                    String winner = router.lastCloudWinner();
                    if (winner != null && !winner.isBlank()) cloudOrder = List.of(winner);
                }
                String reply = isCloud
                        ? router.askClouds(prompt, cloudOrder)
                        : router.askModel(model, prompt);

                if (reply == null || reply.isBlank()) break;

                System.out.println("--- model said (attempt " + attempt + ") ---");
                System.out.println(reply.strip());
                System.out.println("------------------");

                List<Step> steps = parse(reply);
                if (steps.isEmpty()) break;

                List<String> problems = validator.check(steps);
                if (problems.isEmpty()) {
                    lastPlanUsedCloud = isCloud;
                    // Bodh-style plan critique: for a non-trivial CLOUD plan, let a second model review the
                    // steps before they run, so a wrong-but-valid plan is caught here instead of failing at
                    // runtime (recoverStep is the after-the-fact safety net; this is the before-the-fact one).
                    if (planCritique && isCloud && steps.size() >= 3 && !SpeakStream.cancelled()) {
                        List<Step> revised = critiquePlan(goal, steps);
                        if (revised != null) {
                            System.out.println("  bodh revised the plan (" + steps.size()
                                    + " -> " + revised.size() + " steps)");
                            return revised;
                        }
                    }
                    return steps;
                }

                System.out.println("  plan invalid, asking to fix:");
                StringBuilder note = new StringBuilder("\nYour previous reply had these problems:\n");
                for (String p : problems) {
                    System.out.println("    - " + p);
                    note.append("- ").append(p).append("\n");
                }
                note.append("Fix them and reply again with the corrected steps only.\n");
                errorNote = note.toString();
            }

            if (m + 1 < order.size())
                System.out.println("  falling back to next model...");
        }

        System.out.println("  no model could produce a valid plan");

        // Native structured tool-calling as a LAST-RESORT rung (JARVIS-ROADMAP #2 / U4): only reached once the
        // tuned text planner above has ALREADY failed to produce a valid plan, so activating it here cannot
        // regress the primary path or the compound-goal synthesis it deliberately owns. A single schema-validated
        // tool_call is a better final fallback than dumping the raw goal into a conversational ask - so the
        // previously-dormant tryNativePlan() is now live exactly where it can only help. No-op offline.
        if (online && !SpeakStream.cancelled()) {
            Step nat = tryNativePlan(goal);
            if (nat != null && validator.check(List.of(nat)).isEmpty()) {
                System.out.println("  native tool-calling produced a fallback step: " + nat.tool());
                lastPlanUsedCloud = true;
                return List.of(nat);
            }
        }

        // last resort: answer conversationally instead of dead-ending or loading a heavy local
        // model. AskTool routes to the cloud and has the recent flow, so follow-ups still work.
        List<Step> ask = parse("ask | question=" + goal.replace("\n", " "));
        if (!ask.isEmpty()) { lastPlanUsedCloud = online; return ask; }
        return new ArrayList<>();
    }

    /**
     * Hierarchical planning (Yojana): break a large, multi-part objective into an ordered list of
     * self-contained sub-goals for the engine to run one at a time. Returns 2+ sub-goals only when the model
     * genuinely decomposes it; a single-task objective comes back as 0/1 line, so the caller falls straight
     * back to the flat single-plan path. A no-op offline (returns empty). The parsing is pure + unit-tested.
     */
    public List<String> decompose(String goal) {
        TurnLap.faculty("planner");   // A0.1
        if (goal == null || goal.isBlank()) return List.of();
        if (!router.online() || !router.cloudEnabled() || router.clouds().isEmpty()) return List.of();
        if (SpeakStream.cancelled()) return List.of();
        String reply = router.askClouds(Yojana.decomposePrompt(goal), CloudPicker.planOrder());
        return Yojana.parseSubGoals(reply);
    }

    /**
     * JARVIS self-correct: one step failed at runtime. Ask the sharp model for ONE alternative step
     * (same tool with fixed arguments, or a more suitable tool) that achieves the same intent, or null
     * if there's no sensible retry. Kept to a single step so recovery can't loop or balloon.
     */
    public Step recoverStep(String goal, String failedTool, Map<String, Object> failedArgs, String error) {
        if (SpeakStream.cancelled()) return null;
        syncVocab();
        boolean online = router.online() && router.cloudEnabled() && !router.clouds().isEmpty();
        String argsStr = failedArgs == null ? "" : failedArgs.toString();
        String prompt = "You fix ONE failed step in a tool-running system.\n"
                + "Available tools:\n" + planCatalog(goal) + "\n"
                + "The user's goal: " + goal + "\n"
                + "The step that FAILED: " + failedTool + " with args " + argsStr + "\n"
                + "The error was: " + error + "\n\n"
                + "Reply with exactly ONE corrected step that achieves the same intent - either the same tool with "
                + "fixed arguments, or a more suitable tool - in the format: toolname | key=value | key=value\n"
                + "Do NOT repeat the exact same failing step. If there is no sensible alternative, reply only NONE.\n";
        String reply = online ? router.askClouds(prompt, CloudPicker.planOrder())
                              : router.askModel("qwen2.5:7b", prompt);
        if (reply == null || reply.isBlank()) return null;
        List<Step> steps = parse(reply);
        if (steps.isEmpty()) return null;
        Step s = steps.get(0);
        if (s.tool().equals(failedTool) && String.valueOf(s.args()).equals(argsStr)) return null;  // no-op retry
        if (!validator.check(List.of(s)).isEmpty()) return null;                                     // invalid
        return s;
    }

    /**
     * Bodh plan-critique: a second model reviews a proposed multi-step plan BEFORE it runs. Returns a
     * corrected plan (only if it's valid AND actually different), or null to keep the original - which covers
     * the common case where the reviewer replies OK. One call, sharpest-first; a no-op when offline returns
     * null (askClouds yields ""), so the original plan stands. Package-private for reuse; the review prompt
     * forbids adding destructive or out-of-scope steps so critique can't widen the blast radius.
     */
    List<Step> critiquePlan(String goal, List<Step> steps) {
        String rendered = renderSteps(steps);
        String prompt = "You are the REVIEWER on a planning bodh for a tool-running system.\n"
                + "Available tools:\n" + planCatalog(goal) + "\n"
                + "The user's goal: " + goal + "\n"
                + "A proposed plan (one step per line, format: toolname | key=value):\n" + rendered + "\n\n"
                + "If this plan correctly, safely and completely achieves the goal, reply with exactly: OK\n"
                + "Otherwise reply with the CORRECTED plan only - the full step list in the same format, one "
                + "step per line, no commentary and no numbering.\n"
                + "Do NOT add destructive or out-of-scope steps the goal did not ask for.\n";
        String reply = router.askClouds(prompt, CloudPicker.planOrder());
        if (reply == null || reply.isBlank()) {
            // critique only runs on a CLOUD plan, so a blank reply means the reviewer call failed - the plan
            // now runs UN-reviewed. That's a real quality drop; record it instead of skipping review in silence.
            Fault.note("plan-critique", "plan review skipped — the cloud reviewer didn't respond");
            return null;
        }
        if (reply.strip().equalsIgnoreCase("OK")) return null;
        List<Step> revised = parse(reply);
        if (revised.isEmpty()) return null;
        if (!validator.check(revised).isEmpty()) return null;        // reviewer produced an invalid plan -> ignore
        if (renderSteps(revised).equals(rendered)) return null;      // no real change -> keep the original
        return revised;
    }

    /** render steps back to the "toolname | key=value" line form, for critique prompts and change-detection. */
    private static String renderSteps(List<Step> steps) {
        StringBuilder sb = new StringBuilder();
        for (Step s : steps) {
            sb.append(s.tool());
            for (Map.Entry<String, Object> e : s.args().entrySet())
                sb.append(" | ").append(e.getKey()).append("=").append(e.getValue());
            sb.append("\n");
        }
        return sb.toString();
    }

    /**
     * ReAct seam for the agentic loop (docs/JARVIS-ROADMAP.md #1): given the goal and EVERYTHING done so
     * far (the observable trace), return the SINGLE next step to make progress, or null if the goal is
     * already fully achieved (DONE). This is what lets Vyom observe a tool result and decide what to do
     * next, instead of running a frozen plan. Not yet wired into the default path - the loop will call it.
     */
    public Step nextAction(String goal, RunContext ctx) {
        TurnLap.faculty("planner");   // A0.1
        if (SpeakStream.cancelled()) return null;
        syncVocab();
        boolean online = router.online() && router.cloudEnabled() && !router.clouds().isEmpty();
        // The catalog is leaned by planCatalog, but the replan's two unbounded pieces - the accumulated step TRACE
        // (renderTrace caps each step at 20k, yet several big results still stack to tens of thousands of chars) and
        // the conversation/recall - are what still pushed this prompt past Groq's 8k-TPM cap (a residual 413 on the
        // agentic replan, e.g. `find my file` after a large fs.find). When lean (default), bound them the same way
        // buildPrompt does, keeping the MOST RECENT trace the next action depends on. VYOM_PLANNER_LEAN=0 restores full.
        boolean lean = PlannerPrompt.lean();
        String recall = memory.forPrompt(goal, 8) + lessons.forPrompt(goal, 6)
                + playbook.forPrompt(goal, 4) + Kaushal.I.forPrompt(goal, 2);
        String conv = conversation.contextFor(goal, 20);
        String trace = ctx.renderTrace();
        if (lean) {
            recall = PlannerPrompt.headWithin(recall, PlannerPrompt.recallChars());
            conv   = PlannerPrompt.conversationWithin(conv, PlannerPrompt.convChars());
            trace  = PlannerPrompt.traceWithin(trace, PlannerPrompt.traceChars());
        }
        String prompt = "You are executing a goal ONE step at a time for a tool-running system.\n"
                + "If the goal is a short/vague FOLLOW-UP, first resolve it against the recent conversation below "
                + "into a self-contained request (e.g. after ISRO, 'about mission mars' -> search 'ISRO Mars "
                + "mission Mangalyaan', not a bare 'mars mission'). Put the specific subject into your tool args.\n"
                + "Available tools:\n" + planCatalog(goal) + "\n"
                + envBlock(goal)
                + recall
                + conv
                + "Goal: " + goal + "\n"
                + trace + "\n"
                + "If the goal is now FULLY achieved by the steps above, reply with exactly: DONE\n"
                + "Otherwise, first use a <thought>...</thought> block to reason through the problem step-by-step. "
                + "Then, reply with the next step(s) in the format: toolname | key=value | key=value\n"
                + "Use ${n} to reference the output of an earlier step n above. You can output multiple tools if they can run sequentially without waiting for output.\n";
        String reply = online ? router.askClouds(prompt, CloudPicker.planOrder())
                              : router.askModel("qwen2.5:7b", prompt);
        if (reply == null || reply.isBlank()) return null;
        if (reply.strip().equalsIgnoreCase("DONE")) return null;
        List<Step> steps = parse(reply);
        if (steps.isEmpty()) return null;
        Step s = steps.get(0);
        if (!validator.check(List.of(s)).isEmpty()) return null;
        return s;
    }

    /**
     * DIRECT TOOL SYNTAX (no model): if {@code goal} is an exact tool step - a bare no-arg tool name
     * ("clock.now") or a piped step ("web.search | query=mars") - return it as a fully-validated plan;
     * otherwise null, so ordinary natural language falls through to the planning LLM. Deliberately
     * conservative: the first token must resolve to a REAL registered tool AND every parsed step must pass
     * validation, so a sentence that merely starts with a tool word ("ask me later") is NOT hijacked. This
     * powers the native Tools menu (which prefills a runnable template) and precise power-user invocation.
     * Risky tools still pass through the Gate downstream exactly as always.
     */
    public List<Step> directSteps(String goal) {
        if (goal == null || goal.isBlank()) return null;
        syncVocab();
        String g = goal.strip();
        if (g.indexOf('\n') >= 0) return null;                          // this path is a single step only
        String firstTok = g.split("\\|", 2)[0].strip();
        boolean single = resolveTool(g) != null;                         // whole input is one tool name
        boolean piped  = g.contains("|") && resolveTool(firstTok) != null;
        if (!single && !piped) return null;                              // not tool syntax -> planner handles it
        List<Step> steps = parse(g);
        if (steps.isEmpty()) return null;
        if (!validator.check(steps).isEmpty()) return null;              // incomplete/invalid -> planner
        return steps;
    }

    /**
     * The tool catalog for a re-plan prompt (recoverStep / critiquePlan / nextAction). LEAN (default): every tool
     * as a one-liner plus full detail only for the goal-relevant ones, so the prompt fits Groq's 8k-token/min cap
     * (was a 413 on every mid-task re-plan) and the offline window. VYOM_PLANNER_LEAN=0 restores the full catalog.
     */
    private String planCatalog(String goal) {
        return PlannerPrompt.lean()
                ? PlannerPrompt.leanCatalog(new ArrayList<>(registry.all()), goal)
                : catalog();
    }

    private String catalog() {
        StringBuilder c = new StringBuilder();
        for (Tool t : registry.all()) {
            if (t == null || t.name() == null || t.name().isBlank()) continue;   // never let a malformed tool break the catalog
            List<String> names = t.argNames() == null ? List.of() : t.argNames();
            String a = names.isEmpty() ? "no arguments" : String.join(", ", names);
            String desc = t.description() == null ? "" : t.description();
            c.append("- ").append(t.name()).append(" (").append(a).append("): ").append(desc);
            String hint = safeHint(t);
            if (!hint.isEmpty()) c.append("  [WHEN: ").append(hint).append("]");
            c.append("\n");
        }
        return c.toString();
    }

    /** A tool's planner hint, made bulletproof: never null, single line, never allowed to throw from a plugin. */
    private static String safeHint(Tool t) {
        try {
            String h = t.planHint();
            if (h == null) return "";
            h = h.replace('\n', ' ').replace('\r', ' ').strip();
            return h;
        } catch (Throwable ignored) { return ""; }   // a misbehaving third-party tool must not break planning
    }

    /**
     * Auto-generated guidance sourced from the LIVE registry: every tool that supplies a planHint() contributes
     * one "- when to use <tool>" line. This is the adapt-to-future-tools seam - a plugin or self-authored tool
     * registered at runtime gets first-class rule real estate in the prompt with no edit to this planner. The
     * hand-tuned Rules block below still covers the core tools; this block carries everything registered later.
     */
    String registeredGuidance() {
        StringBuilder g = new StringBuilder();
        for (Tool t : registry.all()) {
            if (t == null || t.name() == null) continue;
            String hint = safeHint(t);
            if (!hint.isEmpty()) g.append("- ").append(t.name()).append(": ").append(hint).append("\n");
        }
        return g.length() == 0 ? "" :
            "Guidance for additional/registered tools (choose these when the situation matches):\n" + g;
    }

    /**
     * Live environment for the PLANNER seat. The planner decides every action, yet used to plan blind to the
     * machine's real state - it knew no date, no time of day, nothing about the running world - so it couldn't
     * judge freshness or that "it's late". Jagat's CACHED snapshot (time + part of day, app in focus, online/
     * offline, battery) plus today's date give it that footing, so plans land in the real moment instead of a
     * vacuum. Cheap: the snapshot is read from cache with no I/O, and it never throws onto the planning path.
     */
    static String envBlock(String goal) {   // package-private: the Phase-12 firing-discipline gate is directly tested
        try {
            String today = java.time.LocalDate.now().toString();
            StringBuilder sb = new StringBuilder("## ENVIRONMENT\n- Today's date is " + today
                + " — treat this as the present moment; do NOT rely on any date you recall from training.\n");
            // BRAIN-AUDIT #12 — firing discipline on the PLANNER seat. The live world line (time-of-day / app /
            // online / battery) is AMBIENT, so inject it only when the goal is SITUATIONAL — when the here-and-now
            // genuinely bears on the plan ("what should I do now", "is it too late to…") — and suppress it on an
            // ordinary tool plan where it is noise (Part 15 "relevance gates salience"; mirrors the answer-path
            // Jagat gate, where a factual turn scores the world line relevance 0). The DATE anchor stays
            // unconditional — it guards against a stale-year assumption on ANY plan. Freshness is honoured by
            // gatedLine (battery re-sampled or omitted per its horizon; §B.1 / Part 05).
            if (Jagat.isSituationalQuestion(goal)) {
                String world = Jagat.I.gatedLine(goal);
                if (world != null && !world.isBlank()) sb.append("- ").append(world.strip()).append("\n");
            }
            return sb.append("\n").toString();
        } catch (Throwable t) {
            Fault.note("planner.env", t);   // env is a helper, never worth failing a plan over — but say so
            return "";
        }
    }

    /** The planner prompt's fixed opening: who it is and its directives. */
    static final String HEADER = "You are Vyom, an advanced, highly autonomous AI reasoning engine. You convert user goals into "
            + "optimal tool-execution sequences.\n\n"
            + "## DIRECTIVES\n"
            + "- UNDERSTAND INTENT: Interpret casual, messy human language. Read between the lines. Do not require exact keywords.\n"
            + "- BE ONE STEP AHEAD: Solve the underlying problem, not just the literal text. If they ask to compare things, find a way to fetch both and analyze them. If a tool doesn't exist to do exactly X, chain other tools to achieve X.\n"
            + "- RESOLVE CONTEXT: Always check the recent conversation history (below) before picking a tool. If the user says 'compare with yours' or 'that image', locate the EXACT file path from the previous turn's tool output and use it in your tool arguments.\n"
            + "- MULTIMODAL AWARENESS: You have vision (`image.look`), web image scraping (`web.image`), file writing (`fs.write`), and shell execution (`shell.run`). Combine these creatively. E.g., `web.image` -> `image.look` -> `ask` to compare web objects to local ones.\n"
            + "- AVOID PLATITUDES: Do not output filler. Output ONLY the tool sequence required. \n\n";

    /** The file-tool folder note ("" when no folders are accessible). */
    static String folders() {
        return FileAccess.accessibleFolders().isBlank() ? "" :
               "For file tools, use REAL paths under these folders. NEVER invent paths:\n  "
             + FileAccess.accessibleFolders() + "\n\n";
    }

    /** The tool-chaining examples block of the planner prompt (static text). */
    static final String EXAMPLES =
            "## TOOL CHAINING EXAMPLES\n"
          + "You can chain tools. Use ${n} to reference the output of step n.\n\n"
          + "Example - goal: compare the image you just generated with a real one off the web\n"
          + "web.image | query=real version of the object\n"
          + "image.look | path=${1} | question=Describe the key visual details\n"
          + "image.look | path=/Users/your-user/.../img.jpg | question=Describe the key visual details\n"
          + "ask | question=Compare the real photo (${2}) with the generated one (${3})\n\n"
          + "Example - goal: scan 192.168.1.1\n"
          + "shell.run | command=nmap -F 192.168.1.1\n\n"
          + "Example - goal: read the error on my screen\n"
          + "screen.read | question=What is the exact error text?\n\n"
          + "Example - goal: latest news on X\n"
          + "web.search | query=latest news X\n"
          + "web.fetch | url=${1} | about=latest news\n"
          + "ask | question=Summarize the findings from ${2}\n\n"
          + "Example - goal: haha nice, appreciate that\n"
          + "ask | question=haha nice, appreciate that\n"
          + "(chat, thanks, and greetings always go to the ask tool. NEVER echo.say for talking to the user.)\n\n"
          + "Example - goal: what does this error on my screen say\n"
          + "screen.read | question=What error is currently shown on the screen? Read all visible text.\n"
          + "(a question about what is live ON THE SCREEN right now -> screen.read. NOT image.look, which is for a saved image file.)\n\n"
          + "Example - goal: read it (an earlier step in this conversation already located the file /Users/your-user/notes.txt)\n"
          + "fs.read | path=/Users/your-user/notes.txt\n"
          + "ask | question=Tell the user what this says: ${1}\n"
          + "('it' resolves to the file found earlier in the conversation - use the real path, don't ask which file.)\n\n";

    /**
     * The planner's Rules block, ONE entry per rule line, in prompt order. {@code scripts} is the scripts
     * directory (the wifi-crack rule names it). The legacy prompt joins them all; the lean prompt
     * ({@link PlannerPrompt}) keeps every general rule and only the tool-specific ones that bear on the goal.
     */
    static List<String> rules(String scripts) {
        return List.of(
            "Rules:\n",
            "- One step per line. Never put two tools on the same line.\n",
            "- Line format: toolname | key=value | key=value\n",
            "- Use only the argument names listed for that tool.\n",
            "- A tool with no arguments is written as just its name.\n",
            "- RESOLVE REFERENCES from the conversation context above: 'it', 'that', 'this', 'the file', 'the last one', 'the one you found', 'again' all point at something already in the dialogue (the file just found, the app just opened, the photo just shown, the command just run). Fill the CONCRETE target into the tool's arguments. 'do it again' / 'same thing' = repeat the last action's tool with the same arguments.\n",
            "- BEST GUESS FROM CONTEXT, don't stall: prefer to ACT using the request plus the conversation. Only when the target is genuinely unknowable from BOTH the request AND the context, use the ask tool to pose ONE short question back naming exactly what's missing (e.g. 'which file?') - never guess a wrong target, and never ask when the context already answers it.\n",
            "- TERSE FOLLOW-UPS: a short reply that builds on the conversation ('top 5 team ranking', 't20', 'the second one', 'more') is NOT a reason to ask him to clarify. Fold the recent dialogue INTO a complete query and act on it. E.g. after discussing cricket, 'top 5 team ranking' -> web.search | query=ICC T20I team rankings top 5; then 't20' just narrows that same lookup. NEVER emit an ask step whose only content is a question back at him when the context already tells you what he means.\n",
            "- Interpret casual, short, imperative, or lightly-misspelled phrasing charitably: map the MEANING to the closest tool rather than needing exact command words.\n",
            "- Steps are numbered from 1. To use an earlier step's output, write ${n}.\n",
            "- When using web.fetch, ALWAYS include an 'about' argument describing what you're looking for on that page. It focuses the extraction.\n",
            "- For any greeting, chat, or conversational message (hi, hey, how are you, thanks), use the ask tool with the user's message as the question. NEVER use echo.say for talking to the user.\n",
            "- TRUTH OVER COMPLETENESS. Never invent facts. If you are not confident a specific detail (a name, date, number, or list item) is correct, do not make one up.\n",
            "- For SPECIFIC factual lists, detailed data, statistics, or anything where being exactly right matters (e.g. 'list all 51 shakti peethas', 'members of X', 'exact figures'), do NOT answer from memory - search first: web.search, then web.fetch the top URL with an about argument, then ask to answer from the real content.\n",
            "- For well-known general facts you are genuinely sure of (capital of France, what recursion is, how photosynthesis works), answer directly with ask - no search needed.\n",
            "- FRESH INFO: treat 'latest/today/current/now/recent/this week/this year/price/stock/score/who won/released/weather/ranking/rankings/standings/leaderboard/top 5/top 10/top N/best/who is number one/table' as REQUIRING web.search then web.fetch - these change over time, so NEVER answer them from memory. When choosing which result to fetch, prefer an official or well-established source over forums/aggregators. If the fetched page doesn't actually contain the answer, say so honestly - don't extrapolate beyond what it says.\n",
            "- If you don't know something and can't look it up, answer honestly that you're not certain rather than guessing. Admitting uncertainty is always better than a confident wrong answer.\n",
            "- When answering from a fetched web page, EXTRACT only what the user asked for. Give the key points or the list cleanly. Never paste the whole page, menus, ads, or unrelated text. Be concise and organized.\n",
            "- CROSS-CHECK important or contested facts: for a claim that really must be right (a figure, a date, 'is X true', conflicting reports), fetch TWO of the top results (web.fetch ${1} and web.fetch ${2}), then ask to reconcile them - note agreement, and flag any disagreement rather than picking one blindly.\n",
            "- CLARIFY WITH EVIDENCE, don't stall: act on the best reading of the request plus context. Only when the target is genuinely unknowable, use ask to pose ONE short question - and state your assumption and why (e.g. 'I think you mean the report in Downloads since that's the one we just opened - is that right?'), not a bare 'which file?'.\n",
            "- STAY IN SCOPE: do exactly what was asked - do not add extra destructive or far-reaching steps (deleting more, closing other apps, changing settings) that the request did not call for. If finishing the goal seems to need such a step, do the asked part and SAY what the bigger step would be, rather than doing it unasked.\n",
            "- WRITING & FIXING CODE: write the file (fs.write) or edit it (fs.edit), then RUN it (shell.run / console.run) to see if it works; if it errors, read the error, fix with fs.edit, and run again. Verify by running - don't assume code works.\n",
            "- UNDERSTANDING CODE: to see a project's shape (goal like 'map the codebase', 'what's in this project', 'overview of the code'), use code | op=map (optional path=subdir). To find where something is defined (goal like 'where is X defined', 'find the function/class X', 'jump to X'), use code | op=find | symbol=X. Read-only; prefer this over fs.find for CODE navigation.\n",
            "- DELEGATE a big self-contained sub-task with agent.run (task=…) when it deserves its own focused mini-plan (e.g. 'research X and summarise'); don't use it for simple one-tool actions, and it can't be nested.\n",
            "- To run a security tool or ANY command inside Kali Linux (nmap, aircrack-ng, airodump-ng, tshark, gobuster, etc.), use shell.run with where=kali.\n",
            "- To check if a link/URL is a scam or safe (goal has 'checklink', 'check this link', 'is this link safe', 'scan link'), run: link.check | url=<url>  Pass the actual URL. This analyzes the link safely WITHOUT opening it and opens a visual safety report inside Vyom.\n",
            "- To open GOLDEN EYE (the Golden Gods Eye cockpit in Chromium), run: web.open | url=http://127.0.0.1:4000  Do NOT web.search for the James Bond film.\n",
            "- To crack a wifi password (goal starts with 'crack'), run: console.run | command=" + scripts + "/vyom-crack.sh '<name>' <method> | title=wifi crack <name>  (method = wordlist, rules, hybrid, brute, or both). This runs in a live console INSIDE Vyom that you can type into (for the adapter/ENTER prompts). Do NOT use crack-launch.sh or where=kali.\n",
            "- For the current time or date, always use clock.now, never ask.\n",
            "- To DOWNLOAD/SAVE a file from the web (goal like 'download this PDF/zip/dataset', 'save that file from <url>'), use download with url (and optional path). This saves the actual file; web.fetch only reads a page's text.\n",
            "- To READ or SET the clipboard (goal like 'what's on my clipboard', 'copy this to clipboard', 'paste that'), use clip: op=paste to read it, op=copy | text=... to write it.\n",
            "- To look back at your OWN past runs (goal like 'what did you just do', 'why did that fail', 'show the last run', 'how often does X work'), use journal: op=list (recent runs), op=show | id=<id> (one run's steps), or op=stats (success/failure rates across runs).\n",
            "- To recall what the USER was doing/reading at some past time, or find a page/app they had open (goal like 'what was I reading at 3pm', 'what did I do yesterday afternoon', 'find that article about X I had open'), use timeline: op=at | when=<'3pm'|'yesterday 15:00'>, op=search | query=<text>, or op=recent. To start/stop this local activity tracking (goal like 'track my activity', 'turn on my timeline', 'stop tracking me'), use timeline | op=on / op=off (op=status to check). It's local + opt-in.\n",
            "- To locate a file by name, use fs.find with a plain name (no wildcards like *).\n",
            "- To CHANGE PART of an existing file, use fs.edit with path, old (the exact snippet to find - must be unique), and new (the replacement). Use fs.write ONLY to create a new file or replace one entirely - never fs.write to make a small change.\n",
            "- To move or rename a file, use fs.move with from and to. To delete a file, use fs.delete with a path.\n",
            "- To UNDO a file change you just made (goal like 'undo that', 'revert the file', 'roll back that edit', 'restore the previous version'), use checkpoint: first checkpoint | op=list to see recent snapshots, then checkpoint | op=restore | id=<id> to roll the file back. Snapshots are taken automatically before every write/edit/delete/move.\n",
            "- To open a Mac app, use app.open with a name argument, e.g. name=Safari.\n",
            "- To close/quit a Mac app, use app.close with a name argument, e.g. name=Spotify.\n",
            "- To look at or read an image, use image.look with a path and a question.\n",
            "- To DISPLAY/SHOW an existing photo or image file to the user (goal like 'show me my <photo>' or 'open <file>.jpg'), use photo.show with a query argument (the file name or path). This only previews an existing image; it does NOT generate or analyze it.\n",
            "- To PLAY an existing local video file (goal like 'play <file>.mp4' or 'play my <video>'), use video.show with a query argument (the file name or path). Local mp4/mov/m4v only; NOT for YouTube or web URLs.\n",
            "- To play or search YOUTUBE (a youtube.com/youtu.be URL, 'recent video of <channel>', or '<q> on youtube'), use youtube.play with a query argument (pass the whole request). It plays a URL directly, or shows a picker for a search.\n",
            "- To read what is CURRENTLY ON THE SCREEN (goal mentions 'my screen', 'on screen', 'the error on my screen'), use screen.read with a question. It captures the screen and reads it. Do NOT use image.look for the live screen.\n",
            "- To SAVE a screenshot to a file (goal like 'take a screenshot', 'capture my screen', 'grab that region and save it'), use screenshot with optional path and optional region 'x,y,w,h'. Use screen.read instead when the user wants to KNOW what's on screen rather than save an image.\n",
            "- To add a reminder that syncs to the user's iPhone (goal like 'remind me to X', 'add X to my reminders', 'put X on my list'), use reminders | op=add | text=... (optional due 'YYYY-MM-DD HH:MM'). This is the Apple Reminders app; use it for durable/synced reminders.\n",
            "- To set up a PROACTIVE recurring task Vyom runs BY ITSELF and delivers (goal like 'every morning brief me on the news', 'each night summarize my day', 'every 2 hours remind me to drink water', 'hourly check X'), use schedule | op=add | spec=<cadence> | goal=<the task in natural language>. Always use goal= (Vyom runs the task), NOT command=. Cadence: 'hourly', 'every morning', 'nightly', 'every 30m', 'daily 08:00', 'every day at 8am', or 'once YYYY-MM-DD HH:MM'.\n",
            "Example - goal: every morning at 8 brief me on the latest tech news\n",
            "schedule | op=add | spec=every morning | goal=give me a short brief of today's latest technology news\n\n",
            "- To AUTHOR a NEW REUSABLE TOOL for yourself (goal like 'make yourself a tool that…', 'create a command called X'), use tool.create | op=create | name=<lowercase-id> | risk=write | description=… | command=<one allowlisted command with {arg} placeholders>. Only for a genuinely reusable capability, not a one-off (just run the command for that). It's gated, and only safe read-only commands are allowed.\n",
            "- To CLICK or TYPE at a screen location (computer-use: goal like 'click at 400,300', 'click the X button', 'type this into the box', 'press enter'), use input: op=click|doubleclick|rightclick|move (x,y), drag (x,y,x2,y2), type (text), or key (key). Use screen.read FIRST to find the coordinates, then input to act.\n",
            "- To DO A TASK INSIDE A SCRIPTABLE DESKTOP APP (click a button, fill a field, use a menu, change a setting) — OPERATE THE APP DIRECTLY with ui. NEVER open a web version, and NEVER tell the user to do it themselves or to scan a QR code. WORK IN THE BACKGROUND: ui does NOT bring the app to the screen by default, and you must keep it that way unless the user explicitly asks to SEE the app. So: ui | op=launch | app=<App> to make sure it's running WITHOUT showing it (do NOT use app.open for this — that foregrounds it); op=setvalue | app=<App> | target=<field> | value=<...> to fill a field quietly; op=click | app=<App> | target=<button/label> to press a control (e.g. Send) in the background; op=menu | app=<App> | path=File>New for menus. Use op=dump | app=<App> first to discover the real control names. Do NOT use op=type or op=key against a background app (those send keystrokes to the focused app) — use setvalue + click instead; only add show=true when the user wants the app brought forward. ALWAYS finish an app task with a notify.send telling the user it's done. If ui reports no accessible controls, fall back to screen.read + input. ui needs macOS Accessibility permission; if it says so, pass that message to the user.\n",
            "- To SEND A MESSAGE in a chat app (WhatsApp / iMessage / Telegram / Slack — goal like 'send hello to Yash on whatsapp', 'text mom …', 'message X'), DRIVE THE REAL APP with the desktop (cua) tools — there is no dedicated send tool. NEVER open a web version and NEVER tell the user to scan a QR. Use desktop.see to look at the app and find the chat's message field and Send control, desktop.act to focus the chat and type the message, then desktop.commit to press Send (sending is outward/irreversible, so it is confirmed each time). This also works for Electron apps like WhatsApp/Slack that have no scriptable (ui) controls. Finish with a notify.send confirming it's done.\n",
            "- For BIRTHDAYS / keeping in touch (goal like 'whose birthday is coming up', 'any birthdays today', 'when is Mom's birthday', 'upcoming birthdays this week'), use the people tool: people | op=birthdays (optional days=N), op=today, or op=find | name=… . To wish someone, follow with the desktop (cua) tools to send the message. For a recurring check, schedule | op=add | spec=every morning | goal=tell me whose birthday is today.\n",
            "- To TRANSCRIBE an audio or video FILE to text (goal like 'transcribe this recording', 'what does this voice note/podcast/video say', 'get the text from this mp3/mp4'), use media.transcribe with path (and optional lang like en/hi). For the live microphone, that's the voice system, not this tool.\n",
            "- To generate/create an image, use image.generate with a prompt (and optional quality=best or quality=quick).\n",
            "- To save the answer from ask, use ${n} to reference it. Do not rewrite the answer yourself.\n",
            "- Do not number your lines. Do not use $(...) or backticks.\n",
            "- For shell.run, omit 'where' to run locally, where=docker for the container, where=kali for Kali Linux over SSH.\n",
            "- Only reply NONE if the goal is genuinely impossible with these tools.\n");
    }

    private String buildPrompt(String catalog, String goal, String errorNote) {
        String scripts = AppDirs.scripts();
        String env = envBlock(goal);
        String recall = memory.forPrompt(goal, 8)
                + lessons.forPrompt(goal, 6)
                + playbook.forPrompt(goal, 4)
                + Kaushal.I.forPrompt(goal, 2);
        String conv = conversation.contextFor(goal, 20);
        // LEAN (default): the full prompt was 13.6-15.2k tokens - past the offline 8,192 window (Ollama kept only its
        // last 4,098 tokens, so the planner never saw its header, directives or tool catalog) and past Groq's 8,000
        // tokens-per-minute cap (every Groq plan was a 413). The lean prompt keeps every tool and general rule, details
        // only the goal-relevant tools and rules, and leads with a stable cacheable block - see PlannerPrompt.
        if (PlannerPrompt.lean())
            return PlannerPrompt.build(HEADER, new ArrayList<>(registry.all()), folders(), rules(scripts), EXAMPLES,
                    PlannerPrompt.context(env, recall, conv), errorNote, goal);
        // Full prompt (VYOM_PLANNER_LEAN=0), unchanged: A1 registered the header + tool catalog + folder list as its
        // cacheable prefix (the prompt text is unchanged); the static rules/examples come after the per-goal context.
        String head = PromptCache.register(HEADER + "## AVAILABLE TOOLS\n" + catalog + "\n\n" + folders());
        return head
                + env + recall + conv
                + EXAMPLES
                + String.join("", rules(scripts))
                + registeredGuidance()
                + errorNote
                + "\nGoal: " + goal + "\n";
    }

    static final java.util.Set<String> KNOWN_TOOLS = java.util.Set.of(
        "clock.now","fs.read","fs.write","fs.edit","fs.list","fs.find","fs.move","fs.delete",
        "ask","shell.run","app.open","app.close","web.search","web.fetch","disk.free","echo.say",
        "image.generate","image.look","screen.read","photo.show","video.show","youtube.play","console.run","link.check","web.open","agent.run",
        "mail.read","py.run","notes","spotlight","archive","sql","weather","pdf","shortcuts","maps","music","translate","finance","ocr");

    /** the names actually registered this run - folded into parse()'s allowlist alongside the static seed above,
     *  so every real tool the planner can see in the catalog can also survive parsing. Empty until an AiPlanner
     *  is built (the static test path relies on KNOWN_TOOLS only). */
    static volatile java.util.Set<String> REGISTERED = java.util.Set.of();

    /** tool name -> its sole declared arg, for tools that take exactly one. Lets a JSON tool-call that used a
     *  different key (e.g. youtube.play given {"video_id": ...} instead of {"query": ...}) still be remapped
     *  onto the right arg so the tool actually runs. Populated by syncVocab(). */
    static volatile java.util.Map<String,String> SINGLE_ARG = java.util.Map.of();

    /** a tool name parse() will accept: the static seed OR anything registered this run. */
    private static boolean known(String tool) { return KNOWN_TOOLS.contains(tool) || REGISTERED.contains(tool); }

    /** the current vocabulary parse() recognises: the static seed plus every tool registered this run. */
    private static java.util.Set<String> vocab() {
        java.util.Set<String> v = new java.util.HashSet<>(KNOWN_TOOLS);
        v.addAll(REGISTERED);
        return v;
    }

    /** collapse a tool name to its bare form for near-miss matching: lowercase, letters+digits only.
     *  web.search / Web_Search / websearch / WEB-SEARCH all fold to "websearch". */
    private static String normTool(String s) {
        return s == null ? "" : s.toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    /**
     * Resolve the tool token a model actually wrote to a REAL registered tool name, foolproofing the parser
     * against the single most common cause of a silently-dropped plan: a tool named ALMOST right (web_search,
     * websearch, Web.Search, fs_read). Exact match wins; otherwise a normalized match to exactly ONE known tool
     * is accepted. If a normalized form is ambiguous (two real tools collapse to it) we refuse rather than guess,
     * so recovery can never mis-route to the wrong tool. Returns the canonical name, or null if unrecognisable.
     */
    static String resolveTool(String tool) {
        if (tool == null) return null;
        tool = tool.strip();
        if (tool.isEmpty()) return null;
        if (known(tool)) return tool;                                 // exact - the overwhelmingly common path
        String key = normTool(tool);
        if (key.isEmpty()) return null;
        String hit = null;
        for (String real : vocab()) {
            if (normTool(real).equals(key)) {
                if (hit != null) return null;                         // ambiguous near-miss -> never guess
                hit = real;
            }
        }
        return hit;
    }

    /**
     * U4 - build the native-tool-calling seed the way a future multi-tool_call planner would: ask an OpenAI-shaped
     * cloud to pick the tool NATIVELY and parse the structured tool_call into a {@link Step}. NOT on the live path
     * yet (see plan() - a single tool_call drops the synthesis step on compound goals); kept + exercised so the
     * tested infrastructure (ToolSchema, AiRouter.askWithTools) stays wired and ready to activate. Returns null on
     * any miss so a caller would fall back to the text planner.
     */
    Step tryNativePlan(String goal) {
        try {
            String tools = ToolSchema.toolsJson(registry.all());
            if (tools.equals("[]")) return null;
            String prompt = "You are Vyom's planner. Choose the single most appropriate tool to accomplish the "
                    + "user's request, and call it with the right arguments. If the request is just a question, a "
                    + "greeting, or chat, call the `ask` tool with the user's question as the `question` argument.\n\n"
                    + "User request: " + goal;
            String body = router.askWithTools(prompt, tools, CloudPicker.planOrder());
            Step s = ToolSchema.parseToolCall(body);
            if (s != null && registry.get(s.tool()) != null) return s;
        } catch (Exception e) {
            Fault.note("native-plan", e);   // last-resort fallback failed — don't lose the reason into the void
        }
        return null;
    }

    /** Some models emit a tool call as literal JSON text — {"tool":"youtube.play","video_id":"..."}, optionally
     *  fenced in ```json — instead of Vyom's pipe format. Left unparsed, that JSON got echoed to the user as the
     *  "answer" and the tool never ran (e.g. a song that never played). Recognise it and turn it into a Step so
     *  it EXECUTES. Returns null when the text isn't a JSON tool call, so normal pipe parsing proceeds. */
    static Step parseJsonToolCall(String reply) {
        if (reply == null) return null;
        String t = reply.strip();
        if (t.startsWith("```")) {                       // peel a ```json ... ``` fence
            int nl = t.indexOf('\n'); int end = t.lastIndexOf("```");
            if (nl > 0 && end > nl) t = t.substring(nl + 1, end).strip();
        }
        int lb = t.indexOf('{'), rb = t.lastIndexOf('}');
        if (lb < 0 || rb <= lb) return null;
        t = t.substring(lb, rb + 1);
        try {
            com.google.gson.JsonObject o = com.google.gson.JsonParser.parseString(t).getAsJsonObject();
            String name = null;
            for (String k : new String[]{"tool", "tool_name", "action", "name"})
                if (o.has(k) && o.get(k).isJsonPrimitive()) { name = o.get(k).getAsString(); break; }
            if (name == null) return null;
            String tool = resolveTool(name.strip());
            if (tool == null) return null;               // not a real tool -> treat as ordinary text
            Map<String, Object> args = new LinkedHashMap<>();
            for (String ak : new String[]{"args", "arguments", "parameters", "params", "input"})
                if (o.has(ak) && o.get(ak).isJsonObject())
                    for (var e : o.getAsJsonObject(ak).entrySet())
                        args.put(e.getKey(), e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : e.getValue().toString());
            for (var e : o.entrySet()) {                  // top-level keys (minus the name/args keys) are args too
                String k = e.getKey();
                if (k.equals("tool")||k.equals("tool_name")||k.equals("action")||k.equals("name")
                    ||k.equals("args")||k.equals("arguments")||k.equals("parameters")||k.equals("params")||k.equals("input")) continue;
                if (e.getValue().isJsonPrimitive()) args.put(k, e.getValue().getAsString());
            }
            // Remap onto the tool's real arg when it takes exactly one and the JSON used a different key
            // (video_id -> query, etc.), so the tool doesn't reject a "missing arg".
            String sole = SINGLE_ARG.get(tool);
            if (sole != null && !args.containsKey(sole) && args.size() == 1) {
                Object v = args.values().iterator().next();
                args = new LinkedHashMap<>(); args.put(sole, v);
            }
            return new Step(tool, args);
        } catch (Exception e) {
            return null;
        }
    }

    static List<Step> parse(String reply) {
        if (reply == null || reply.isBlank()) return new ArrayList<>();
        Step json = parseJsonToolCall(reply);           // model emitted a JSON tool call as text -> run it, don't echo it
        if (json != null) { List<Step> one = new ArrayList<>(); one.add(json); return one; }
        java.util.Set<String> vocab = vocab();
        if (!vocab.isEmpty()) {   // rejoin a step wrongly emitted on one line as literal "\n toolname ..."
            StringBuilder alt = new StringBuilder();
            for (String t : vocab) alt.append(java.util.regex.Pattern.quote(t)).append("|");
            String toolAlt = alt.substring(0, alt.length() - 1);
            reply = reply.replaceAll("\\\\n(?=\\s*(" + toolAlt + ")\\b)", "\n");
        }

        List<Step> steps = new ArrayList<>();
        for (String rawLine : reply.split("\n")) {
            String line = rawLine.strip();
            // strip list numbering/bullets and any code-fence backticks that share the line
            line = line.replaceFirst("^\\s*\\d+[.)]\\s*", "").replaceFirst("^\\s*[-*]\\s*", "");
            line = line.replaceAll("`+", "").strip();
            if (line.isEmpty() || line.equalsIgnoreCase("NONE")) continue;
            String[] parts = line.split("\\|");
            String tool = resolveTool(parts[0].strip());       // exact OR a safe near-miss (web_search -> web.search)
            if (tool == null) continue;                          // skip prose / stray lines (real tools only)
            Map<String, Object> args = new LinkedHashMap<>();
            for (int i = 1; i < parts.length; i++) {
                String piece = parts[i].strip();
                int eq = piece.indexOf('=');
                if (eq <= 0) continue;
                String key = piece.substring(0, eq).strip();
                String val = piece.substring(eq + 1).strip().replace("\\n", "\n");
                args.put(key, val);
            }
            Step step = new Step(tool, args);
            // drop an exact duplicate of the step just before it (models sometimes repeat a line); keeps a
            // legitimately-repeated action elsewhere in the plan.
            if (!steps.isEmpty()) {
                Step prev = steps.get(steps.size() - 1);
                if (prev.tool().equals(step.tool()) && prev.args().equals(step.args())) continue;
            }
            steps.add(step);
        }
        return steps;
    }
}
