/**
 * SPEED-AND-MULTIMODAL-ROADMAP A0 — the per-turn stage profile ({@link TurnLap}). Instrumentation only, so the
 * contract proven here is: (1) the TURN line carries total / ttft / first-visible / route + every stage as ms/count
 * in a fixed order; (2) the turn lifecycle nests (a correction re-run is the same turn — one line, emitted at the
 * outermost end); (3) every entry point is a null-safe no-op outside a turn and can never throw into the answer path;
 * (4) the first-visible seam fires through the real SpeakStream sink wrapper. Deterministic: no network, no clock
 * assertions beyond "present / absent".
 */
public class SpeedA0Tests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    // ---- (1) the formatter: deterministic, given a fixed t0/now ----
    static void lineFormatsStagesInOrder() {
        TurnLap.Turn t = new TurnLap.Turn(0L);
        t.add("answer", 2_300_000_000L);
        t.add("plan", 1_000_000_000L);
        t.add("steps", 400_000_000L);
        t.add("steps", 600_000_000L);
        t.add("zzz-custom", 5_000_000L);
        t.firstTokenNs.set(1_200_000_000L);
        t.route.set("planned");
        String l = t.line(5_000_000_000L);
        check("a0 line: starts with TURN total", l.startsWith("TURN total=5000ms"));
        check("a0 line: ttft relative to turn start", l.contains(" ttft=1200ms"));
        check("a0 line: first '-' when no sink saw output", l.contains(" first=-"));
        check("a0 line: route carried", l.contains(" route=planned"));
        check("a0 line: stage accumulates ms/count", l.contains(" steps=1000ms/2"));
        check("a0 line: turn stages before ask sub-stages (plan < steps < answer)",
              l.indexOf(" plan=") < l.indexOf(" steps=") && l.indexOf(" steps=") < l.indexOf(" answer="));
        check("a0 line: unknown stage appended after the known ones", l.indexOf(" zzz-custom=5ms/1") > l.indexOf(" answer="));
        check("a0 line: absent stages are omitted", !l.contains(" debate=") && !l.contains(" verify="));
    }

    static void negativeDurationsClampToZero() {
        TurnLap.Turn t = new TurnLap.Turn(1_000_000_000L);
        t.add("plan", -50_000_000L);
        String l = t.line(0L);   // a clock that went "backwards" must still format sanely
        check("a0 clamp: negative stage → 0ms", l.contains(" plan=0ms/1"));
        check("a0 clamp: negative total → 0ms", l.startsWith("TURN total=0ms"));
    }

    // ---- (2) lifecycle: begin/end, nesting, route first-wins ----
    static void lifecycleEmitsOnceAtOutermostEnd() {
        drain();
        TurnLap.begin();
        check("a0 life: active after begin", TurnLap.active());
        TurnLap.route("planned");
        TurnLap.route("fast");                 // a nested sub-run must not overwrite the turn's route
        long m = TurnLap.mark();
        TurnLap.add("plan", m);
        TurnLap.begin();                       // a correction re-run → the SAME turn
        TurnLap.add("answer", TurnLap.mark());
        String before = TurnLap.last();
        TurnLap.end();                         // inner end: no line yet
        check("a0 life: inner end does not emit", TurnLap.last() == before && TurnLap.active());
        TurnLap.end();                         // outer end: one line
        String l = TurnLap.last();
        check("a0 life: outer end emits a TURN line", l != null && l.startsWith("TURN total=") && l != before);
        check("a0 life: route first-wins", l != null && l.contains(" route=planned"));
        check("a0 life: both nested stages folded into one line", l != null && l.contains(" plan=") && l.contains(" answer="));
        check("a0 life: inactive after the turn", !TurnLap.active());
    }

    static void routeDefaultsToDashForReflexTurns() {
        drain();
        TurnLap.begin();
        TurnLap.end();
        check("a0 life: a reflex/built-in turn (no plan chosen) shows route=-", TurnLap.last().contains(" route=-"));
    }

    // ---- (3) safety: never throws, no-op outside a turn ----
    static void entryPointsAreSafeOutsideATurn() {
        drain();
        String before = TurnLap.last();
        boolean threw = false;
        try {
            TurnLap.add("plan", TurnLap.mark());
            TurnLap.add(null, 0L);
            TurnLap.route(null);
            TurnLap.route("fast");
            TurnLap.firstToken();
            TurnLap.firstVisible();
            TurnLap.end();                     // a close with no open turn
            TurnLap.end();
        } catch (Throwable e) { threw = true; }
        check("a0 safe: no entry point throws outside a turn", !threw);
        check("a0 safe: nothing emitted outside a turn", TurnLap.last() == before);
        check("a0 safe: still inactive", !TurnLap.active());
    }

    static void nullStageInsideATurnIsIgnored() {
        drain();
        TurnLap.begin();
        boolean threw = false;
        try { TurnLap.add(null, TurnLap.mark()); TurnLap.route(null); } catch (Throwable e) { threw = true; }
        TurnLap.end();
        check("a0 safe: null stage/route inside a turn doesn't throw", !threw);
        check("a0 safe: null route leaves '-'", TurnLap.last().contains(" route=-"));
    }

    static void faultedTurnStillEmits() {
        // the engine wraps guardTurn in begin/end exactly like this — a faulting turn body must still close the turn
        drain();
        TurnLap.begin();
        String out;
        try {
            out = VyomEngine.guardTurn("x", new VyomEngine.TurnBody() {
                public String run() throws Exception { TurnLap.add("plan", TurnLap.mark()); throw new IllegalStateException("boom"); }
            });
        } finally { TurnLap.end(); }
        check("a0 fault: guardTurn still degrades honestly (answer path unchanged)", VyomEngine.degradedTurnMessage().equals(out));
        check("a0 fault: the faulted turn still emits its TURN line", TurnLap.last() != null && TurnLap.last().contains(" plan=") && !TurnLap.active());
    }

    // ---- (4) first-visible through the real SpeakStream sink wrapper ----
    static void firstVisibleFiresThroughTheSink() {
        drain();
        final StringBuilder got = new StringBuilder();
        SpeakStream.set(new java.util.function.Consumer<String>() {
            public void accept(String s) { got.append(s); }
        });
        try {
            TurnLap.begin();
            SpeakStream.current().accept("Hello");
            SpeakStream.current().accept("Hello there");
            TurnLap.end();
        } finally { SpeakStream.clear(); }
        String l = TurnLap.last();
        check("a0 sink: the wrapped sink still delivers every partial (byte-parity)", "HelloHello there".equals(got.toString()));
        check("a0 sink: first-visible recorded", l != null && !l.contains(" first=-") && l.contains(" first="));
        check("a0 sink: no model token → ttft stays '-'", l != null && l.contains(" ttft=-"));
        SpeakStream.set(null);
        check("a0 sink: set(null) still clears the sink", SpeakStream.current() == null);
    }

    /** close any turn a previous (failed) test may have left open, so each test starts clean. */
    private static void drain() { for (int i = 0; i < 16 && TurnLap.active(); i++) TurnLap.end(); }
}
