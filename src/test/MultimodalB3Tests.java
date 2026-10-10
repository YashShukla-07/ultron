import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * B3 — MULTIMODAL CHAINING driver (see → reason → act / compare). Deterministic: no keys, no network, no real screen
 * or desktop. It drives the REAL router (FastRouter / VyomEngine.attachmentPlan / VisionChain), the REAL step runner
 * (WorkflowEngine.runStep), the REAL Gate, and the REAL Phase-13 forward model (Sanchalan), with SCRIPTED eyes and
 * hands standing in for screen.read / image.look / desktop.* (same names + risks as the real tools). The see→act loop
 * is mirrored exactly as VyomEngine.runAgentic runs it: seed → VisionChain.actGate → the next action(s) the planner
 * would propose from the reading, each through runStep → the Gate.
 *
 * Reproduced on the unchanged router (pre-B3): "read the error on my screen and fix it" → a one-shot screen.read with
 * NO loop (the fix dropped); "compare /a.png and /b.png" → photo.show (display); "what's different between /a.png and
 * /b.png" → one image.look of a.png only. Anonymous classes only; every helper takes a parameter (TestRunner invokes
 * any static no-arg method).
 */
public class MultimodalB3Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** a scripted tool with a real tool's name + risk: records every call; answers by `path` arg or a default. */
    static final class Scripted implements Tool {
        final String name; final Risk risk; final ToolResult dflt;
        final Map<String, ToolResult> byPath = new LinkedHashMap<>();
        final List<Map<String, Object>> calls = new ArrayList<>();
        Scripted(String name, Risk risk, ToolResult dflt) { this.name = name; this.risk = risk; this.dflt = dflt; }
        Scripted on(String path, ToolResult r) { byPath.put(path, r); return this; }
        public String name() { return name; }
        public String description() { return "scripted " + name; }
        public Risk risk() { return risk; }
        public List<String> argNames() { return List.of("path", "question", "app", "action", "params", "target", "summary", "url", "show"); }
        public ToolResult run(Map<String, Object> a) {
            calls.add(new LinkedHashMap<>(a));
            Object p = a.get("path");
            ToolResult r = p == null ? null : byPath.get(p.toString());
            return r != null ? r : dflt;
        }
    }

    /** a desk: registry + gate (counting asks, scripted decision) + engine wired to a fresh forward model. */
    static final class Desk {
        final Registry reg = new Registry();
        final List<String> asked = new ArrayList<>();
        Gate.Decision decision = Gate.Decision.ALLOW_ONCE;
        final WorkflowEngine eng;
        final Sanchalan sx;
        final Journal j;
        final RunContext ctx;
        Desk(String tag, Tool... tools) throws Exception {
            for (Tool t : tools) reg.register(t);
            Path d = Files.createTempDirectory("vyom-b3-" + tag);
            Gate g = new Gate(new java.util.Scanner(""), d.resolve("allow.txt"));
            final Desk self = this;
            g.setApprover(new Gate.Approver() {
                public Gate.Decision approve(Tool t, Step s) { self.asked.add(t.name()); return self.decision; }
            });
            eng = new WorkflowEngine(reg, g);
            sx = new Sanchalan(null, null, d.resolve("sanchalan"));
            eng.setSanchalan(sx);
            j = new Journal(d.resolve("j"), "b3-" + tag);
            ctx = new RunContext(j.doneOutputs(), StepBudget.forLoop(40, 600));
        }
        WorkflowEngine.StepStatus run(Step s) { return eng.runStep(s, ctx, j, ctx.nextIndex()); }
        List<String> trace() { List<String> t = new ArrayList<>(); for (RunContext.Executed e : ctx.trace()) t.add(e.tool()); return t; }
    }

    static String tools(List<Step> p) {
        if (p == null) return "null";
        StringBuilder sb = new StringBuilder();
        for (Step s : p) sb.append(sb.length() == 0 ? "" : " → ").append(s.tool());
        return sb.toString();
    }
    static String arg(List<Step> p, int i, String k) { Object v = p.get(i).args().get(k); return v == null ? null : v.toString(); }
    static Step step(String tool, String... kv) {
        Map<String, Object> a = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) a.put(kv[i], kv[i + 1]);
        return new Step(tool, a);
    }

    // ================================================================ 1) SEE → ACT: the plan

    public static void b3_seeAct_representative_goals_seed_the_screen_read_then_loop_to_act() {
        String[] goals = {
            "read the error on my screen and fix it",
            "what's the error on my screen? fix it",
            "can you fix the error on my screen",
            "look at the error dialog on my screen and dismiss it",
            "read what's on the screen and click OK",
        };
        for (String g : goals) {
            // pre-B3 reproduction: the router alone gives a ONE-SHOT screen.read (run with no loop → the act dropped)
            check("b3 repro: router alone = one-shot screen.read for \"" + g + "\"", "screen.read".equals(tools(FastRouter.fastPlan(g))));
            VisionChain.Chain c = VisionChain.seeAct(g);
            check("b3 see→act: \"" + g + "\" is a chain", c != null && "see-act".equals(c.kind()));
            if (c == null) continue;
            check("b3 see→act: seed = [screen.read] — the VISION step first, no action pre-baked",
                    "screen.read".equals(tools(c.seed())));
            String q = arg(c.seed(), 0, "question");
            check("b3 see→act: the see-question reads the thing to act on exactly (+ app + controls) and carries the goal",
                    q != null && q.startsWith(VisionChain.SEE_Q) && q.contains("word-for-word") && q.endsWith(g));
            String lg = c.loopGoal();
            check("b3 see→act: loop stays ON with the user's goal + the Kara act route (see → act / commit)",
                    lg != null && lg.startsWith(g) && lg.contains("desktop.see") && lg.contains("desktop.act")
                            && lg.contains("desktop.commit") && lg.contains("asks Yash first") && lg.contains("never on a guess"));
        }
    }

    public static void b3_seeAct_does_not_hijack_reads_advice_or_other_goals() {
        String[] notChains = {
            "how do i fix the error on my screen",          // advice → a one-shot read answers it
            "what does the update dialog on my screen say", // 'update' is a noun here
            "what's on my screen", "read the error on my screen",
            "fix the error on my phone screen",             // phone, not this Mac
            "fix the bug in main.py",                       // no screen
            "what's on my screen\n\nAttached file(s):\n- /tmp/x.png",
        };
        for (String g : notChains) check("b3 see→act: not a chain: \"" + g.split("\n")[0] + "\"", VisionChain.seeAct(g) == null);
        check("b3 see→act: a plain screen read is still the one-shot fast path (unchanged)",
                "screen.read".equals(tools(FastRouter.fastPlan("what's on my screen"))));
    }

    // ================================================================ 2) LOOK → COMPARE: the plan

    public static void b3_compare_representative_goals_look_then_compare_in_order() {
        // THE representative goal, as the UI delivers it (photo attached): look at the photo, capture the website,
        // look at the capture, THEN compare — in that order.
        List<Step> att = VyomEngine.attachmentPlan("compare this photo to the website's\n\nAttached file(s):\n- /tmp/b3/photo.jpg");
        check("b3 compare (attached): image.look → web.shot → image.look → ask  [" + tools(att) + "]",
                "image.look → web.shot → image.look → ask".equals(tools(att)));
        if (att != null && att.size() == 4) {
            check("b3 compare (attached): look #1 is the attached photo", "/tmp/b3/photo.jpg".equals(arg(att, 0, "path")));
            check("b3 compare (attached): the page open in Vyom's browser is captured WITHOUT a HUD marker (show=false, no url)",
                    "false".equals(arg(att, 1, "show")) && arg(att, 1, "url") == null);
            check("b3 compare (attached): look #2 reads the capture (${2})", "${2}".equals(arg(att, 2, "path")));
            String q = arg(att, 3, "question");
            check("b3 compare (attached): the compare step uses BOTH looks (${1}, ${3}) and forbids invention",
                    q.contains("${1}") && q.contains("${3}") && q.contains("never invent") && q.contains("your attached image"));
        }

        List<Step> page = FastRouter.fastPlan("compare /tmp/a.png to https://shop.example.com/item/42");
        check("b3 compare (typed path + page URL): image.look → web.shot(url) → image.look → ask  [" + tools(page) + "]",
                "image.look → web.shot → image.look → ask".equals(tools(page))
                        && "https://shop.example.com/item/42".equals(arg(page, 1, "url")) && "${2}".equals(arg(page, 2, "path")));

        List<Step> two = FastRouter.fastPlan("what's different between /tmp/a.png and /tmp/b.png");
        check("b3 compare (two paths): image.look(a) → image.look(b) → ask  [" + tools(two) + "]  (pre-B3: one look, b dropped)",
                "image.look → image.look → ask".equals(tools(two)) && "/tmp/a.png".equals(arg(two, 0, "path"))
                        && "/tmp/b.png".equals(arg(two, 1, "path")) && arg(two, 2, "question").contains("${1}")
                        && arg(two, 2, "question").contains("${2}"));

        List<Step> cmp = FastRouter.fastPlan("compare /tmp/a.png and /tmp/b.png");
        check("b3 compare: \"compare a and b\" compares (pre-B3: photo.show DISPLAY)  [" + tools(cmp) + "]",
                "image.look → image.look → ask".equals(tools(cmp)));

        List<Step> url = FastRouter.fastPlan("look at /tmp/a.png and compare it to https://cdn.example.com/b.jpg?w=800");
        check("b3 compare (path + image URL): the URL is looked at whole, query intact",
                "image.look → image.look → ask".equals(tools(url)) && "https://cdn.example.com/b.jpg?w=800".equals(arg(url, 1, "path")));

        List<Step> twoAtt = VyomEngine.attachmentPlan("what's different?\n\nAttached file(s):\n- /tmp/x.png\n- /tmp/y.png");
        check("b3 compare (two attachments): look x → look y → compare (was: two looks, no compare step)",
                "image.look → image.look → ask".equals(tools(twoAtt)) && arg(twoAtt, 2, "question").contains("attached image 2"));

        // ordering invariant over every compare plan: the looks precede the compare; a capture precedes its look
        for (List<Step> p : List.of(att, page, two, cmp, url, twoAtt)) {
            int ask = -1; boolean ordered = true;
            for (int i = 0; i < p.size(); i++) {
                if (p.get(i).tool().equals("ask")) ask = i;
                if (p.get(i).tool().equals("web.shot"))
                    ordered &= i + 1 < p.size() && ("${" + (i + 1) + "}").equals(arg(p, i + 1, "path"));
            }
            check("b3 compare: vision steps THEN the compare, last  [" + tools(p) + "]", ordered && ask == p.size() - 1);
        }
        // independent looks still run in parallel (U5); a look of a capture waits for it; the compare waits for all
        check("b3 compare: independent looks are parallel-safe", VyomEngine.isParallelizable(two.get(0)) && VyomEngine.isParallelizable(two.get(1)));
        check("b3 compare: the capture's look and the compare step are sequential",
                !VyomEngine.isParallelizable(page.get(2)) && !VyomEngine.isParallelizable(page.get(3)));
    }

    public static void b3_compare_no_image_is_an_honest_ask_and_non_compares_are_unchanged() {
        for (String g : new String[]{"compare this photo to the website's", "what's different between these two images"}) {
            List<Step> p = FastRouter.fastPlan(g);
            check("b3 compare: no image given → image.look with NO path (honest ask) for \"" + g + "\"",
                    "image.look".equals(tools(p)) && p.get(0).args().get("path") == null);
        }
        ToolResult honest = new VisionTool(null).run(Map.of());
        check("b3 compare: … which answers honestly (asks for the image), never a guess",
                honest.ok() && honest.output().contains("attach one"));
        check("b3 unchanged: single-image analysis stays one look", "image.look".equals(tools(FastRouter.fastPlan("what's in /tmp/a.png"))));
        check("b3 unchanged: display stays photo.show", "photo.show".equals(tools(FastRouter.fastPlan("show /tmp/a.png"))));
        check("b3 unchanged: 'show me the same photo again' is not a compare",
                !tools(FastRouter.fastPlan("show me the same photo again")).contains("ask"));
        check("b3 unchanged: a topic compare ('iphone vs pixel photo quality') isn't hijacked to vision",
                VisionChain.comparePlan("compare iphone vs pixel photo quality", List.of()) == null);
        check("b3 unchanged: 'find similar photos' isn't hijacked", VisionChain.comparePlan("find similar photos", List.of()) == null);
        check("b3 unchanged: an attached image with a plain question is still one look",
                "image.look".equals(tools(VyomEngine.attachmentPlan("what's in it\n\nAttached file(s):\n- /tmp/x.png"))));
        check("b3 unchanged: mixed attachments (image + pdf) keep their per-type route",
                "image.look → fs.read".equals(tools(VyomEngine.attachmentPlan("compare these\n\nAttached file(s):\n- /tmp/x.png\n- /tmp/r.pdf"))));
        check("b3 unchanged: web.shot's advertised args (the planner catalog) are untouched",
                List.of("url", "tab").equals(new BrowserTools.Shot().argNames()));
    }

    public static void b3_flag_off_restores_pre_b3_routes() {
        System.setProperty("VYOM_VISION_CHAIN", "0");
        try {
            check("b3 flag off: no see→act chain", VisionChain.seeAct("read the error on my screen and fix it") == null);
            check("b3 flag off: compare falls back to the old route",
                    "photo.show".equals(tools(FastRouter.fastPlan("compare /tmp/a.png and /tmp/b.png"))));
            check("b3 flag off: no gate", VisionChain.actGate(List.of(step("screen.read", "question", VisionChain.SEE_Q + "x")),
                    List.of(new RunContext.Executed("screen.read", Map.of(), false, "blank"))) == null);
        } finally { System.clearProperty("VYOM_VISION_CHAIN"); }
    }

    // ================================================================ 3) SEE → ACT: the loop, end to end

    public static void b3_seeAct_loop_reads_then_acts_through_kara_with_the_forward_model() throws Exception {
        String goal = "read the error on my screen and fix it";
        Scripted eyes = new Scripted("screen.read", Tool.Risk.SAFE, ToolResult.ok(
                "Finder is showing an alert: \"The operation can't be completed because the item is in use.\" with an OK button."));
        Scripted see = new Scripted("desktop.see", Tool.Risk.SAFE, ToolResult.ok("Finder — alert: [3] button \"OK\""));
        Scripted act = new Scripted("desktop.act", Tool.Risk.WRITE, ToolResult.ok("clicked [3] OK"));
        Scripted commit = new Scripted("desktop.commit", Tool.Risk.DANGEROUS, ToolResult.ok("done"));
        Desk d = new Desk("loop", eyes, see, act, commit);

        VisionChain.Chain c = VisionChain.seeAct(goal);
        for (Step s : c.seed()) d.run(s);
        String stop = VisionChain.actGate(c.seed(), d.ctx.trace());
        check("b3 loop: a real screen reading passes the honesty gate", stop == null);
        check("b3 loop: the eyes got the see-focused question",
                eyes.calls.size() == 1 && String.valueOf(eyes.calls.get(0).get("question")).startsWith(VisionChain.SEE_Q));
        // what the planner proposes from that reading (scripted nextAction): inspect the app, then the reversible click
        if (stop == null) {
            d.run(step("desktop.see", "app", "Finder"));
            d.run(step("desktop.act", "action", "click", "params", "{\"element_index\":3}", "target", "OK"));
        }
        check("b3 loop: trace = screen.read → desktop.see → desktop.act  [" + d.trace() + "]",
                d.trace().equals(List.of("screen.read", "desktop.see", "desktop.act")));
        check("b3 loop: the act ran exactly once, nothing outward", act.calls.size() == 1 && commit.calls.isEmpty());
        check("b3 loop: the Gate asked only for the WRITE step (the reads are SAFE)", d.asked.equals(List.of("desktop.act")));
        check("b3 loop: the Phase-13 forward model predicted+observed the act step (predict → compare → correct)",
                d.sx.samples("desktop.act") == 1);
    }

    public static void b3_outward_fix_still_confirms_every_time() throws Exception {
        Scripted commit = new Scripted("desktop.commit", Tool.Risk.DANGEROUS, ToolResult.ok("deleted"));
        Desk d = new Desk("commit", new Scripted("screen.read", Tool.Risk.SAFE, ToolResult.ok("Trash alert: [5] Delete")), commit);
        Step del = step("desktop.commit", "action", "click", "target", "Delete", "summary", "delete the stuck file");
        d.decision = Gate.Decision.DENY;
        check("b3 confirm-once: an outward fix the user declines is DECLINED and never runs",
                d.run(del) == WorkflowEngine.StepStatus.DECLINED && commit.calls.isEmpty() && d.asked.size() == 1);
        d.decision = Gate.Decision.ALLOW_ALWAYS;
        d.run(del);
        d.run(step("desktop.commit", "action", "click", "target", "Delete", "summary", "delete another stuck file"));
        check("b3 confirm-once: DANGEROUS re-asks every time even after 'always' (asked " + d.asked.size() + "×)",
                d.asked.size() == 3 && commit.calls.size() == 2);
        // the REAL hands' boundary is unchanged
        check("b3 boundary: real risks — screen.read SAFE, desktop.see SAFE, desktop.act WRITE, desktop.commit DANGEROUS",
                new ScreenReadTool(null, null).risk() == Tool.Risk.SAFE && new DesktopSeeTool().risk() == Tool.Risk.SAFE
                        && new DesktopActTool().risk() == Tool.Risk.WRITE && new DesktopCommitTool().risk() == Tool.Risk.DANGEROUS);
        ToolResult outward = new DesktopActTool().run(Map.of("action", "click", "target", "Send"));
        check("b3 boundary: desktop.act still refuses an outward step → desktop.commit (no driver call)",
                !outward.ok() && outward.error().contains("desktop.commit"));
        ToolResult pay = new DesktopCommitTool().run(Map.of("action", "click", "target", "Pay now", "summary", "pay the invoice"));
        check("b3 boundary: payment is still never performed, even on the confirmed path",
                pay.ok() && pay.output().contains("don't complete payments"));
        String act = Files.readString(Path.of("src/tools/DesktopActTool.java"));
        String com = Files.readString(Path.of("src/tools/DesktopCommitTool.java"));
        check("b3 boundary: both hands still execute through Kara.perform (Phase-13 forward model)",
                act.contains("Kara.perform(") && com.contains("Kara.perform("));
    }

    // ================================================================ 4) honest degradation

    public static void b3_unreadable_screen_never_acts() throws Exception {
        Object[][] cases = {
            {Boolean.TRUE,  "The image is completely blank and dark grey."},   // B0's live no-grant capture
            {Boolean.FALSE, "Couldn't capture the screen (came back empty). macOS needs Screen Recording permission for Vyom"},
            {Boolean.FALSE, "I couldn't read that image — every vision model (cloud and local) was unavailable"},
        };
        for (Object[] cs : cases) {
            boolean ok = (Boolean) cs[0]; String text = (String) cs[1];
            Scripted act = new Scripted("desktop.act", Tool.Risk.WRITE, ToolResult.ok("clicked"));
            Desk d = new Desk("blank", new Scripted("screen.read", Tool.Risk.SAFE, ok ? ToolResult.ok(text) : ToolResult.fail(text)), act);
            VisionChain.Chain c = VisionChain.seeAct("read the error on my screen and fix it");
            for (Step s : c.seed()) d.run(s);
            String stop = VisionChain.actGate(c.seed(), d.ctx.trace());
            if (stop == null) d.run(step("desktop.act", "action", "click", "target", "OK"));   // what the loop would do
            check("b3 honest: \"" + text.substring(0, 28) + "…\" → stop, nothing acted on",
                    stop != null && stop.contains("haven't touched anything") && stop.contains("won't act on a guess")
                            && act.calls.isEmpty() && d.asked.isEmpty());
            if (text.contains("Screen Recording"))
                check("b3 honest: the no-grant case names the fix (Screen Recording)", stop != null && stop.contains("Screen Recording"));
        }
        // a REAL read (even "no error visible") is not a failure — the loop decides; and the dark-UI false positives
        for (String real : new String[]{
                "I don't see any error on your screen — just the Finder desktop.",
                "The screen is dark-themed; Xcode shows: Cannot find 'foo' in scope.",
                "A Terminal window with a black background shows: zsh: command not found: pyhton"}) {
            check("b3 honest: a real reading is NOT treated as blank: \"" + real.substring(0, 24) + "…\"",
                    VisionChain.actGate(List.of(step("screen.read", "question", VisionChain.SEE_Q + "x")),
                            List.of(new RunContext.Executed("screen.read", Map.of(), true, real))) == null);
        }
        check("b3 honest: only a B3 seed is gated — another plan that starts with screen.read is unchanged",
                VisionChain.actGate(List.of(step("screen.read", "question", "what's on my screen")),
                        List.of(new RunContext.Executed("screen.read", Map.of(), true, "completely blank"))) == null);
    }

    public static void b3_compare_degrades_honestly_and_reasons_over_real_looks() throws Exception {
        // success: both looks feed the compare step (no unresolved ${n})
        Scripted look = new Scripted("image.look", Tool.Risk.SAFE, ToolResult.ok("(gemini) unknown"))
                .on("/tmp/a.png", ToolResult.ok("(gemini) A red mug with a chipped handle."))
                .on("/tmp/b.png", ToolResult.ok("(gemini) A red mug, handle intact, logo on the side."));
        Scripted ask = new Scripted("ask", Tool.Risk.SAFE, ToolResult.ok("The handle is chipped in yours; the logo is missing."));
        Desk d = new Desk("cmp-ok", look, ask);
        runPhase1(d, FastRouter.fastPlan("what's different between /tmp/a.png and /tmp/b.png"));
        String q = ask.calls.isEmpty() ? "" : String.valueOf(ask.calls.get(0).get("question"));
        check("b3 compare run: look a → look b → compare  [" + d.trace() + "]", d.trace().equals(List.of("image.look", "image.look", "ask")));
        check("b3 compare run: the compare reasons over BOTH real descriptions",
                q.contains("chipped handle") && q.contains("handle intact") && !q.contains("${"));

        // one image unreadable → the compare is SKIPPED (never run on a literal ${2}), the honest partial reply follows
        Scripted look2 = new Scripted("image.look", Tool.Risk.SAFE, ToolResult.ok("(gemini) x"))
                .on("/tmp/a.png", ToolResult.ok("(gemini) A red mug with a chipped handle."))
                .on("/tmp/b.png", ToolResult.fail("I couldn't read that image — every vision model was unavailable, so I won't guess at it."));
        Scripted ask2 = new Scripted("ask", Tool.Risk.SAFE, ToolResult.ok("should not run"));
        Desk d2 = new Desk("cmp-fail", look2, ask2);
        runPhase1(d2, FastRouter.fastPlan("what's different between /tmp/a.png and /tmp/b.png"));
        check("b3 compare degrade: an unreadable image → no compare on a guess", ask2.calls.isEmpty());

        // the website capture failing (no browser page) → its look and the compare are skipped, nothing fabricated
        Scripted shot = new Scripted("web.shot", Tool.Risk.SAFE, ToolResult.fail("no browser is open - open a page with web.goto first"));
        Scripted look3 = new Scripted("image.look", Tool.Risk.SAFE, ToolResult.ok("(gemini) A blue sneaker."));
        Scripted ask3 = new Scripted("ask", Tool.Risk.SAFE, ToolResult.ok("should not run"));
        Desk d3 = new Desk("cmp-shot", shot, look3, ask3);
        runPhase1(d3, VyomEngine.attachmentPlan("compare this photo to the website's\n\nAttached file(s):\n- /tmp/b3/photo.jpg"));
        check("b3 compare degrade: no page to capture → only the photo is looked at, no compare invented",
                look3.calls.size() == 1 && ask3.calls.isEmpty());

        check("b3 chaining: image.look takes the capture's path out of web.shot's output",
                "/tmp/s.png".equals(VisionTool.capturedPath("Screenshot of https://x.com\nsaved: /tmp/s.png"))
                        && "/tmp/v.png".equals(VisionTool.capturedPath("Screenshot of https://x.com\nVYOM_VIEW /tmp/v.png"))
                        && "/tmp/plain.png".equals(VisionTool.capturedPath("/tmp/plain.png")));
    }

    /** the seed phase exactly as VyomEngine.runAgentic runs it: skip a step whose ${n} input failed, else runStep. */
    static void runPhase1(Desk d, List<Step> plan) {
        Set<Integer> failed = new HashSet<>();
        for (int i = 0; i < plan.size(); i++) {
            int n = i + 1;
            Step s = plan.get(i);
            if (VyomEngine.dependsOnFailed(s, failed)) { failed.add(n); d.ctx.record(s.tool(), s.args(), false, "skipped"); continue; }
            if (d.eng.runStep(s, d.ctx, d.j, n) == WorkflowEngine.StepStatus.FAILED) failed.add(n);
        }
    }
}
