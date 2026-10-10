import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The LEAN planner prompt (PlannerPrompt): every tool stays visible, every general rule stays, only the goal-relevant
 * tools/rules get full detail, the stable block leads (and is the cacheable prefix), and the prompt is far smaller
 * than the full one. VYOM_PLANNER_LEAN=0 restores the full prompt (proven byte-identical by capture).
 */
public class PlannerLeanTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    static Tool tool(String name, String desc, String hint, String... args) {
        return new Tool() {
            public String name() { return name; }
            public String description() { return desc; }
            public Risk risk() { return Risk.SAFE; }
            public List<String> argNames() { return List.of(args); }
            public ToolResult run(Map<String, Object> a) { return ToolResult.ok(""); }
            @Override public String planHint() { return hint; }
        };
    }

    /** A realistic slice of the registry: the everyday tools plus ~100 long-described filler tools. */
    static List<Tool> registry() {
        List<Tool> t = new ArrayList<>();
        t.add(tool("ask", "Answer a question or explain something using reasoning. Use for questions, explanations, summaries.", "", "question"));
        t.add(tool("web.search", "Search the web for current information. Returns result titles, snippets and URLs.", "", "query"));
        t.add(tool("web.fetch", "Fetch a web page and extract the text relevant to 'about'.", "", "url", "about"));
        t.add(tool("app.open", "Open a Mac application by name.", "", "name"));
        t.add(tool("desktop.see", "Look at a Mac app window and list its actionable elements.", "", "app"));
        t.add(tool("desktop.act", "Do one reversible action in a Mac app (focus, type) using an element from desktop.see.", "", "action", "target"));
        t.add(tool("desktop.commit", "Do ONE outward or IRREVERSIBLE action on a Mac app - send / delete / submit - confirmed each time.", "", "action", "target"));
        t.add(tool("notify.send", "Show a macOS notification to the user.", "", "message"));
        t.add(tool("schedule", "Schedule recurring/one-off tasks that run on their own - PROACTIVE Vyom.", "every morning / nightly / hourly tasks", "op", "spec", "goal"));
        for (int i = 0; i < 100; i++)
            t.add(tool("filler" + i, "Filler tool number " + i + " that does something quite specific with a long description that keeps "
                    + "going for a while - it mentions options, formats, caveats and examples so the full line is long.",
                    i % 4 == 0 ? "only when the user asks for filler " + i : "", "op", "path"));
        return t;
    }

    static String lean(String goal) {
        return PlannerPrompt.build(AiPlanner.HEADER, registry(), "", AiPlanner.rules("/scripts"), AiPlanner.EXAMPLES,
                "## ENVIRONMENT\n- Today's date is 2026-10-09.\n\n", "", goal);
    }

    static void leanKeepsEveryToolAndGeneralRule() {
        String p = lean("send hello to Rahul on whatsapp");
        boolean allTools = true;
        for (Tool t : registry()) allTools &= p.contains("- " + t.name() + " (");
        check("lean: every registered tool is still listed", allTools);
        boolean allGeneral = true;
        for (String r : PlannerPrompt.group(AiPlanner.rules("/scripts")))
            if (!PlannerPrompt.isToolRule(r))
                allGeneral &= p.contains(r.replace("from the conversation context above", "from the conversation context below"));
        check("lean: every general rule is kept", allGeneral);
        check("lean: the chaining examples are kept", p.contains(AiPlanner.EXAMPLES));
        check("lean: the goal is last", p.endsWith("\nGoal: send hello to Rahul on whatsapp\n"));
    }

    static void leanDetailsWhatTheGoalNeeds() {
        String p = lean("send hello to Rahul on whatsapp");
        String details = p.substring(p.indexOf("## DETAILS FOR THE TOOLS MOST LIKELY NEEDED"));
        check("lean select: the messaging rule is kept for a send goal", details.contains("- To SEND A MESSAGE in a chat app"));
        check("lean select: the tools that rule names get full detail",
                details.contains("- desktop.see (") && details.contains("- desktop.act (") && details.contains("- desktop.commit ("));
        check("lean select: ask / web.search / web.fetch are always detailed",
                details.contains("- ask (") && details.contains("- web.search (") && details.contains("- web.fetch ("));
        check("lean select: an unrelated tool rule is left out", !details.contains("- To crack a wifi password"));
        check("lean select: unrelated tools are not detailed", !details.contains("- filler7 ("));
        String s = lean("every morning brief me on tech news");
        String sd = s.substring(s.indexOf("## DETAILS FOR THE TOOLS MOST LIKELY NEEDED"));
        check("lean select: a recurring goal keeps the schedule rule + its worked example",
                sd.contains("- To set up a PROACTIVE recurring task") && sd.contains("schedule | op=add | spec=every morning"));
        check("lean select: and details the schedule tool (with its hint)", sd.contains("- schedule (op, spec, goal): ") && sd.contains("[WHEN:"));
    }

    static void leanLeadsWithAStableCachedBlock() {
        String a = lean("send hello to Rahul on whatsapp"), b = lean("open safari");
        int cut = a.indexOf("## DETAILS FOR THE TOOLS MOST LIKELY NEEDED");
        String stable = a.substring(0, cut);
        check("lean cache: two different goals share the same leading block", b.startsWith(stable));
        check("lean cache: that block is registered as the cacheable prefix", PromptCache.stableLength(a) == cut);
        check("lean cache: the block holds no goal text", !stable.contains("Rahul") && !stable.contains("safari"));
    }

    static void leanIsMuchSmaller() {
        List<Tool> reg = registry();
        StringBuilder full = new StringBuilder(AiPlanner.HEADER).append("## AVAILABLE TOOLS\n");
        for (Tool t : reg) full.append(PlannerPrompt.fullLine(t));
        full.append(AiPlanner.EXAMPLES).append(String.join("", AiPlanner.rules("/scripts")));
        String p = lean("open safari");
        check("lean size: under half the full catalog+rules prompt (" + p.length() + " vs " + full.length() + ")",
                p.length() * 2 < full.length());
    }

    static void leanPieces() {
        List<String> rules = AiPlanner.rules("/scripts");
        check("lean pieces: grouping never loses or reorders text", String.join("", PlannerPrompt.group(rules)).equals(String.join("", rules)));
        check("lean pieces: the schedule example travels with its rule",
                PlannerPrompt.group(rules).stream().anyMatch(r -> r.startsWith("- To set up a PROACTIVE") && r.contains("schedule | op=add")));
        Tool t = registry().get(6);
        check("lean pieces: compact line is the first clause", PlannerPrompt.compactLine(t).equals("- desktop.commit (action, target): Do ONE outward or IRREVERSIBLE action on a Mac app\n"));
        check("lean pieces: full line matches the legacy catalog format",
                PlannerPrompt.fullLine(registry().get(8)).equals("- schedule (op, spec, goal): Schedule recurring/one-off tasks that run on their own - PROACTIVE Vyom.  [WHEN: every morning / nightly / hourly tasks]\n"));
        check("lean pieces: a long clause is capped", PlannerPrompt.firstClause("word ".repeat(60)).length() <= PlannerPrompt.COMPACT_DESC + 1);
        check("lean pieces: tool names match whole tokens only", PlannerPrompt.toolsNamed("use the task runner", registry()).isEmpty()
                && PlannerPrompt.toolsNamed("then ask | question=x", registry()).contains("ask"));
        check("lean pieces: words drop stopwords and fold plurals", PlannerPrompt.words("Send the messages to my friends").equals(java.util.Set.of("send", "message", "friend")));
    }

    /** FIX A: the mid-task re-plan sites (recoverStep / critiquePlan / nextAction) use the LEAN catalog, so their
     *  prompt fits Groq's 8k-token/min cap instead of pasting the full ~30k-char catalog (measured live: full
     *  re-plan prompt 7707 tokens → over-limit; lean 2682 → HTTP 200). */
    static void leanCatalogForReplan() {
        List<Tool> reg = registry();
        // the re-plan catalog takes no rules — it details the goal-relevant tools by word overlap (name/hint/desc),
        // which is all recoverStep/critiquePlan/nextAction need: they already carry the goal + the failing step.
        String cat = PlannerPrompt.leanCatalog(reg, "schedule a nightly backup reminder");
        boolean allListed = true;
        for (Tool t : reg) allListed &= cat.contains("- " + t.name() + " (");
        check("lean catalog: every tool is still listed (one line each)", allListed);
        String details = cat.substring(cat.indexOf("Details for the tools most likely needed:"));
        check("lean catalog: the goal-relevant tool gets full detail (with its hint)",
                details.contains("- schedule (op, spec, goal): ") && details.contains("[WHEN:"));
        check("lean catalog: ask / web.search / web.fetch are always detailed",
                details.contains("- ask (") && details.contains("- web.search (") && details.contains("- web.fetch ("));
        check("lean catalog: an unrelated tool is listed but NOT detailed",
                cat.contains("- filler7 (") && !details.contains("- filler7 ("));
        // far smaller than pasting every tool's full line
        StringBuilder full = new StringBuilder();
        for (Tool t : reg) full.append(PlannerPrompt.fullLine(t));
        check("lean catalog: under half the full catalog (" + cat.length() + " vs " + full.length() + ")",
                cat.length() * 2 < full.length());
    }

    /** FIX B: the code tool's op/path/symbol discipline (the UNDERSTANDING CODE rule) now travels into the per-goal
     *  TAIL beside the `code` tool whenever a code step is planned — not stranded in the far-off general block. This
     *  closes f962827's 1/30 miss where LEAN added a stray path= to `code | op=find`. */
    static void leanCodeCaseKeepsPathGuidanceInTail() {
        // a slice with the REAL code tool + its real UNDERSTANDING CODE rule (AiPlanner.rules carries it)
        List<Tool> reg = new ArrayList<>(registry());
        reg.add(tool("code", "Understand a codebase. Args: op = map (path optional -> a map of every source file's "
                + "classes and functions) or find (symbol = a name -> the files/lines where it's DEFINED). Read-only.",
                "see a project's shape or jump to where a symbol is defined", "op", "path", "symbol"));
        for (String goal : new String[]{"where is the method resolveTool defined", "map the codebase",
                "find the function parseSteps", "jump to the class Registry"}) {
            String p = PlannerPrompt.build(AiPlanner.HEADER, reg, "", AiPlanner.rules("/scripts"), AiPlanner.EXAMPLES,
                    "## ENV\n", "", goal);
            String tail = p.substring(p.indexOf("## DETAILS FOR THE TOOLS MOST LIKELY NEEDED"));
            check("lean code [" + goal + "]: the code tool is detailed in the tail", tail.contains("- code ("));
            check("lean code [" + goal + "]: the op/path/symbol discipline is in the tail",
                    tail.contains("UNDERSTANDING CODE") && tail.contains("op=find | symbol=X")
                            && tail.contains("optional path=subdir"));
        }
        // the UNDERSTANDING CODE rule is a tool-rule now, so a NON-code goal does not drag it in (no bloat / no
        // leak). Checked on a clean, realistic registry — the ~100 identical-arg fillers above skew the rarity
        // weighting and are not representative of the live 112-tool registry (verified: live, no non-code goal
        // details `code` or keeps this rule).
        List<Tool> clean = new ArrayList<>();
        clean.add(tool("ask", "Answer a question or explain something.", "", "question"));
        clean.add(tool("web.search", "Search the web for current information.", "", "query"));
        clean.add(tool("web.fetch", "Fetch a web page and extract text.", "", "url", "about"));
        clean.add(tool("app.open", "Open a Mac application by name.", "", "name"));
        clean.add(tool("code", "Understand a codebase. Args: op = map or find (symbol).", "see a project's shape", "op", "path", "symbol"));
        List<String> toolRules = new ArrayList<>();
        for (String r : PlannerPrompt.group(AiPlanner.rules("/scripts"))) if (PlannerPrompt.isToolRule(r)) toolRules.add(r);
        PlannerPrompt.Selection sel = PlannerPrompt.select("open safari", clean, toolRules);
        check("lean code: a non-code goal does NOT detail the code tool", !sel.detailed.contains("code"));
        check("lean code: a non-code goal does NOT carry the code discipline",
                sel.toolRules.stream().noneMatch(r -> r.startsWith("- UNDERSTANDING CODE")));
    }

    /** FIX B mechanism: a dedicated how-to rule that names exactly ONE detailed tool (its arg discipline) is kept in
     *  the tail; a rule for a tool that is NOT detailed is not. */
    static void leanKeepsDedicatedRuleForADetailedTool() {
        List<Tool> reg = registry();
        List<String> grouped = PlannerPrompt.group(AiPlanner.rules("/scripts"));
        List<String> toolRules = new ArrayList<>();
        for (String r : grouped) if (PlannerPrompt.isToolRule(r)) toolRules.add(r);
        // schedule goal: schedule is detailed, its single-tool rule is kept
        PlannerPrompt.Selection sel = PlannerPrompt.select("schedule a nightly backup", reg, toolRules);
        boolean scheduleRuleKept = sel.toolRules.stream().anyMatch(r -> r.contains("schedule | op=add"));
        check("lean clause-D: a detailed tool's dedicated rule is kept", scheduleRuleKept);
        boolean crackLeftOut = sel.toolRules.stream().noneMatch(r -> r.contains("crack a wifi password"));
        check("lean clause-D: a rule for a NON-detailed tool is left out", crackLeftOut);
    }

    /** A realistic renderTrace() output for a replan: a header + N numbered steps, newest last. */
    static String bigTrace(int steps, int charsPerStep) {
        StringBuilder sb = new StringBuilder("\nSteps done so far this task (tool + inputs -> result):\n");
        for (int i = 1; i <= steps; i++) {
            sb.append(i).append(". fs.find | name=resume dir=/Users/your-user ->\n");
            StringBuilder body = new StringBuilder();
            while (body.length() < charsPerStep) body.append("/Users/your-user/Documents/folder/file-step").append(i).append('-').append(body.length()).append(".pdf\n");
            sb.append(body).append("\n\n");
        }
        return sb.toString();
    }

    /** EDGE-A: the agentic replan's accumulated step TRACE is bounded to within the budget, the leading header is
     *  kept, and the MOST RECENT step (what the next action depends on) survives while the earliest is elided. */
    static void leanBoundsReplanTrace() {
        String trace = bigTrace(6, 6000);            // ~36k chars, well past the 8k-char budget
        String bounded = PlannerPrompt.traceWithin(trace, PlannerPrompt.traceChars());
        check("lean trace: a large trace is bounded to the budget", bounded.length() <= PlannerPrompt.traceChars());
        check("lean trace: the step header line is kept", bounded.startsWith("\nSteps done so far this task"));
        check("lean trace: the MOST RECENT step survives", bounded.contains("file-step6-"));
        check("lean trace: the OLDEST step is elided", !bounded.contains("file-step1-"));
        check("lean trace: the elision is marked", bounded.contains("earlier steps elided"));
        // a trace already within budget is returned untouched (pure no-op below the cap)
        String small = bigTrace(1, 200);
        check("lean trace: a small trace is unchanged", PlannerPrompt.traceWithin(small, PlannerPrompt.traceChars()).equals(small));
    }

    /** EDGE-A: the LIVE nextAction prompt shape (lean catalog + bounded recall/conv/trace) fits under Groq's 8k-TPM
     *  cap, where the SAME pieces unbounded (VYOM_PLANNER_LEAN=0 behaviour) blow past it — the residual 413 that
     *  FIX-A's catalog lean left on the replan path. Approx 4 chars/token, so the cap is ~32,000 chars. */
    static void leanReplanPromptFitsGroqCap() {
        int capChars = 32000;                         // 8,000 tokens * ~4 chars/token
        String goal = "find my resume pdf";
        String catalog = PlannerPrompt.leanCatalog(registry(), goal);
        String recall = "";
        StringBuilder conv = new StringBuilder("Recent conversation:\n");
        for (int i = 0; i < 20; i++) conv.append("User: earlier message ").append(i).append("\nVyom: earlier reply ").append(i).append('\n');
        String trace = bigTrace(6, 6000);

        int unbounded = catalog.length() + recall.length() + conv.length() + trace.length() + 800;
        check("lean replan: UNBOUNDED (the pre-fix shape) exceeds the 8k cap", unbounded > capChars);

        String bConv  = PlannerPrompt.conversationWithin(conv.toString(), PlannerPrompt.convChars());
        String bTrace = PlannerPrompt.traceWithin(trace, PlannerPrompt.traceChars());
        int bounded = catalog.length() + recall.length() + bConv.length() + bTrace.length() + 800;
        check("lean replan: BOUNDED (the fix) fits under the 8k cap", bounded < capChars);
    }

    static void leanFlag() {
        try {
            System.setProperty("VYOM_PLANNER_LEAN", "0");
            check("lean flag: VYOM_PLANNER_LEAN=0 turns it off", !PlannerPrompt.lean());
            System.setProperty("VYOM_PLANNER_LEAN", "1");
            check("lean flag: =1 turns it on", PlannerPrompt.lean());
        } finally { System.clearProperty("VYOM_PLANNER_LEAN"); }
        check("lean flag: default is ON", PlannerPrompt.lean() == PlannerPrompt.DEFAULT_ON);
    }
}
