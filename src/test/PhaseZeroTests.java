/**
 * Phase 0 — Freshness Contract (docs/BRAIN-ROADMAP.md §B.1, Phase 0) tests.
 *
 * Research anchors: P2 "never serve a stale percept as 'now'" (00-synthesis §2); Part 10 (insula —
 * present-moment, as_of-stamped); Part 08 (memory answers what WAS, perception answers what IS);
 * Part 05 (greeting = reflex, skips enrichment). Verify-first: these ship before the answer-path wiring.
 */
public class PhaseZeroTests {
    private static void check(String name, boolean ok) { TestRunner.check(name, ok); }

    /** Deliverable 1 — the Fresh<T> datum. P2: a reading always knows its age; a bare stale "now" is
     *  not expressible. */
    public static void fresh_contract() {
        long now = System.currentTimeMillis();
        Fresh<String> f = new Fresh<>("82%", now - 20_000, now, "pmset", 0.9);
        check("fresh: ageMs reflects tSensed", f.ageMs() >= 20_000 && f.ageMs() < 25_000);
        check("fresh: stale past its horizon (15s)", f.stale(15_000));
        check("fresh: not stale inside a wide horizon (60s)", !f.stale(60_000));
        check("fresh: a value is present", f.present());

        Fresh<String> none = Fresh.none("pmset");
        check("fresh: none() has no reading", !none.present());
        check("fresh: none() is never 'present' to a use site", none.value() == null);

        Fresh<String> fresh = Fresh.now("online", "net", 1.0);
        check("fresh: now() is brand new", !fresh.stale(1_000));
        check("fresh: now() stamps tSensed==tReceived", fresh.tSensed() == fresh.tReceived());

        Fresh<String> at = Fresh.at("evening", now - 5_000, "clock", 1.0);
        check("fresh: at() preserves the sensed moment", at.tSensed() == now - 5_000);
        check("fresh: at() received-now >= sensed", at.tReceived() >= at.tSensed());

        // change-detection primitive (P1): report on change, not steady state
        Fresh<String> cur = new Fresh<>("83%", now, now, "pmset", 0.9);
        check("fresh: changedFrom detects a change", cur.changedFrom("82%"));
        check("fresh: changedFrom is quiet on steady state", !cur.changedFrom("83%"));
        check("fresh: changedFrom treats first-read (null prior) as news", cur.changedFrom(null));
        check("fresh: a no-reading is not 'news' vs null", !Fresh.<String>none("x").changedFrom(null));
    }

