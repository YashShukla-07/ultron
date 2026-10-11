/**
 * Final-reply shaping: SHORT machine output (an HTTP plugin's "HTTP 200\n{json}", a bare JSON object/array) must be
 * rewritten into prose like long output always was — live repro: "tell me a joke" on AUTO+online answered with
 * "HTTP 200" + the joke API's raw JSON because the 134-char output slipped under the 200-char threshold.
 * Offline (no cloud) the HTTP 2xx status line is at least stripped. Prose and explicit chat tools are untouched.
 */
public class SynthesisShapeTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void short_machine_output_is_synthesized() {
        String joke = "HTTP 200\n{\"type\":\"general\",\"setup\":\"Why are pirates called pirates?\",\"punchline\":\"Because they arrr!\",\"id\":304}";
        check("shape: a short HTTP plugin reply is machine output", VyomEngine.looksMachineOutput(joke));
        check("shape: a short HTTP plugin reply gets rewritten into prose (was shown raw)", VyomEngine.shouldSynthesize(joke, "joke.now"));
        check("shape: a bare short JSON object gets rewritten", VyomEngine.shouldSynthesize("{\"temp\":30,\"sky\":\"clear\"}", "weather.now"));
        check("shape: a bare short JSON array gets rewritten", VyomEngine.shouldSynthesize("[1, 2, 3]", "py.run"));
    }

    public static void prose_and_chat_tools_are_left_alone() {
        check("shape: a short prose reply is NOT rewritten (unchanged behaviour)",
                !VyomEngine.shouldSynthesize("It's 30°C and clear in Mumbai.", "weather.now"));
        check("shape: an explicit ask reply is never rewritten, even if JSON-looking",
                !VyomEngine.shouldSynthesize("{\"a\":1}", "ask"));
        check("shape: echo.say / notify.send never rewritten",
                !VyomEngine.shouldSynthesize("HTTP 200\nok", "echo.say") && !VyomEngine.shouldSynthesize("[x]", "notify.send"));
        StringBuilder longProse = new StringBuilder();
        for (int i = 0; i < 60; i++) longProse.append("word ");   // 300 chars, past the 200-char threshold
        check("shape: long output is still rewritten (unchanged behaviour)", VyomEngine.shouldSynthesize(longProse.toString(), "file.read"));
        check("shape: empty output is not rewritten", !VyomEngine.shouldSynthesize("", "joke.now"));
    }

    public static void offline_tidy_strips_only_a_success_status_line() {
        String joke = "HTTP 200\n{\"setup\":\"S\",\"punchline\":\"P\"}";
        check("shape: offline tidy drops 'HTTP 200' and keeps the payload",
                VyomEngine.tidyMachineOutput(joke).equals("{\"setup\":\"S\",\"punchline\":\"P\"}"));
        check("shape: an HTTP error status is kept (it carries the meaning)",
                VyomEngine.tidyMachineOutput("HTTP 404\nnot found").startsWith("HTTP 404"));
        check("shape: plain JSON / prose pass through tidy unchanged",
                VyomEngine.tidyMachineOutput("{\"a\":1}").equals("{\"a\":1}") && VyomEngine.tidyMachineOutput("hello").equals("hello"));
    }

    public static void online_never_falls_back_to_the_local_debate() {
        check("debate: OFFLINE a failed cloud panel still falls back to the local debate (unchanged)", AskTool.localDebateAllowed(false));
        check("debate: ONLINE a dead/rate-limited cloud panel does NOT load the local 7B+30B debate", !AskTool.localDebateAllowed(true));
        System.setProperty("VYOM_ONLINE_LOCAL_DEBATE", "1");
        try { check("debate: VYOM_ONLINE_LOCAL_DEBATE=1 restores the old online local fallback", AskTool.localDebateAllowed(true)); }
        finally { System.clearProperty("VYOM_ONLINE_LOCAL_DEBATE"); }
    }

    public static void a_plugin_render_step_is_not_a_hard_question() {
        check("render step: 'Tell the user the joke: HTTP 200 + json' is recognised as presenting a plugin result",
                AskTool.hasPluginPayload("Tell the user the joke: HTTP 200\n{\"setup\":\"S\",\"punchline\":\"P\"}"));
        check("render step: a user's own question is NOT treated as a render step",
                !AskTool.hasPluginPayload("why do HTTP 200 responses sometimes have empty bodies?")
                && !AskTool.hasPluginPayload("HTTP 404 error on my site, why?")
                && !AskTool.hasPluginPayload("explain this json: {\"a\":1}"));
    }
}
