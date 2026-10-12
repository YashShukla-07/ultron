/**
 * Live repro (v3 A/B): "thanks and how are you" → "I'm Vyom, a real person - I'm here to help you today." The identity
 * guard only ran on who-are-you questions, so the claim shipped. Now ANY turn has the false clause removed (final
 * answer AND the live stream); identity turns keep the full honest line. No lambdas; helpers take parameters.
 */
public class HumanClaimTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    public static void a_human_claim_on_any_turn_is_removed() {
        String a = Atma.honest("thanks and how are you", "I'm Vyom, a real person - I'm here to help you today. I'm functioning normally. What would you like me to do?");
        check("claim: the false clause is removed on a non-identity turn (" + a + ")", !a.toLowerCase().contains("real person"));
        check("claim: …the honest rest of the answer is kept", a.contains("functioning normally") && a.contains("What would you like me to do?"));
        check("claim: an identity question still gets the full honest line",
                Atma.honest("are you a real person", "Yes, I'm a real person.").equals(Atma.HONEST_SELF));
        check("claim: a normal answer is untouched", Atma.honest("good morning", "Good morning, sir.").equals("Good morning, sir."));
        check("claim: talking ABOUT people is not a claim", Atma.honest("who invented the telephone", "Alexander Graham Bell, a real person, patented it in 1876.")
                .contains("Alexander Graham Bell"));
        check("claim: an honest disclaimer is kept", Atma.honest("how are you", "I'm not a real person, but I'm doing fine, sir.").contains("not a real person"));
    }

    public static void the_live_stream_is_filtered_too() {
        final StringBuilder shown = new StringBuilder();
        java.util.function.Consumer<String> sink = new java.util.function.Consumer<String>() { public void accept(String s) { shown.setLength(0); shown.append(s); } };
        java.util.function.Consumer<String> live = Atma.honestStream("thanks and how are you", sink);
        live.accept("I'm Vyom");
        check("stream: text streams untouched while there is no claim", shown.toString().equals("I'm Vyom"));
        live.accept("I'm Vyom, a real person - I'm here to help.");
        check("stream: once a claim appears the live text drops it (" + shown + ")", !shown.toString().toLowerCase().contains("real person"));
    }
}
