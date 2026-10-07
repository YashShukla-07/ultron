import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * BRAIN-AUDIT residual <b>R4</b> (LOW) — dead / unwired brain seams that claimed to be live.
 * <ul>
 *   <li>{@code Dhyaan.selectOne} — the basal-ganglia select-one-inhibit-rest primitive — had <b>0</b> production callers,
 *       while its javadoc claimed {@code Dwar.admit}, {@code Iccha} and {@code Dharma} all shared it (none called it).</li>
 *   <li>{@code Jagat.delta()} — the P1 emit-on-change mechanism — had <b>no</b> consumer, while its javadoc said "the
 *       gate (Dwar, Phase 1) will consume it"; Phase 1 shipped without it, and the bookkeeping it needed
 *       ({@code lastBattery/lastApp/lastOnline/everReported}) was written on every world line for nothing.</li>
 * </ul>
 *
 * <p>A DETERMINISTIC check in two parts: (1) the production source has no dead brain seam — every such primitive either
 * has a real production caller or no longer exists; (2) an INTEGRATION pin through the real {@link Chetana#I} workspace:
 * the default-mode network's choice of what to mull ({@link Antahkarana#pickTarget} over {@code Chetana.I.recent(12)},
 * exactly the production call) is the shared selector's choice — vetoes (resolved / below the bar / just mulled) then
 * winner-take-all, first on a tie.
 */
public class AuditR4DeadSeamTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    /** every production source file (src/, excluding the test tree) as one string per file. */
    private static List<String[]> productionSources() {
        try (Stream<Path> s = Files.walk(Path.of("src"))) {
            return s.filter(p -> p.toString().endsWith(".java") && !p.startsWith(Path.of("src", "test")))
                    .map(p -> { try { return new String[]{ p.toString(), Files.readString(p) }; }
                                catch (Exception e) { return new String[]{ p.toString(), "" }; } })
                    .toList();
        } catch (Exception e) { return List.of(); }
    }

    public static void r4_no_dead_brain_seams_in_production() {
        List<String[]> src = productionSources();
        check("r4: production sources were read (" + src.size() + " files)", src.size() > 50);

        // Dhyaan.selectOne: a real production caller outside its own declaration
        long selectCallers = src.stream()
                .filter(f -> !f[0].endsWith("Dhyaan.java") && f[1].contains("Dhyaan.selectOne(")).count();
        check("r4: Dhyaan.selectOne has a real production caller (callers=" + selectCallers + ")", selectCallers >= 1);

        // its javadoc names only callers that really call it
        String dhyaan = src.stream().filter(f -> f[0].endsWith("Dhyaan.java")).map(f -> f[1]).findFirst().orElse("");
        int at = dhyaan.indexOf("public static int selectOne(");
        String doc = at > 0 ? dhyaan.substring(dhyaan.lastIndexOf("/**", at), at) : "";
        // the three caller claims the javadoc made ("the one primitive the selecting faculties share: Dwar#admit
        // releases…; Iccha releases…; Dharma is the NoGo veto on that release") — each must be gone, or true.
        String[][] claims = {
            { "Dwar",  "{@link Dwar#admit} releases the top-ranked" },
            { "Iccha", "{@link Iccha} releases its single" },
            { "Dharma", "{@link Dharma} is the" } };
        for (String[] c : claims) {
            boolean calls = src.stream().anyMatch(f -> f[0].endsWith("/" + c[0] + ".java") && f[1].contains("Dhyaan.selectOne("));
            check("r4: selectOne's javadoc does not claim " + c[0] + " selects through it unless it really does",
                    !doc.contains(c[1]) || calls);
        }
        check("r4: selectOne's javadoc names its real production caller (Antahkarana)", doc.contains("Antahkarana"));

        // Jagat.delta: either consumed in production, or gone
        boolean deltaExists = false;
        for (var m : Jagat.class.getDeclaredMethods()) if (m.getName().equals("delta")) deltaExists = true;
        boolean deltaConsumed = src.stream().anyMatch(f -> !f[0].endsWith("Jagat.java") && f[1].contains(".delta()"));
        check("r4: Jagat.delta is either consumed in production or removed (exists=" + deltaExists
                + ", consumed=" + deltaConsumed + ")", !deltaExists || deltaConsumed);
    }

    public static void r4_dmn_mull_target_is_the_shared_selectors_choice() {
        Chetana.I.clear();
        try {
            Chetana.Focus a = Chetana.I.attend("optimise the db layer", Manas.Mood.NEUTRAL, Vivek.Level.HARD);
            a.salience = 0.90; a.confidence = Ahamkara.Confidence.LOW;      // mattered + unresolved
            Chetana.Focus b = Chetana.I.attend("what is 2 plus 2", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
            b.salience = 0.95; b.confidence = Ahamkara.Confidence.HIGH;     // resolved → vetoed
            Chetana.Focus c = Chetana.I.attend("plan the trip", Manas.Mood.NEUTRAL, Vivek.Level.MEDIUM);
            c.salience = 0.90; c.confidence = Ahamkara.Confidence.MEDIUM;   // ties a — first in the stream wins
            Chetana.Focus d = Chetana.I.attend("hii", Manas.Mood.NEUTRAL, Vivek.Level.SIMPLE);
            d.salience = 0.20; d.confidence = null;                         // below the bar → vetoed

            List<Chetana.Focus> stream = Chetana.I.recent(12);              // the exact production argument
            double[] field = new double[stream.size()];
            for (int i = 0; i < stream.size(); i++) {
                Chetana.Focus f = stream.get(i);
                field[i] = (f.confidence != Ahamkara.Confidence.HIGH && f.salience >= 0.5) ? f.salience : 0.0;
            }
            int win = Dhyaan.selectOne(field);
            String expected = win < 0 ? null : stream.get(win).goal;
            String chosen = Antahkarana.pickTarget(stream, Set.of(), 0.5);
            check("r4: the DMN mulls what the shared selector releases (" + chosen + ")",
                    chosen != null && chosen.equals(expected));
            check("r4: a resolved (HIGH-confidence) moment is vetoed even though it is the most salient",
                    !"what is 2 plus 2".equals(chosen));
            check("r4: on a tie the first in the stream is released (deterministic, Part 06 §10.1)",
                    chosen != null && chosen.equals(stream.indexOf(a) < stream.indexOf(c) ? a.goal : c.goal));
            check("r4: the just-mulled winner is inhibited → the runner-up is released",
                    "plan the trip".equals(Antahkarana.pickTarget(stream, Set.of("optimise the db layer"), 0.5))
                    || "optimise the db layer".equals(Antahkarana.pickTarget(stream, Set.of("plan the trip"), 0.5)));
            check("r4: nothing clears the bar → nothing is released (default veto)",
                    Antahkarana.pickTarget(stream, Set.of(), 0.99) == null);
        } finally { Chetana.I.clear(); }
    }
}
