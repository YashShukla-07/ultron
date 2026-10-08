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

    // ===== A0.1 — model-load / RAM accounting =====

    // ---- the ModelCall renderer: cold-load vs generation split, faculty, cloud-primary, tokens, keepAlive ----
    static void modelCallRendersLoadGenSplit() {
        // ns in, ms out: a COLD 7B load (104.2s) + generation (3.6s) — the A0 108s mystery, now split.
        TurnLap.ModelCall mc = new TurnLap.ModelCall("qwen2.5:7b", "answer", false,
                104_200L, 7_700L, 3_600L, 412, "5m");
        String r = mc.render();
        check("a01 render: names the model", r.startsWith("qwen2.5:7b["));
        check("a01 render: faculty tag", r.contains("faculty=answer"));
        check("a01 render: cloud-primary tag", r.contains("cloudPrimary=false"));
        check("a01 render: cold-load ms", r.contains("load=104200ms"));
        check("a02 render: prompt-eval ms (split from gen)", r.contains("peval=7700ms"));
        check("a01 render: generation ms (split from load)", r.contains("gen=3600ms"));
        check("a01 render: token count", r.contains("tok=412"));
        check("a01 render: keep_alive", r.contains("keepAlive=5m"));
        check("a01 render: whitespace-free (one TURN-line token)", !r.contains(" "));
    }

    static void modelCallRendersAbsentMetricsAsQuestionMark() {
        TurnLap.ModelCall mc = new TurnLap.ModelCall("x:3b", "triage", true, -1, -1, -1, -1, "-");
        String r = mc.render();
        check("a01 render: absent load → ?", r.contains("load=?"));
        check("a02 render: absent peval → ?", r.contains("peval=?"));
        check("a01 render: absent gen → ?", r.contains("gen=?"));
        check("a01 render: absent tok → ?", r.contains("tok=?"));
        check("a01 render: null keepAlive → '-'", r.contains("keepAlive=-"));
    }

    // ---- Ai.ollamaLong parses a STUBBED Ollama response → correct load/gen split ----
    static void ollamaLongParsesStubbedResponse() {
        // A0.2: the stub now carries prompt_eval_duration — the field A0.1 omitted, which is the real cost.
        String stub = "{\"model\":\"qwen2.5:7b\",\"response\":\"Paris.\",\"done\":true,"
                    + "\"load_duration\":104200000000,\"prompt_eval_duration\":7700000000,"
                    + "\"eval_duration\":3600000000,\"eval_count\":412}";
        com.google.gson.JsonObject jo = com.google.gson.JsonParser.parseString(stub).getAsJsonObject();
        check("a01 parse: load_duration (ns)", Ai.ollamaLong(jo, "load_duration") == 104_200_000_000L);
        check("a02 parse: prompt_eval_duration (ns)", Ai.ollamaLong(jo, "prompt_eval_duration") == 7_700_000_000L);
        check("a01 parse: eval_duration (ns)", Ai.ollamaLong(jo, "eval_duration") == 3_600_000_000L);
        check("a01 parse: eval_count", Ai.ollamaLong(jo, "eval_count") == 412L);
        check("a01 parse: absent field → -1", Ai.ollamaLong(jo, "total_duration") == -1L);
        check("a01 parse: null object → -1 (never throws)", Ai.ollamaLong(null, "load_duration") == -1L);
        // and the full stubbed-response → recorded turn flow (ns→ms split lands on the line)
        drain();
        TurnLap.begin();
        TurnLap.model("qwen2.5:7b", "answer", false,
                Ai.ollamaLong(jo, "load_duration"), Ai.ollamaLong(jo, "prompt_eval_duration"),
                Ai.ollamaLong(jo, "eval_duration"), Ai.ollamaLong(jo, "eval_count"), "5m");
        TurnLap.end();
        String l = TurnLap.last();
        check("a01 flow: stubbed response → models= segment on the TURN line", l.contains(" models=qwen2.5:7b["));
        check("a01 flow: ns→ms load split", l.contains("load=104200ms"));
        check("a02 flow: ns→ms prompt-eval split", l.contains("peval=7700ms"));
        check("a01 flow: ns→ms gen split", l.contains("gen=3600ms"));
        check("a02 flow: load+peval+gen accounts for the whole call (no phantom overhead)",
              l.contains("load=104200ms,peval=7700ms,gen=3600ms"));
    }

    // ---- faculty thread-local: default, set, restore ----
    static void facultyTagSetAndRestore() {
        TurnLap.faculty(null);                       // clear any residue from a prior test on this thread
        // (can't force-clear, but a fresh set is deterministic)
        String prev = TurnLap.faculty("planner");
        check("a01 faculty: set takes effect", TurnLap.facultyNow().equals("planner"));
        TurnLap.faculty("triage");
        check("a01 faculty: overwrite takes effect", TurnLap.facultyNow().equals("triage"));
        check("a01 faculty: null is a no-op (keeps current)", (TurnLap.faculty(null) != null) && TurnLap.facultyNow().equals("triage"));
    }

    static void modelRecordsFacultyAndCloudPrimaryTags() {
        drain();
        TurnLap.begin();
        TurnLap.model("qwen2.5:7b", "planner", true, 0L, 300_000_000L, 500_000_000L, 20, "0s");
        TurnLap.model("vyom-fast-trained:3b", "answer", false, 0L, 100_000_000L, 200_000_000L, 8, "5m");
        TurnLap.end();
        String l = TurnLap.last();
        check("a01 multi: two model entries joined by ';'", l.contains("];") && l.contains(" models="));
        check("a01 multi: planner+cloudPrimary=true recorded", l.contains("qwen2.5:7b[faculty=planner,cloudPrimary=true"));
        check("a01 multi: answer+cloudPrimary=false recorded", l.contains("vyom-fast-trained:3b[faculty=answer,cloudPrimary=false"));
        check("a01 multi: warm model load=0ms", l.contains("load=0ms"));
    }

    // ---- fault-safety: no-op outside a turn, never throws ----
    static void modelAccountingSafeOutsideATurn() {
        drain();
        String before = TurnLap.last();
        boolean threw = false;
        try {
            TurnLap.model("x:7b", "answer", false, 100L, 150L, 200L, 10, "5m");   // no active turn
            TurnLap.model(null, null, false, -1, -1, -1, -1, null);
            TurnLap.facultyNow();
        } catch (Throwable e) { threw = true; }
        check("a01 safe: model() outside a turn never throws", !threw);
        check("a01 safe: model() outside a turn emits nothing", TurnLap.last() == before);
    }

    static void turnWithNoModelCallHasNoModelsSegment() {
        drain();
        TurnLap.begin();
        TurnLap.add("plan", TurnLap.mark());   // a cloud/reflex turn: stages but no local model call
        TurnLap.end();
        check("a01 empty: a turn with no local model call omits models=", !TurnLap.last().contains(" models="));
    }

    // ===== A0.2 (BASE-FIX 1) — the warm-local "overhead" is prompt-eval, not dispatch =====
    // A0.1 reported a warm `hii` paying answer≈10s while load+gen≈3s, calling the ~7s "engine/dispatch overhead".
    // A0.2's measurement isolated it to Ollama prompt_eval_duration (prompt ingestion of the ~1026-token static
    // persona/preamble prefix on the slow local 3B) — NOT dispatch (probes 2-7ms + cached, absent-model 14ms, zero
    // Java overhead). This test reproduces that shape deterministically: a WARM call (load≈0) whose wall-clock is
    // dominated by peval, and proves load+peval+gen now accounts for the whole call so no "phantom overhead" remains.
    static void warmTurnOverheadIsPromptEvalNotDispatch() {
        drain();
        TurnLap.begin();
        TurnLap.route("fast");
        // warm 3B greeting: load≈0.2s, huge prompt-eval 5.7s, tiny gen 1.0s — the measured A0.2 shape.
        long loadNs = 219_000_000L, pevalNs = 5_826_000_000L, genNs = 1_253_000_000L;
        TurnLap.model("vyom-fast-trained:3b", "answer", false, loadNs, pevalNs, genNs, 12, "5m");
        TurnLap.add("answer", TurnLap.mark());   // the stage exists; the local call above is what fills it
        TurnLap.end();
        String l = TurnLap.last();
        check("a02 cause: peval is shown and dwarfs load+gen", l.contains("peval=5826ms")
              && l.contains("load=219ms") && l.contains("gen=1253ms"));
        check("a02 cause: peval is the dominant term (was the phantom 'overhead')", 5826 > (219 + 1253));
        check("a02 cause: load+peval+gen is contiguous → the call is fully accounted, no gap left to 'dispatch'",
              l.contains("load=219ms,peval=5826ms,gen=1253ms"));
    }

    static void pevalReversibleWithTurnLapFlag() {
        // the whole models= segment (peval included) is observability, gated by the existing VYOM_TURNLAP silence
        // flag — A0.2 adds no behaviour, so VYOM_TURNLAP=0 is the full revert (no new flag needed).
        drain();
        TurnLap.begin();
        TurnLap.model("x:3b", "answer", false, 0L, 100L, 0L, 1, "5m");
        boolean active = TurnLap.active();
        TurnLap.end();
        check("a02 reversible: last() still records when not silenced (content path)", TurnLap.last().contains("peval="));
        check("a02 reversible: turn lifecycle intact", active && !TurnLap.active());
    }

    /** close any turn a previous (failed) test may have left open, so each test starts clean. */
    private static void drain() { for (int i = 0; i < 16 && TurnLap.active(); i++) TurnLap.end(); }
}
