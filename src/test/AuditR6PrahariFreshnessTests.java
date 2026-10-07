import java.util.concurrent.atomic.AtomicLong;

/**
 * BRAIN-AUDIT residual <b>R6 (Prahari)</b> (LOW) — the health sentinel was off the Freshness Contract. BRAIN-ROADMAP §B.1
 * names it explicitly ("Applies to: Jagat (all fields), <b>Prahari</b>, …"; horizon table: "health (Prahari) ~60 s"),
 * yet its read-outs carried no age: the HUD chip line {@code summary()} asserted "clouds 1/2 · ollama up" as current
 * however old the last check was (a stalled or stopped watchdog froze it), claimed "ollama up" before anything had been
 * probed, and {@code ok()} kept a frozen DOWN alarm lit forever.
 *
 * <p>A DETERMINISTIC INTEGRATION test on the real {@link Prahari}: health is driven through {@code observe(...)} — the
 * same real-call signal the router sends after every model call — and published exactly as a background cycle ends,
 * with an injected clock so the reading's age is controlled. The routing advice ({@code usable}) is pinned too: it is
 * deliberately NOT aged out (see the note in {@code Prahari}).
 */
public class AuditR6PrahariFreshnessTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void r6_prahari_health_readouts_carry_their_age() {
        AtomicLong t = new AtomicLong(1_000_000_000L);
        Prahari p = new Prahari(null, t::get);

        String before = p.summary();
        check("r6: before any check, the chip does NOT claim 'ollama up' (no reading → omit) — got: " + before,
                !before.contains("ollama up"));

        for (int i = 0; i < 3; i++) p.observe("groq", true, 300);       // healthy real calls
        for (int i = 0; i < 3; i++) p.observe("gemini", false, 0);      // 3 real failures → DOWN
        p.publishForTest();                                             // a background cycle ends: publish
        String fresh = p.summary();
        check("r6: a fresh reading is stated plainly — got: " + fresh, fresh.equals("clouds 1/2 · ollama up"));
        check("r6: a fresh DOWN lights the alarm", !p.ok());

        t.addAndGet(3 * 60_000L);                                       // the watchdog goes silent for 3 min
        String stale = p.summary();
        check("r6: a 3-min-old reading is LABELLED with its age, not asserted as now — got: " + stale,
                stale.contains("clouds 1/2") && stale.contains("(as of 3 min ago)"));

        t.addAndGet(8 * 60_000L);                                       // 11 min of silence: past the hard horizon
        String ancient = p.summary();
        check("r6: an 11-min-old reading is OMITTED (health unknown), never re-asserted — got: " + ancient,
                !ancient.contains("clouds 1/2") && !ancient.contains("ollama up") && ancient.contains("unknown"));
        check("r6: a frozen DOWN no longer keeps the alarm lit once the reading has decayed", p.ok());
        Fresh<java.util.Map<String, Prahari.Health>> h = p.health();
        check("r6: the health view is an aged datum (Fresh) whose age is the real 11 min since the last check",
                h.present() && h.source().equals("prahari") && h.tSensed() == 1_000_000_000L
                && h.value().size() == 2);

        check("r6: routing advice is NOT aged out — a DOWN model stays avoided until real evidence recovers it",
                !p.usable("gemini") && p.usable("groq"));
    }
}
