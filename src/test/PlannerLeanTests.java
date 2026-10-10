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