    /** Deliverable 2 — Jagat per-field freshness. P2 + Part 10/08: the three legal moves (refresh / label /
     *  omit) and NEVER a bare stale "now". */
    public static void jagat_freshness() {
        long now = System.currentTimeMillis();

        // fieldDisplay: current -> as-is; stale-but-usable -> labelled with age; absent/ancient -> omitted
        Fresh<String> fresh = Fresh.at("82% (charging)", now, "pmset", 0.9);
        check("jagat: a current field is shown as-is (no label)",
                Jagat.fieldDisplay(fresh, Jagat.BATTERY_HZ).equals("82% (charging)"));
        Fresh<String> stale = Fresh.at("82% (charging)", now - 3 * 60_000, "pmset", 0.9);
        check("jagat: a stale field is labelled with its age, never bare 'now'",
                Jagat.fieldDisplay(stale, Jagat.BATTERY_HZ).equals("82% (charging) (as of 3 min ago)"));
        Fresh<String> ancient = Fresh.at("82%", now - (Jagat.HARD + 60_000), "pmset", 0.9);
        check("jagat: past the hard horizon a field decays to empty (omit)",
                Jagat.fieldDisplay(ancient, Jagat.BATTERY_HZ).isEmpty());
        check("jagat: a no-reading field is omitted", Jagat.fieldDisplay(Fresh.none("pmset"), Jagat.BATTERY_HZ).isEmpty());
        check("jagat: a within-horizon-but-aged field is still current (app 20s < 30s hz)",
                Jagat.fieldDisplay(Fresh.at("VS Code", now - 20_000, "frontApp", 0.9), Jagat.APP_HZ).equals("VS Code"));

        // asOf labels — always "(as of …)", never a bare current claim
        check("jagat: asOf < 1 min reads 'moments ago'", Jagat.asOf(30_000).equals(" (as of moments ago)"));
        check("jagat: asOf minutes", Jagat.asOf(5 * 60_000).equals(" (as of 5 min ago)"));
        check("jagat: asOf hours", Jagat.asOf(2 * 3_600_000).equals(" (as of 2 h ago)"));

        // onlineDisplay: current vs labelled vs omitted
        check("jagat: fresh online shows 'online'", Jagat.onlineDisplay(Fresh.at(true, now, "router", 0.9)).equals("online"));
        check("jagat: fresh offline shows 'offline'", Jagat.onlineDisplay(Fresh.at(false, now, "router", 0.9)).equals("offline"));
        check("jagat: stale online is labelled",
                Jagat.onlineDisplay(Fresh.at(true, now - 2 * 60_000, "router", 0.9)).equals("online (as of 2 min ago)"));
        check("jagat: unknown online omitted", Jagat.onlineDisplay(Fresh.<Boolean>none("router")).isEmpty());

        // power-question detector drives refresh-on-demand
        check("jagat: 'am i charging?' is a power question", Jagat.isPowerQuestion("am I charging?"));
        check("jagat: 'what's my battery' is a power question", Jagat.isPowerQuestion("what's my battery level"));
        check("jagat: 'plugged in?' is a power question", Jagat.isPowerQuestion("is it plugged in"));
        check("jagat: an ordinary question is NOT a power question", !Jagat.isPowerQuestion("explain quicksort"));

        // renderResolved: the only renderer the answer path uses — stale battery is labelled, never bare
        String staleLine = Jagat.renderResolved(stale, Fresh.at("VS Code", now, "frontApp", 0.9),
                Fresh.at(true, now, "router", 0.9), java.time.LocalDateTime.of(2026, 1, 6, 20, 14));
        check("jagat: renderResolved keeps the live-time frame", staleLine.startsWith("(Right now: Tuesday evening, 8:14 PM"));
        check("jagat: renderResolved labels a stale battery", staleLine.contains("battery 82% (charging) (as of 3 min ago)"));
        check("jagat: renderResolved shows a fresh app plainly", staleLine.contains("in VS Code") && !staleLine.contains("VS Code (as of"));
        String ancientLine = Jagat.renderResolved(ancient, Fresh.none("frontApp"), Fresh.<Boolean>none("router"),
                java.time.LocalDateTime.of(2026, 1, 6, 20, 14));
        check("jagat: renderResolved OMITS an ancient battery (never a stale 'now')",
                !ancientLine.contains("battery") && ancientLine.equals("(Right now: Tuesday evening, 8:14 PM.)"));

        // change-detection (P1) through the live singleton, via the test seam. Order-robust: establish a
        // baseline with forPrompt(), then assert the steady→no-change and changed→news transitions.
        try {
            Jagat.I.injectForTest(new Jagat.Snapshot(now, "9:14 PM", "Tuesday", "evening", "VS Code", "82%", true));
            Jagat.I.forPrompt();                               // records last-reported (baseline)
            Jagat.I.injectForTest(new Jagat.Snapshot(now, "9:14 PM", "Tuesday", "evening", "VS Code", "82%", true));
            check("jagat: steady state reports NO change", Jagat.I.delta().isEmpty());
            Jagat.I.injectForTest(new Jagat.Snapshot(now, "9:14 PM", "Tuesday", "evening", "VS Code", "80%", true));
            check("jagat: a changed battery is the only news", Jagat.I.delta().equals(java.util.List.of("battery 80%")));
        } finally {
            Jagat.I.injectForTest(null);                       // never leak test state into other suites
        }
    }

    /** Deliverable 3 — widened reflex / greeting detector. P4 (default-closed) + Part 05 (a greeting is a
     *  reflex that skips enrichment). The exact "hii"/"heya"/elongation cases that used to miss. */
    public static void reflex_detector() {
        // the bug case + its siblings now count as greetings (loose / elongation / typo)
        check("reflex: 'hii' is a greeting", FastRouter.isGreeting("hii"));
        check("reflex: 'heyy' is a greeting", FastRouter.isGreeting("heyy"));
        check("reflex: 'helloo' is a greeting", FastRouter.isGreeting("helloo"));
        check("reflex: 'yooo' is a greeting", FastRouter.isGreeting("yooo"));
        check("reflex: 'heya' is a greeting", FastRouter.isGreeting("heya"));
        check("reflex: 'hi!' is a greeting", FastRouter.isGreeting("hi!"));
        check("reflex: 'hii there' is a greeting", FastRouter.isGreeting("hii there"));
        // the exact list still works
        check("reflex: 'hello' is a greeting", FastRouter.isGreeting("hello"));
        check("reflex: 'good morning' is a greeting", FastRouter.isGreeting("good morning"));
        check("reflex: 'how are you' is a greeting", FastRouter.isGreeting("how are you"));

        // NOT greetings — must not swallow real words that merely start with greeting letters
        check("reflex: 'history of rome' is NOT a greeting", !FastRouter.isGreeting("history of rome"));
        check("reflex: 'his' is NOT a greeting", !FastRouter.isGreeting("his"));
        check("reflex: 'hidden' is NOT a greeting", !FastRouter.isGreeting("hidden"));
        check("reflex: 'supper plans' is NOT a greeting", !FastRouter.isGreeting("supper plans"));
        check("reflex: 'yoga routine' is NOT a greeting", !FastRouter.isGreeting("yoga routine"));
        check("reflex: an empty string is NOT a greeting", !FastRouter.isGreeting(""));

        // collapseRuns primitive
        check("reflex: collapseRuns('hiii')='hi'", FastRouter.collapseRuns("hiii").equals("hi"));
        check("reflex: collapseRuns('hello')='helo'", FastRouter.collapseRuns("hello").equals("helo"));

        // the reflex now routes to the lite path AND the fast tier
        check("reflex: 'hii' is casual chat (skips enrichment)", FastRouter.isCasualChat("hii"));
        check("reflex: 'hii' routes to the SIMPLE fast tier", FastRouter.complexity("hii") == FastRouter.Complexity.SIMPLE);
        // but a greeting carrying a real lookup is NOT casual (correctness over speed)
        check("reflex: 'hii what's the latest news' is NOT casual", !FastRouter.isCasualChat("hii what's the latest news"));
    }

