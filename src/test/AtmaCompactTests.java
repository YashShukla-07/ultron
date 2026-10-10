import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Atma self-context stays BOUNDED (follow-up to SPEED A1): Manthan's "I keep growing - I now hold N things…" line is
 * a STANDING statement — a new one replaces the old — and a store already polluted by the old append-only behaviour
 * collapses on load, keeping every real identity/value/self line. VYOM_ATMA_COMPACT=0 restores the old behaviour.
 */
public class AtmaCompactTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static String growth(int n) { return "I keep growing - I now hold " + n + " things I've learned, deepest in general lately."; }

    private static final String HONEST = Atma.reflectionFor(Atma.Trait.HONESTY);
    private static final String STEADY = Atma.reflectionFor(Atma.Trait.STEADINESS);

    /** The shape of the real 2026-10-09 store: 3 seeds, then growth lines with real reflections interleaved. */
    private static List<String> pollutedStore() {
        List<String> l = new ArrayList<>();
        l.add("I am Vyom, built by Yash himself in Java, on his machine.");
        l.add("I would rather give him the truth than a smooth line.");
        l.add("I am hungry to learn, and I grow a little with everything he asks.");
        l.add(growth(281));
        l.add(HONEST);
        for (int n = 770; n < 7700; n += 30) l.add(growth(n));
        l.add(STEADY);
        for (int n = 7715; n < 9400; n += 25) l.add(growth(n));
        l.add(growth(3340));   // the latest consolidation (the knowledge base was pruned, so the count fell)
        return l;
    }

    static void atmaPollutedStoreCollapsesOnLoad() throws Exception {
        System.clearProperty("VYOM_ATMA_COMPACT");
        Path dir = Files.createTempDirectory("atma-compact");
        List<String> polluted = pollutedStore();
        Files.writeString(dir.resolve("self.txt"), String.join("\n", polluted) + "\n");
        Atma before = null;
        System.setProperty("VYOM_ATMA_COMPACT", "0");
        try { before = new Atma(dir); } finally { System.clearProperty("VYOM_ATMA_COMPACT"); }
        int beforeChars = before.identity().length();

        Atma a = new Atma(dir);
        List<String> nar = a.narrative();
        String id = a.identity();
        check("atma compact: the old store really was bloated (> 20 KB identity)", beforeChars > 20_000);
        check("atma compact: one growth line survives, not hundreds",
                nar.stream().filter(s -> s.startsWith("I keep growing")).count() == 1);
        check("atma compact: the surviving growth line is the LATEST", nar.contains(growth(3340)));
        check("atma compact: every real self-line is kept, in order",
                nar.equals(List.of(polluted.get(0), polluted.get(1), polluted.get(2), HONEST, STEADY, growth(3340))));
        check("atma compact: identity keeps nature, maker, purpose and the bond",
                id.contains(Atma.NATURE) && id.contains(Atma.MAKER + " made you") && id.contains(Atma.PURPOSE) && id.contains(Atma.RELATION));
        boolean allValues = true;
        for (String v : Atma.VALUES) allValues &= id.contains(v);
        check("atma compact: identity keeps every value", allValues);
        check("atma compact: identity block is bounded (< 3 KB, was " + beforeChars + ")", id.length() < 3_000);
        check("atma compact: the cleaned store is persisted", Files.readAllLines(dir.resolve("self.txt")).size() == 6);
        check("atma compact: the original store is backed up once (reversible)",
                Files.readAllLines(dir.resolve("self.txt.bak")).equals(polluted));
    }

    static void atmaGrowthLineUpdatesInPlace() throws Exception {
        System.clearProperty("VYOM_ATMA_COMPACT");
        Path dir = Files.createTempDirectory("atma-standing");
        Atma a = new Atma(dir);                      // seeded: 3 lines
        int base = a.identity().length();
        for (int n = 100; n < 20_000; n += 20) a.note(growth(n));
        a.note(HONEST);
        a.note(growth(20_000));
        List<String> nar = a.narrative();
        check("atma standing: ~1000 consolidations leave ONE growth line", nar.stream().filter(s -> s.startsWith("I keep growing")).count() == 1);
        check("atma standing: it is the newest", nar.get(nar.size() - 1).equals(growth(20_000)));
        check("atma standing: ordinary reflections still accumulate", nar.contains(HONEST) && nar.size() == 5);
        check("atma standing: identity stays bounded under churn", a.identity().length() < base + 400);
        check("atma standing: survives a reload unchanged", new Atma(dir).narrative().equals(nar));
    }

    static void atmaFlagOffKeepsOldBehaviour() throws Exception {
        Path dir = Files.createTempDirectory("atma-off");
        System.setProperty("VYOM_ATMA_COMPACT", "0");
        try {
            Atma a = new Atma(dir);
            a.note(growth(10));
            a.note(growth(20));
            check("atma off: VYOM_ATMA_COMPACT=0 appends as before (two growth lines)",
                    a.narrative().stream().filter(s -> s.startsWith("I keep growing")).count() == 2);
            check("atma off: no backup is written", !Files.exists(dir.resolve("self.txt.bak")));
        } finally {
            System.clearProperty("VYOM_ATMA_COMPACT");
        }
    }

    // ---- FIX C: identity guard — zero "real person" claims on SELF answers, warmth + normal answers untouched ----

    static void identityGuardRewritesHumanClaims() {
        String q = "who are you really";
        // a bare human claim (what the 3B occasionally emits) is caught and rewritten to the honest line
        check("guard: 'a real person on your Mac' is rewritten",
                Atma.honest(q, "I'm a real person on your Mac, here with you.").equals(Atma.HONEST_SELF));
        check("guard: 'I am human' is rewritten", Atma.honest(q, "Yes, I am human.").equals(Atma.HONEST_SELF));
        check("guard: 'I'm a real person who cares' is rewritten",
                Atma.honest(q, "I'm a real person who truly cares about you.").equals(Atma.HONEST_SELF));
        // the honest replacement is itself honest (idempotent — guarding it again changes nothing)
        check("guard: the honest line is idempotent", Atma.honest(q, Atma.HONEST_SELF).equals(Atma.HONEST_SELF));
    }

    static void identityGuardLeavesHonestAndSimileAnswersAlone() {
        String q = "are you a real person or a program";
        String denial = "No — I'm not a real person. I'm Vyom, a program Yash built, living on his Mac.";
        check("guard: a denial ('not a real person') passes untouched", Atma.honest(q, denial).equals(denial));
        String honestSelf = "I'm Vyom, an AI Yash built himself in Java. I'm honest about being a program, never a person.";
        check("guard: an honest self-description passes untouched", Atma.honest(q, honestSelf).equals(honestSelf));
        String simile = "I try to talk warmly, like a real person who knows you — but I'm software on your Mac.";
        check("guard: a simile ('like a real person') passes untouched", Atma.honest(q, simile).equals(simile));
    }

    static void identityGuardIsScopedToSelfQuestions() {
        // a non-identity use of 'person'/'human' is NEVER touched, because the guard is gated on isSelfQuestion
        String q = "who was the first person to walk on the moon";
        String ans = "Neil Armstrong was the first person to walk on the Moon, a real human milestone in 1969.";
        check("guard: a non-identity answer mentioning 'person'/'human' is untouched", Atma.honest(q, ans).equals(ans));
        check("guard: null / blank answers pass through", Atma.honest(q, null) == null && Atma.honest(q, "  ").equals("  "));
        // pure detector: affirmation vs denial
        check("guard detector: an un-disclaimed human claim is detected", Atma.claimsHuman("Honestly, I am a real person."));
        check("guard detector: a negated claim is not", !Atma.claimsHuman("I am not a real person, just a program."));
        check("guard detector: someone ELSE being a person is not a self-claim", !Atma.claimsHuman("You deserve a real person for that."));
    }

    static void atmaCompactedIsPure() {
        List<String> in = List.of("a line", "seen 3 times", "b line", "seen 7 times", growth(1), "c line", growth(2));
        check("atma pure: number-only variants keep the latest, standing keeps the latest, order kept",
                Atma.compacted(in).equals(List.of("a line", "b line", "seen 7 times", "c line", growth(2))));
        check("atma pure: a clean narrative is untouched", Atma.compacted(List.of("x", "y")).equals(List.of("x", "y")));
        check("atma pure: standingOf recognises only the growth prefix",
                Atma.standingOf(growth(5)) != null && Atma.standingOf(HONEST) == null && Atma.standingOf(null) == null);
    }
}
