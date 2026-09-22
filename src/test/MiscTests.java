import java.util.List;
import java.util.Map;

public class MiscTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }
    public static void antara_theoryOfMind() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-antara", ".txt");
            f.toFile().deleteOnExit();
            Antara a = new Antara(f);
            check("antara: no profile yet -> no directive", a.read("explain quantum entanglement clearly").isEmpty());
            for (int i = 0; i < 4; i++) a.note("how do I handle errors in rust with the borrow checker");
            check("antara: a repeated area becomes established", a.established().contains("rust"));
            check("antara: familiar ground -> be concise",
                a.read("rust borrow checker lifetimes question").toLowerCase().contains("concise"));
            check("antara: a genuinely new area -> explain from the ground up",
                a.read("explain byzantine fault tolerance consensus algorithm").toLowerCase().contains("ground up"));
            check("antara: profile persists + reloads", new Antara(f).established().contains("rust"));
        } catch (Exception e) { check("antara: no exception (" + e + ")", false); }
    }
    public static void plugins_noCodeSpecStoreAndTool() {
        // arg extraction: {arg} holes across the templated fields, in order, de-duplicated
        PluginSpec sh = PluginSpec.shell("ping.host", Tool.Risk.SAFE, true, "ping a host", "ping -c 3 {host}");
        check("plugin: shell args from template", sh.args().equals(java.util.List.of("host")));
        PluginSpec ht = PluginSpec.http("wx.now", Tool.Risk.SAFE, true, "weather", "GET",
                "https://api.x/{city}?u={unit}", "X-Key: {city}", "{note}");
        check("plugin: http args span url+headers+body, deduped & ordered",
                ht.args().equals(java.util.List.of("city", "unit", "note")));

        // validation
        check("plugin: valid name ok", sh.validate() == null);
        check("plugin: bad name refused", PluginSpec.shell("Bad Name", Tool.Risk.SAFE, true, "", "ls").validate() != null);
        check("plugin: shell needs a command", PluginSpec.shell("x.y", Tool.Risk.SAFE, true, "", "").validate() != null);
        check("plugin: http needs a url", PluginSpec.http("x.y", Tool.Risk.SAFE, true, "", "GET", "", "", "").validate() != null);
        check("plugin: http url must be http(s)", PluginSpec.http("x.y", Tool.Risk.SAFE, true, "", "GET", "ftp://a/b", "", "").validate() != null);
        check("plugin: whole-url ${SECRET} webhook is allowed", PluginSpec.http("hook.send", Tool.Risk.WRITE, true, "", "POST", "${WEBHOOK_URL}", "", "{message}").validate() == null);

        // store round-trip: serialize -> parse preserves everything (kind, risk, enabled, fields)
        PluginSpec off = PluginSpec.http("post.it", Tool.Risk.WRITE, false, "send a note", "POST",
                "https://api.x/notes", "Authorization: Bearer k", "{text}");
        String text = PluginStore.serialize(java.util.List.of(sh, off));
        java.util.List<PluginSpec> back = PluginStore.parse(text);
        check("plugin: store round-trips count", back.size() == 2);
        PluginSpec r0 = back.get(0), r1 = back.get(1);
        check("plugin: round-trip shell fields",
                r0.kind == PluginSpec.Kind.SHELL && r0.name.equals("ping.host") && r0.cmd.equals("ping -c 3 {host}")
                        && r0.risk == Tool.Risk.SAFE && r0.enabled);
        check("plugin: round-trip http fields + disabled",
                r1.kind == PluginSpec.Kind.HTTP && r1.name.equals("post.it") && r1.method.equals("POST")
                        && r1.url.equals("https://api.x/notes") && r1.headers.contains("Authorization")
                        && r1.body.equals("{text}") && r1.risk == Tool.Risk.WRITE && !r1.enabled);

        // backward-compat: the legacy one-line shell format still loads
        java.util.List<PluginSpec> legacy = PluginStore.parse("disk.free | SAFE | Show free disk space | df -h /");
        check("plugin: legacy single-line format parses to a shell spec",
                legacy.size() == 1 && legacy.get(0).kind == PluginSpec.Kind.SHELL
                        && legacy.get(0).name.equals("disk.free") && legacy.get(0).enabled);

        // withEnabled toggles without disturbing anything else
        check("plugin: withEnabled flips only the flag",
                !sh.withEnabled(false).enabled && sh.withEnabled(false).cmd.equals(sh.cmd));

        // tool wiring: a shell plugin reports its args and fails cleanly when one is missing (before touching a backend)
        PluginTool tool = new PluginTool(sh, new Backends());
        check("plugin: tool exposes template args", tool.argNames().equals(java.util.List.of("host")));
        ToolResult miss = tool.run(java.util.Map.of());
        check("plugin: tool fails on missing arg", !miss.ok() && miss.error().contains("host"));

        // ${SECRET} references (from keys.env) are NOT tool arguments — only {arg} is
        PluginSpec sec = PluginSpec.http("tg.send", Tool.Risk.WRITE, true, "send",
                "POST", "https://api.telegram.org/bot${TG_TOKEN}/sendMessage", "", "{text}");
        check("plugin: ${SECRET} is not exposed as an argument", sec.args().equals(java.util.List.of("text")));
        // an unset secret fails with a clear, actionable message (before any network call)
        ToolResult noKey = new PluginTool(
                PluginSpec.http("x.y", Tool.Risk.SAFE, true, "", "GET",
                        "https://api.x/v1?k=${VYOM_TEST_ABSENT_KEY_ZZZ}", "", ""),
                new Backends()).run(java.util.Map.of());
        check("plugin: unset ${SECRET} fails clearly", !noKey.ok()
                && noKey.error().contains("missing secret") && noKey.error().contains("VYOM_TEST_ABSENT_KEY_ZZZ"));
    }
    public static void sampark_messagingParsers() {
        // recipient-first, no platform named -> a send (WhatsApp is the engine's default)
        Sampark.Send a = Sampark.parseSend("send paaa hello");
        check("sampark: 'send paaa hello' -> paaa/hello", a != null && a.name().equals("paaa") && a.text().equals("hello") && a.strong());
        // "send message to <name> <text>"
        Sampark.Send b = Sampark.parseSend("send message to paaa hello");
        check("sampark: 'send message to paaa hello' -> paaa/hello", b != null && b.name().equals("paaa") && b.text().equals("hello"));
        // message-first "<text> to <name>"
        Sampark.Send c = Sampark.parseSend("send hi there to paaa");
        check("sampark: message-first 'hi there to paaa'", c != null && c.name().equals("paaa") && c.text().equals("hi there"));
        // explicit body via "saying"
        Sampark.Send d = Sampark.parseSend("message paaa saying I'll be late");
        check("sampark: 'saying' body", d != null && d.name().equals("paaa") && d.text().equals("I'll be late"));
        // reflexive recipient is NOT a send
        check("sampark: 'send me the report' is not a contact send", Sampark.parseSend("send me the report") == null);
        // a plain question never parses as a send
        check("sampark: a question is not a send", Sampark.parseSend("what is the weather in Tokyo") == null);
        // weak verb 'text' with no 'to'/'saying' is parsed but marked weak (engine falls through if unresolved)
        Sampark.Send w = Sampark.parseSend("text summary here");
        check("sampark: weak 'text …' phrasing is non-strong", w != null && !w.strong());

        // picks
        check("sampark: pick '1'", Sampark.parsePick("1") == 1);
        check("sampark: pick 'the second one'", Sampark.parsePick("the second one") == 2);
        check("sampark: pick 'number 3'", Sampark.parsePick("number 3") == 3);
        check("sampark: '2.' trailing dot", Sampark.parsePick("2.") == 2);
        check("sampark: non-pick -> -1", Sampark.parsePick("banana") == -1);

        // replies
        String[] r1 = Sampark.parseReply("reply I'll be there");
        check("sampark: 'reply <text>' -> last thread", r1 != null && r1[0] == null && r1[1].equals("I'll be there"));
        String[] r2 = Sampark.parseReply("reply to mom see you soon");
        check("sampark: 'reply to <name> <text>'", r2 != null && "mom".equals(r2[0]) && r2[1].equals("see you soon"));
        check("sampark: non-reply -> null", Sampark.parseReply("open safari") == null);

        // state: pending disambiguation + reply memory
        Sampark s = new Sampark();
        check("sampark: no pending initially", !s.hasPending());
        s.setPending(java.util.List.of(new String[]{"Paaa Sharma","+911"}, new String[]{"Paaa Verma","+912"}), "hello");
        check("sampark: pending set", s.hasPending() && s.pendingCount() == 2 && s.pendingLabels().size() == 2);
        check("sampark: pick out of range -> null", s.pick(5) == null);
        check("sampark: pick resolves", java.util.Arrays.equals(s.pick(2), new String[]{"Paaa Verma","+912"}));
        s.clearPending();
        check("sampark: cleared", !s.hasPending());
        s.remember("Paaa Verma", "+912", "whatsapp");
        check("sampark: remembers last recipient", s.hasLast() && s.lastHandle().equals("+912"));
    }
    public static void quickActions_editableButtons() {
        // pure parse/format
        QuickActions.Action a = QuickActions.parse("Inbox\tcheck my email");
        check("quickactions: parse splits label + goal", a != null && a.label().equals("Inbox") && a.goal().equals("check my email"));
        check("quickactions: parse rejects a line with no tab", QuickActions.parse("just one field") == null);
        check("quickactions: parse rejects a blank goal", QuickActions.parse("label\t   ") == null);
        check("quickactions: format round-trips", QuickActions.format(new QuickActions.Action("X", "do x")).equals("X\tdo x"));
        check("quickactions: defaults are non-empty and real", !QuickActions.defaults().isEmpty());
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-qa", ".tsv");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);                      // absent -> first-run defaults
            QuickActions q = new QuickActions(f);
            check("quickactions: absent file seeds defaults", q.all().size() == QuickActions.defaults().size());
            // add a custom one (persists)
            check("quickactions: add returns null on success", q.add("Inbox", "check my email") == null);
            check("quickactions: custom action is present", q.all().stream().anyMatch(x -> x.label().equals("Inbox")));
            // same-label add edits in place (no duplicate)
            long before = q.all().stream().filter(x -> x.label().equalsIgnoreCase("inbox")).count();
            q.add("inbox", "open Mail and read the latest");
            long after = q.all().stream().filter(x -> x.label().equalsIgnoreCase("inbox")).count();
            check("quickactions: same-label add edits in place", before == 1 && after == 1);
            // blank input rejected
            check("quickactions: blank label/goal rejected", q.add("", "x") != null && q.add("x", "") != null);
            // remove
            q.remove("Inbox");
            check("quickactions: remove drops it", q.all().stream().noneMatch(x -> x.label().equalsIgnoreCase("inbox")));
            // persistence: reload sees the saved set (NOT the defaults again), because the file now exists
            QuickActions reloaded = new QuickActions(f);
            check("quickactions: reload reads saved set, not defaults",
                reloaded.all().size() == q.all().size() && reloaded.all().stream().noneMatch(x -> x.label().equals("Inbox")));
        } catch (Exception e) {
            check("quickactions: test threw " + e, false);
        }
    }
    public static void kaushal_skillEvolution() {
        // pure statics
        List<Step> chain = List.of(new Step("web.search", Map.<String, Object>of()),
                new Step("web.fetch", Map.<String, Object>of()), new Step("ask", Map.<String, Object>of()));
        check("kaushal: signature is the tool-chain", Kaushal.signature(chain).equals("web.search -> web.fetch -> ask"));
        check("kaushal: label renders friendly verbs", Kaushal.label("web.search -> web.fetch -> ask").equals("search web → read page → answer"));
        check("kaushal: label passes unknown tools through", Kaushal.label("foo.bar -> ask").equals("foo.bar → answer"));
        check("kaushal: distillGoal caps + collapses whitespace", Kaushal.distillGoal("a   b").equals("a b")
                && Kaushal.distillGoal("x".repeat(100)).endsWith("…"));
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-kaushal", ".tsv");
            f.toFile().deleteOnExit();
            java.nio.file.Files.delete(f);
            Kaushal k = new Kaushal(f);
            // a single-step plan is never a skill (nothing to learn)
            for (int i = 0; i < 5; i++) k.observe("say hi", List.of(new Step("ask", Map.<String, Object>of())));
            check("kaushal: single-step plans never become skills", k.skills().isEmpty());
            // a multi-step chain promotes only after crossing the threshold
            k.observe("mars mission facts", chain);
            k.observe("everest height", chain);
            check("kaushal: not promoted before the threshold", k.skills().isEmpty());
            k.observe("population of japan", chain);
            check("kaushal: promoted at the threshold", k.skills().size() == 1 && k.skills().get(0).uses == 3);
            check("kaushal: summary reflects the repertoire", k.summary().equals("learned 1 skill"));
            // relevance: the proven skill is offered for a matching goal, not an unrelated one
            check("kaushal: forPrompt offers the skill for a matching goal",
                    k.forPrompt("look up some facts on mars", 2).contains("web.search -> web.fetch -> ask"));
            check("kaushal: forPrompt stays quiet for an unrelated goal",
                    k.forPrompt("compose a birthday song", 2).isEmpty());
            // persistence: a reloaded store keeps the promoted skill
            Kaushal reloaded = new Kaushal(f);
            check("kaushal: promoted skill survives a reload", reloaded.skills().size() == 1 && reloaded.skills().get(0).uses == 3);
        } catch (Exception e) {
            check("kaushal: test threw " + e, false);
        }
    }
    public static void code_mapAndFind() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-code");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            // a small polyglot tree with known landmarks + a noise dir that must be skipped
            java.nio.file.Files.writeString(work.resolve("Foo.java"),
                "public class Foo {\n  public int bar(int x) {\n    return x + 1;\n  }\n}\n");
            java.nio.file.Files.writeString(work.resolve("util.py"),
                "def helper(a, b):\n    return a + b\n\nclass Widget:\n    pass\n");
            java.nio.file.Files.createDirectories(work.resolve("node_modules"));
            java.nio.file.Files.writeString(work.resolve("node_modules/junk.js"), "function shouldBeSkipped(){}\n");

            Tool code = new CodeTool(access);
            check("code: name + SAFE risk", code.name().equals("code") && code.risk() == Tool.Risk.SAFE);
            check("code: needs an op", !code.run(Map.of()).ok());

            ToolResult map = code.run(Map.of("op", "map", "path", work.toString()));
            check("code map: succeeds", map.ok());
            check("code map: finds the Java class", map.output().contains("type class Foo"));
            check("code map: finds the Java method", map.output().contains("fn bar"));
            check("code map: finds the Python def + class", map.output().contains("fn helper") && map.output().contains("type class Widget"));
            check("code map: skips node_modules", !map.output().contains("shouldBeSkipped"));

            ToolResult find = code.run(Map.of("op", "find", "path", work.toString(), "symbol", "bar"));
            check("code find: locates the definition", find.ok() && find.output().contains("Foo.java:2"));
            check("code find: labels it DEFINED", find.output().contains("DEFINED"));
            ToolResult miss = code.run(Map.of("op", "find", "path", work.toString(), "symbol", "nonexistentZzz"));
            check("code find: unknown symbol reports cleanly", miss.ok() && miss.output().contains("no sign of"));
        } catch (Exception e) { check("code: no exception (" + e + ")", false); }
    }
    public static void journal_readsRunsAndStats() {
        try {
            java.nio.file.Path runs = java.nio.file.Files.createTempDirectory("vyom-journal");
            // a completed run and a failed run, in the on-disk format Journal.record writes
            java.nio.file.Files.writeString(runs.resolve("run-A.log"),
                "1|DONE|web.search|found stuff\n2|DONE|ask|here is the answer\n");
            java.nio.file.Files.writeString(runs.resolve("run-B.log"),
                "1|DONE|fs.find|/x/y.txt\n2|FAILED|fs.read|no such file\n");
            Tool j = new JournalTool(runs);
            check("journal: name + SAFE risk", j.name().equals("journal") && j.risk() == Tool.Risk.SAFE);
            check("journal: needs an op", !j.run(Map.of()).ok());

            ToolResult list = j.run(Map.of("op", "list"));
            check("journal list: shows both runs", list.ok() && list.output().contains("run-A") && list.output().contains("run-B"));
            check("journal list: marks the failed run", list.output().contains("FAILED"));
            check("journal list: marks the completed run ok", list.output().contains("ok"));

            ToolResult show = j.run(Map.of("op", "show", "id", "run-B"));
            check("journal show: renders the failing step", show.ok() && show.output().contains("fs.read") && show.output().contains("no such file"));
            check("journal show: unknown id fails", !j.run(Map.of("op", "show", "id", "nope")).ok());

            ToolResult stats = j.run(Map.of("op", "stats"));
            check("journal stats: counts runs", stats.ok() && stats.output().contains("2 runs"));
            check("journal stats: reports a completion + failure split", stats.output().contains("50% completed") && stats.output().contains("50% failed"));
            check("journal stats: lists busiest tools", stats.output().contains("busiest tools"));

            check("journal: empty dir reads cleanly", new JournalTool(java.nio.file.Files.createTempDirectory("vyom-journal-empty")).run(Map.of("op", "list")).output().contains("no runs"));
        } catch (Exception e) { check("journal: no exception (" + e + ")", false); }
    }
    public static void transcribe_wiringAndGuards() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-stt");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            Tool t = new TranscribeTool(access);
            check("transcribe: name + SAFE risk", t.name().equals("media.transcribe") && t.risk() == Tool.Risk.SAFE);
            check("transcribe: path is required", t.requiredArgs().equals(List.of("path")) && !t.run(Map.of()).ok());
            check("transcribe: a missing file fails cleanly",
                !t.run(Map.of("path", work.resolve("nope.mp3").toString())).ok());
            // an absolute path outside every allowed root is refused (sandbox), even if it exists
            ToolResult outside = t.run(Map.of("path", "/etc/hosts"));
            check("transcribe: a path outside allowed folders is refused",
                !outside.ok() && outside.error().toLowerCase().contains("allowed folders"));
        } catch (Exception e) { check("transcribe: no exception (" + e + ")", false); }
    }
    public static void input_wiringAndGuards() {
        Tool in = new InputTool();
        check("input: name + WRITE risk (gated)", in.name().equals("input") && in.risk() == Tool.Risk.WRITE);
        check("input: op is required", in.requiredArgs().equals(List.of("op")) && !in.run(Map.of()).ok());
        // each op validates ITS args BEFORE touching cliclick, so these are deterministic + never execute
        check("input: click needs x and y", !in.run(Map.of("op", "click")).ok());
        check("input: click rejects non-numeric coords", !in.run(Map.of("op", "click", "x", "left", "y", "top")).ok());
        check("input: drag needs all four coords", !in.run(Map.of("op", "drag", "x", "1", "y", "2")).ok());
        check("input: type needs text", !in.run(Map.of("op", "type")).ok());
        check("input: key needs a key", !in.run(Map.of("op", "key")).ok());
        check("input: unknown op fails", !in.run(Map.of("op", "teleport")).ok());
    }
    public static void clipboard_roundTrip() {
        Tool clip = new ClipboardTool();
        check("clip: name + SAFE risk", clip.name().equals("clip") && clip.risk() == Tool.Risk.SAFE);
        check("clip: op required", !clip.run(Map.of()).ok());
        check("clip: copy needs text", !clip.run(Map.of("op", "copy")).ok());
        check("clip: unknown op fails", !clip.run(Map.of("op", "spin")).ok());
        // real round-trip only where pbcopy/pbpaste exist (macOS); saves + restores the real clipboard so
        // running the tests never clobbers what the user had copied.
        boolean mac = Proc.has("pbcopy") && Proc.has("pbpaste");
        if (mac) {
            String saved = clip.run(Map.of("op", "paste")).output();
            String probe = "vyom-clip-probe-" + System.nanoTime();
            check("clip: copy succeeds", clip.run(Map.of("op", "copy", "text", probe)).ok());
            check("clip: paste returns what was copied", probe.equals(clip.run(Map.of("op", "paste")).output()));
            // restore (skip if the original was the "empty" sentinel)
            if (saved != null && !saved.equals("(clipboard is empty)")) clip.run(Map.of("op", "copy", "text", saved));
        }
    }
    public static void download_guards() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-dl");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            Tool dl = new DownloadTool(access);
            check("download: name + WRITE risk (gated)", dl.name().equals("download") && dl.risk() == Tool.Risk.WRITE);
            check("download: url required", !dl.run(Map.of()).ok());
            check("download: rejects non-http scheme (before any network)",
                !dl.run(Map.of("url", "ftp://example.com/x")).ok());
            // a valid http url but a save path outside every allowed root is refused before touching the network
            ToolResult outside = dl.run(Map.of("url", "https://example.com/a.pdf", "path", "/etc/vyom-should-not-write"));
            check("download: refuses a save path outside allowed folders",
                !outside.ok() && outside.error().toLowerCase().contains("allowed folders"));
        } catch (Exception e) { check("download: no exception (" + e + ")", false); }
    }
    public static void screenshot_and_reminders_guards() {
        try {
            java.nio.file.Path work = java.nio.file.Files.createTempDirectory("vyom-shot");
            FileAccess access = new FileAccess();
            access.allow(work.toString());
            Tool shot = new ScreenshotTool(access);
            check("screenshot: name + WRITE risk", shot.name().equals("screenshot") && shot.risk() == Tool.Risk.WRITE);
            check("screenshot: path outside allowed folders refused",
                !shot.run(Map.of("path", "/etc/vyom-shot.png")).ok());
            check("screenshot: bad region shape rejected (before capture)",
                !shot.run(Map.of("path", work.resolve("a.png").toString(), "region", "1,2,3")).ok());
            check("screenshot: non-integer region rejected",
                !shot.run(Map.of("path", work.resolve("a.png").toString(), "region", "a,b,c,d")).ok());

            Tool rem = new RemindersTool();
            check("reminders: name + WRITE risk", rem.name().equals("reminders") && rem.risk() == Tool.Risk.WRITE);
            check("reminders: op required", !rem.run(Map.of()).ok());
            check("reminders: add needs text", !rem.run(Map.of("op", "add")).ok());
            check("reminders: bad due format rejected",
                !rem.run(Map.of("op", "add", "text", "pay rent", "due", "next tuesday")).ok());
            check("reminders: unknown op fails", !rem.run(Map.of("op", "snooze")).ok());
        } catch (Exception e) { check("screenshot/reminders: no exception (" + e + ")", false); }
    }
    public static void people_birthdays() {
        PeopleTool p = new PeopleTool();
        check("people: name + SAFE risk", p.name().equals("people") && p.risk() == Tool.Risk.SAFE);
        check("people: op required", !p.run(Map.of()).ok());
        check("people: find needs name", !p.run(Map.of("op", "find")).ok());

        java.util.List<String[]> b = PeopleTool.parseBirthdays("Mom\t9\t20\nRaj\t1\t3\nbad line\nNoDate\tx\ty\n");
        check("people: parses valid birthday rows only", b.size() == 2 && b.get(0)[0].equals("Mom"));

        java.time.LocalDate today = java.time.LocalDate.of(2026, 9, 14);
        check("people: days-until same-year birthday", PeopleTool.daysUntil(9, 20, today) == 6);
        check("people: today's birthday is 0 days", PeopleTool.daysUntil(9, 14, today) == 0);
        check("people: a passed birthday wraps to next year", PeopleTool.daysUntil(9, 1, today) > 300);
        check("people: leap-day birthday is safe", PeopleTool.daysUntil(2, 29, today) > 0);   // no throw, clamps

        java.util.List<String[]> up = PeopleTool.upcoming(b, 30, today);
        check("people: upcoming filters within window + soonest first",
            up.size() == 1 && up.get(0)[0].equals("Mom") && up.get(0)[2].equals("6"));
        check("people: today filter (0 days) excludes future", PeopleTool.upcoming(b, 0, today).isEmpty());

        String fs = PeopleTool.findScript("Yash \"x\"");
        check("people: findScript queries Contacts + escapes name",
            fs.contains("tell application \"Contacts\"") && fs.contains("Yash \\\"x\\\""));
    }
    public static void timeline_recordAndRecall() {
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("vyom-tl");
            Timeline tl = new Timeline(dir);
            long base = System.currentTimeMillis();
            tl.record(base,        "Safari", "ISRO Mars mission - Wikipedia");
            tl.record(base + 1000, "Safari", "ISRO Mars mission - Wikipedia");   // dup within heartbeat -> skipped
            tl.record(base + 2000, "Code",   "Timeline.java");
            tl.record(base + 3000, "Notes",  "Grocery list");
            check("timeline: dedup skips an unchanged sample", tl.size(2) == 3);
            check("timeline: search finds a page by title",
                tl.search("mars", 2).size() == 1 && tl.search("mars", 2).get(0)[1].equals("Safari"));
            check("timeline: search by app name", tl.search("notes", 2).size() == 1);
            check("timeline: recent is newest-first", tl.recent(1).get(0)[1].equals("Notes"));
            check("timeline: around finds the nearest sample", tl.around(base + 2000, 12).get(0)[1].equals("Code"));
            check("timeline: off by default", !tl.enabled());
            tl.setEnabled(true);
            check("timeline: enable persists to the dir", tl.enabled() && new Timeline(dir).enabled());
            check("timeline: clear wipes the logs", tl.clear() >= 1 && tl.size(2) == 0);
        } catch (Exception e) { check("timeline: no exception (" + e + ")", false); }
    }
    public static void timeline_parseWhen() {
        long now = java.time.LocalDateTime.of(2026, 9, 14, 20, 0)
            .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        var dt = java.time.Instant.ofEpochMilli(TimelineTool.parseWhen("3pm", now))
            .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        check("timeline: '3pm' -> 15:00 today", dt.getHour() == 15 && dt.getMinute() == 0 && dt.getDayOfMonth() == 14);
        var yd = java.time.Instant.ofEpochMilli(TimelineTool.parseWhen("yesterday 09:30", now))
            .atZone(java.time.ZoneId.systemDefault()).toLocalDateTime();
        check("timeline: 'yesterday 09:30' -> 13th 09:30", yd.getDayOfMonth() == 13 && yd.getHour() == 9 && yd.getMinute() == 30);
    }
    public static void scheduler_goalJobsAndSpecs() {
        // friendly cadence normalization
        check("sched: 'hourly' -> every 1h", "every 1h".equals(Scheduler.normalizeSpec("hourly")));
        check("sched: 'every morning' -> daily 08:00", "daily 08:00".equals(Scheduler.normalizeSpec("every morning")));
        check("sched: 'nightly' -> daily 21:00", "daily 21:00".equals(Scheduler.normalizeSpec("nightly")));
        check("sched: 'every day at 8am' -> daily 08:00", "daily 08:00".equals(Scheduler.normalizeSpec("every day at 8am")));
        check("sched: 'daily 07:30' passes through", "daily 07:30".equals(Scheduler.normalizeSpec("daily 07:30")));
        check("sched: garbage spec is still rejected by nextFrom", Scheduler.nextFrom(Scheduler.normalizeSpec("blah"), 0L) <= 0);

        // goal vs shell detection
        check("sched: goalOf reads a @goal command", "brief me".equals(Scheduler.goalOf("@goal brief me")));
        check("sched: goalOf null for a shell command", Scheduler.goalOf("echo hi") == null);

        // a goal-job fires through the runner, not the shell
        Scheduler s = new Scheduler();
        String[] fired = { null };
        s.setGoalRunner(g -> fired[0] = g);
        Scheduler.Job j = s.add("every morning", Scheduler.GOAL_PREFIX + "brief me on the news");
        check("sched: add returns a job with normalized spec", j != null && j.spec().equals("daily 08:00"));
        s.fire(j);
        try { Thread.sleep(150); } catch (InterruptedException ignored) {}   // runner fires on its own thread
        check("sched: goal-job routes to the goal runner", "brief me on the news".equals(fired[0]));
        s.remove(j.id());
    }
    public static void praman_citesSources() {
        String blob = "SEARCH RESULTS:\n"
                + "1. Mount Everest — Wikipedia\n   URL: https://en.wikipedia.org/wiki/Mount_Everest\n   8,849 m tall.\n\n"
                + "2. How tall is Everest? — Britannica\n   URL: https://www.britannica.com/place/Mount-Everest\n   The height…\n";
        // host extraction strips www.
        check("praman: host strips www", Praman.host("https://www.britannica.com/place/x").equals("britannica.com"));
        check("praman: host of a plain URL", Praman.host("https://en.wikipedia.org/wiki/Y").equals("en.wikipedia.org"));
        // only marked URLs are cited (a URL inside a snippet is ignored)
        check("praman: markedUrl reads a URL: line", "https://a.com/x".equals(Praman.markedUrl("   URL: https://a.com/x")));
        check("praman: markedUrl reads a PAGE: line", "https://a.com/y".equals(Praman.markedUrl("PAGE: https://a.com/y")));
        check("praman: markedUrl ignores a bare snippet URL", Praman.markedUrl("see https://a.com/z for more") == null);
        // titles come from the numbered result line above the URL
        java.util.List<String[]> src = Praman.sources(blob, 5);
        check("praman: extracts both sources", src.size() == 2);
        check("praman: source carries title + host",
                src.get(0)[0].contains("Mount Everest") && src.get(0)[1].equals("en.wikipedia.org"));
        // de-duplication: the same URL twice cites once
        String dup = "1. A\n   URL: https://a.com/p\n2. A again\n   URL: https://a.com/p\n";
        check("praman: de-duplicates the same URL", Praman.sources(dup, 5).size() == 1);
        // the citation line names the sources; a blob with no web sources yields nothing
        String cite = Praman.cite(blob, 3);
        check("praman: cite lists the sources", cite.contains("Sources:") && cite.contains("britannica.com"));
        check("praman: cite is empty without sources", Praman.cite("just a plain answer, no links here", 3).isEmpty());
        check("praman: cite respects the cap", Praman.sources(blob, 1).size() == 1);
    }
    public static void hetu_tracesLeadUp() {
        // newest-first, as Timeline.recent gives
        java.util.List<String> hist = java.util.List.of(
            "Zoom: standup", "VS Code: Hetu.java", "VS Code: Hetu.java", "Chrome: docs", "Mail: inbox");
        // lead-up to the latest: oldest->newest, consecutive repeats collapsed
        java.util.List<String> chain = Hetu.leadUp(hist, null, 4);
        check("hetu: chain is oldest->newest ending at latest",
            chain.get(chain.size() - 1).equals("Zoom: standup") && chain.get(0).equals("Mail: inbox"));
        check("hetu: consecutive repeats collapse", chain.stream().filter(s -> s.equals("VS Code: Hetu.java")).count() == 1);
        check("hetu: maxSteps caps the lead-up length", Hetu.leadUp(hist, null, 2).size() == 3);   // anchor + 2
        // anchored at a specific target: only what preceded it
        java.util.List<String> toDocs = Hetu.leadUp(hist, "docs", 4);
        check("hetu: target anchors the chain", toDocs.get(toDocs.size() - 1).equals("Chrome: docs"));
        check("hetu: chain to target excludes what came after", !toDocs.contains("Zoom: standup"));
        check("hetu: unknown target -> empty", Hetu.leadUp(hist, "nonexistent-xyz", 4).isEmpty());
        // phrasing is hedged and never claims causation
        String p = Hetu.phrase(chain);
        check("hetu: phrase names the target + is hedged",
            p.contains("Leading up to") && p.contains("not necessarily the cause") && p.contains("→"));
        check("hetu: no lead-up (single activity) -> empty phrase", Hetu.phrase(java.util.List.of("only one")).isEmpty());
        check("hetu: explain composes leadUp + phrase", !Hetu.explain(hist, null, 4).isEmpty());
    }
    public static void fault_recordsAndRenders() {
        // describe: type + message, or just type when there's no message
        check("fault: describe uses type + message",
            Fault.describe(new IllegalStateException("boom")).equals("IllegalStateException: boom"));
        check("fault: describe falls back to type when no message",
            Fault.describe(new NullPointerException()).equals("NullPointerException"));
        check("fault: describe handles null", Fault.describe(null).equals("unknown error"));
        // render: "<time>  <where> — <msg>" with the where + message present
        String r = Fault.render(new Fault.Entry(0L, "tool web.search", "timed out"));
        check("fault: render carries where + message", r.contains("tool web.search") && r.contains("timed out") && r.contains("—"));
    }
    public static void svaraj_dynamicAutonomy() {
        try {
            java.nio.file.Path t = java.nio.file.Files.createTempFile("vyom-svaraj-t", ".tsv");
            java.nio.file.Path a = java.nio.file.Files.createTempFile("vyom-svaraj-a", ".txt");
            t.toFile().deleteOnExit(); a.toFile().deleteOnExit();
            java.nio.file.Files.delete(t); java.nio.file.Files.delete(a);
            Svaraj s = new Svaraj(t, a);
            String benign = "{path=/tmp/x.txt}";
            // the reversible allowlist
            check("svaraj: fs.write is reversible", Svaraj.reversible("fs.write") && Svaraj.reversible("doc.create"));
            check("svaraj: email / shell are NOT reversible", !Svaraj.reversible("email") && !Svaraj.reversible("shell.run"));
            // untrusted -> never auto
            check("svaraj: an untrusted reversible write is not auto", !s.autoApprove("fs.write", Tool.Risk.WRITE, benign));
            // trust is earned at TRUST_AT approvals with zero denials
            s.recordApproval("fs.write"); s.recordApproval("fs.write");
            check("svaraj: not trusted before the threshold", !s.trusted("fs.write"));
            s.recordApproval("fs.write");
            check("svaraj: trusted at the threshold", s.trusted("fs.write"));
            check("svaraj: a trusted reversible low-risk write auto-approves", s.autoApprove("fs.write", Tool.Risk.WRITE, benign));
            // DANGEROUS is NEVER auto, no matter the trust
            s.recordApproval("shell.run"); s.recordApproval("shell.run"); s.recordApproval("shell.run"); s.recordApproval("shell.run");
            check("svaraj: DANGEROUS is never auto-approved", !s.autoApprove("shell.run", Tool.Risk.DANGEROUS, "ls"));
            // a non-reversible WRITE is NEVER auto, even when trusted
            s.recordApproval("email"); s.recordApproval("email"); s.recordApproval("email"); s.recordApproval("email");
            check("svaraj: a non-reversible write is never auto (even trusted)", !s.autoApprove("email", Tool.Risk.WRITE, "{to=x}"));
            // a SINGLE denial keeps a tool asking forever
            s.recordDenial("fs.write");
            check("svaraj: one denial revokes trust", !s.trusted("fs.write") && !s.autoApprove("fs.write", Tool.Risk.WRITE, benign));
            // persistence: earned trust survives a reload
            s.recordApproval("doc.create"); s.recordApproval("doc.create"); s.recordApproval("doc.create");
            check("svaraj: doc.create earned + auto", s.autoApprove("doc.create", Tool.Risk.WRITE, "{path=/tmp/d.txt}"));
            s.recordAuto("doc.create", "{path=/tmp/d.txt}");
            Svaraj reloaded = new Svaraj(t, a);
            check("svaraj: trust survives a reload", reloaded.trusted("doc.create")
                && reloaded.autoApprove("doc.create", Tool.Risk.WRITE, "{path=/tmp/d.txt}"));
            check("svaraj: a denied tool stays untrusted after reload", !reloaded.trusted("fs.write"));
            check("svaraj: the autonomous action is audited", !reloaded.recentAuto().isEmpty());
        } catch (Exception e) { check("svaraj: test threw " + e, false); }
    }
    public static void gate_alwaysAllowWriteOnly() {
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempFile("vyom-allow", ".txt");
            int[] calls = {0};
            Gate g = new Gate(new java.util.Scanner(""), f);
            g.setApprover((t, s) -> { calls[0]++; return Gate.Decision.ALLOW_ALWAYS; });
            Tool wtool = TestHelpers.simpleTool("wtool", Tool.Risk.WRITE);
            Step st = new Step("wtool", java.util.Map.of());
            check("gate: WRITE allow-always approves", g.approve(wtool, st));
            check("gate: not asked again after 'always'", g.approve(wtool, st) && calls[0] == 1);
            check("gate: 'always' persisted", g.alwaysAllowed().contains("wtool"));

            Gate g2 = new Gate(new java.util.Scanner(""), f);       // reload from the same file
            g2.setApprover((t, s) -> Gate.Decision.DENY);
            check("gate: persists across restart", g2.approve(wtool, st));
            g2.revokeAlways("wtool");
            check("gate: revoke makes it ask again (and deny sticks)", !g2.approve(wtool, st));

            int[] dcalls = {0};
            Gate g3 = new Gate(new java.util.Scanner(""), java.nio.file.Files.createTempFile("vyom-allow2", ".txt"));
            g3.setApprover((t, s) -> { dcalls[0]++; return Gate.Decision.ALLOW_ALWAYS; });
            Tool dtool = TestHelpers.simpleTool("dtool", Tool.Risk.DANGEROUS);
            g3.approve(dtool, new Step("dtool", java.util.Map.of()));
            g3.approve(dtool, new Step("dtool", java.util.Map.of()));
            check("gate: DANGEROUS re-asks even with 'always'", dcalls[0] == 2 && !g3.alwaysAllowed().contains("dtool"));
            check("gate: SAFE never asks", g3.approve(TestHelpers.simpleTool("s", Tool.Risk.SAFE), new Step("s", java.util.Map.of())) && dcalls[0] == 2);
        } catch (Exception e) { check("gate: no exception (" + e + ")", false); }
    }
    public static void gate_perRecipientSendTrust() {
        try {
            // own temp DIR so the sibling send-trust.txt is isolated per run (not shared via the temp dir)
            java.nio.file.Path f = java.nio.file.Files.createTempDirectory("vyom-gate").resolve("allowed.txt");
            int[] calls = {0};
            Gate g = new Gate(new java.util.Scanner(""), f);
            g.setApprover((t, s) -> { calls[0]++; return Gate.Decision.ALLOW_ONCE; });
            Tool commit = TestHelpers.simpleTool("desktop.commit", Tool.Risk.DANGEROUS);

            java.util.function.BiFunction<String,String,Step> send = (person, msg) ->
                new Step("desktop.commit", java.util.Map.of("action", "click Send", "recipient", person, "summary", "send message " + msg));

            check("send: first message to Priya asks", g.approve(commit, send.apply("Priya", "hi")) && calls[0] == 1);
            check("send: second message to Priya does NOT ask", g.approve(commit, send.apply("priya ", "again")) && calls[0] == 1);
            check("send: a different person (Mom) asks", g.approve(commit, send.apply("Mom", "hi")) && calls[0] == 2);
            check("send: trust persists across restart",
                new Gate(new java.util.Scanner(""), f).sendTrust().trusted("PRIYA"));

            // A non-send DANGEROUS action (delete) with no recipient still confirms every time.
            Step del = new Step("desktop.commit", java.util.Map.of("action", "click Delete", "summary", "delete the file"));
            g.approve(commit, del); g.approve(commit, del);
            check("send: delete still confirms every time (not a per-person send)", calls[0] == 4);

            // A recipient arg on a delete does NOT earn send-trust (guard: needs a send cue, not payment).
            check("send: recipient on a non-send is ignored",
                Gate.sendRecipient(new Step("x", java.util.Map.of("recipient", "Priya", "summary", "delete chat"))) == null);
            check("send: payment with a recipient is never a trusted send",
                Gate.sendRecipient(new Step("x", java.util.Map.of("recipient", "Store", "summary", "send payment - pay now"))) == null);
            check("send: a real message send is detected",
                "priya".equals(SendTrust.normalize(Gate.sendRecipient(new Step("x", java.util.Map.of("recipient", "Priya", "summary", "send a whatsapp message"))))));
        } catch (Exception e) { check("send-trust: no exception (" + e + ")", false); }
    }
    public static void uiTool_automationGuards() {
        UiTool ui = new UiTool();
        check("ui: name + WRITE risk (gated)", ui.name().equals("ui") && ui.risk() == Tool.Risk.WRITE);
        check("ui: op required", !ui.run(Map.of()).ok());
        check("ui: unknown op fails", !ui.run(Map.of("op", "levitate")).ok());
        check("ui: click needs app + target", !ui.run(Map.of("op", "click", "app", "WhatsApp")).ok());
        check("ui: type needs text", !ui.run(Map.of("op", "type")).ok());
        check("ui: key needs key", !ui.run(Map.of("op", "key")).ok());
        check("ui: menu needs app + path", !ui.run(Map.of("op", "menu", "app", "Mail")).ok());
        check("ui: setvalue needs app+target+value", !ui.run(Map.of("op", "setvalue", "app", "Mail", "target", "To")).ok());
        check("ui: unsupported key refused before running", !ui.run(Map.of("op", "key", "key", "florble")).ok());
        check("ui: launch needs app", !ui.run(Map.of("op", "launch")).ok());

        // background discipline: keystroke ops can't target a background app (deterministic, no osascript run)
        check("ui: type to a specific app in background is refused",
            !ui.run(Map.of("op", "type", "app", "WhatsApp", "text", "hi")).ok());
        check("ui: key to a specific app in background is refused",
            !ui.run(Map.of("op", "key", "app", "WhatsApp", "key", "return")).ok());
        // acting scripts do NOT foreground unless show=true; click uses AXPress so a background window works
        check("ui: click stays background by default (no frontmost)",
            !UiTool.clickScript("WhatsApp", "Send", false).contains("set frontmost to true"));
        check("ui: click foregrounds only when show=true",
            UiTool.clickScript("WhatsApp", "Send", true).contains("set frontmost to true"));
        check("ui: click presses via AXPress (works on a background window)",
            UiTool.clickScript("WhatsApp", "Send", false).contains("AXPress"));
        check("ui: setvalue stays background by default",
            !UiTool.setValueScript("Notes", "Body", "hi", false).contains("set frontmost to true"));

        // key parsing
        check("ui: return -> keystroke return", "keystroke return".equals(UiTool.keystrokeCmd("return")));
        check("ui: enter alias", "keystroke return".equals(UiTool.keystrokeCmd("Enter")));
        check("ui: esc -> key code 53", "key code 53".equals(UiTool.keystrokeCmd("esc")));
        check("ui: cmd+f has command modifier", UiTool.keystrokeCmd("cmd+f").contains("command down")
            && UiTool.keystrokeCmd("cmd+f").contains("\"f\""));
        check("ui: cmd+shift+n has both modifiers",
            UiTool.keystrokeCmd("cmd+shift+n").contains("command down")
            && UiTool.keystrokeCmd("cmd+shift+n").contains("shift down"));
        check("ui: bare letter types it", "keystroke \"a\"".equals(UiTool.keystrokeCmd("a")));
        check("ui: unknown key -> null", UiTool.keystrokeCmd("florb") == null);
        check("ui: modifier with no base -> null", UiTool.keystrokeCmd("cmd+") == null);
        check("ui: null key -> null", UiTool.keystrokeCmd(null) == null);

        // menu path shape
        String m = UiTool.menuScript("Mail", "File>New Message", false);
        check("ui: menuScript builds the menu-bar item", m != null && m.contains("menu bar item \"File\""));
        check("ui: menuScript clicks the leaf item", m != null && m.contains("click menu item \"New Message\""));
        check("ui: single-segment path rejected", UiTool.menuScript("Mail", "File", false) == null);
        String m3 = UiTool.menuScript("App", "Edit>Find>Find Next", false);
        check("ui: 3-level path walks the submenu", m3 != null && m3.contains("tell menu item \"Find\""));

        // injection-safety: a quote in user text must be ESCAPED inside the AppleScript literal, never break out
        String click = UiTool.clickScript("WhatsApp", "he\"llo", false);
        check("ui: click target quote is escaped", click.contains("he\\\"llo") && !click.contains("\"he\"llo\""));
        String type = UiTool.typeScript("WhatsApp", "hi \"there\"; do evil");
        check("ui: typed text quotes are escaped", type.contains("hi \\\"there\\\"; do evil"));
        String setv = UiTool.setValueScript("Notes", "Body", "a\"b", false);
        check("ui: setvalue value quote escaped", setv.contains("a\\\"b"));
    }
    public static void toolVocab_registeredToolsAreParseable() {
        Backends be = new Backends(); be.add(new LocalBackend());
        Registry reg = new Registry();
        // a tool whose name is NOT in the static KNOWN_TOOLS seed - the exact case that used to be dropped
        reg.register(SelfTool.build("zz-custom", "write", "d", "echo {x}", be));
        // constructing the planner syncs parse()'s vocab to the live registry
        AiPlanner planner = new AiPlanner(reg, null, null, null, null, null);
        check("vocab: a non-seed registered tool is parseable after construction",
            TestHelpers.firstIs(AiPlanner.parse("zz-custom | x=1"), "zz-custom", "x", "1"));

        // now register a tool AFTER the planner was built (this is what tool.create does at runtime) ...
        reg.register(SelfTool.build("yy-late", "write", "d", "echo {y}", be));
        // ... and after the sync that every live parse entry point (plan/nextAction/recoverStep) performs,
        // the runtime tool is recognised - it is no longer silently dropped.
        planner.syncVocab();
        check("vocab: a tool registered AFTER the planner is parseable once vocab is synced",
            TestHelpers.firstIs(AiPlanner.parse("yy-late | y=2"), "yy-late", "y", "2"));
    }
    public static void embeddings_cosine() {
        float[] a = {1, 0, 0}, b = {1, 0, 0}, c = {0, 1, 0}, d = {2, 0, 0};
        check("cosine: identical vectors = 1", Math.abs(Embeddings.cosine(a, b) - 1.0) < 1e-6);
        check("cosine: orthogonal vectors = 0", Math.abs(Embeddings.cosine(a, c)) < 1e-6);
        check("cosine: same direction (scaled) = 1", Math.abs(Embeddings.cosine(a, d) - 1.0) < 1e-6);
        check("cosine: length mismatch -> 0", Embeddings.cosine(a, new float[]{1, 0}) == 0);
        check("cosine: null -> 0", Embeddings.cosine(a, null) == 0);
        check("cosine: zero vector -> 0", Embeddings.cosine(a, new float[]{0, 0, 0}) == 0);
    }
}