    /** Deliverable 4 — strip live values from cached answers. Part 08 "memory answers what WAS; perception
     *  answers what IS" + the frozen-replay rule (P2): a reflex / plan cache never replays a live world value. */
    public static void frozen_replay() {
        // the perception-question predicate — "what IS" questions
        check("cache: 'am i charging?' is a live-state question", Jagat.isLiveStateQuestion("am I charging?"));
        check("cache: 'what time is it' is a live-state question", Jagat.isLiveStateQuestion("what time is it"));
        check("cache: 'am i online' is a live-state question", Jagat.isLiveStateQuestion("am I online right now"));
        check("cache: 'which app am i in' is a live-state question", Jagat.isLiveStateQuestion("which app am i in"));
        // but a stable concept question stays cacheable
        check("cache: 'how does the internet work' is NOT live-state", !Jagat.isLiveStateQuestion("how does the internet work"));
        check("cache: 'what is a battery' is NOT live-state", !Jagat.isLiveStateQuestion("what is a battery made of"));

        // answer-side guard — an answer that embeds a live value is never settled
        check("cache: an answer with the ambient line embeds a live value",
                Jagat.embedsLiveValue("(Right now: Tuesday evening, 8:14 PM — battery 82% (charging).)"));
        check("cache: a bare battery-charging reading embeds a live value", Jagat.embedsLiveValue("You're at 82% (charging)."));
        check("cache: an ordinary answer embeds no live value", !Jagat.embedsLiveValue("Paris is the capital of France."));

        // Pratibha: a perception question is never settled nor recalled as a reflex
        try {
            java.nio.file.Path d = java.nio.file.Files.createTempDirectory("vyom-pratibha-fresh");
            Pratibha p = new Pratibha(d);
            p.learn("am I charging right now", "Yes, 82% (charging).");
            check("pratibha: a live-state question is not cached", p.recall("am I charging right now") == null);
            check("pratibha: a live-state question store stays empty", p.size() == 0);
            // a live-value answer to an otherwise-stable question is also refused
            p.learn("summarize my machine status please", "(Right now: Tuesday evening — battery 80% (charging).)");
            check("pratibha: an answer embedding a live value is not cached", p.size() == 0);
            // a genuinely stable Q&A still caches as before (regression guard)
            p.learn("what is the capital of france", "Paris.");
            check("pratibha: a stable fact still becomes a reflex", "Paris.".equals(p.recall("what is the capital of france")));
        } catch (Exception e) {
            check("pratibha: frozen-replay test threw: " + e, false);
        }

        // PlanCache: a perception goal is never replayed from a remembered plan
        try {
            java.nio.file.Path f = java.nio.file.Files.createTempDirectory("vyom-plancache-fresh").resolve("pc.txt");
            PlanCache pc = new PlanCache(f);
            java.util.List<Step> plan = java.util.List.of(new Step("sys.battery", new java.util.LinkedHashMap<String,Object>()));
            pc.reinforce("am I charging", plan);
            check("plancache: a live-state goal is not learned", pc.size() == 0);
            check("plancache: a live-state goal is never replayed", pc.get("am I charging") == null);
            // an ordinary task still caches + replays (regression guard)
            pc.reinforce("open my notes app", plan);
            check("plancache: an ordinary goal is still cached", pc.get("open my notes app") != null);
        } catch (Exception e) {
            check("plancache: frozen-replay test threw: " + e, false);
        }
    }
}
