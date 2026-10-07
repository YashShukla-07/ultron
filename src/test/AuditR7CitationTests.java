import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * BRAIN-AUDIT residual <b>R7</b> (LOW) — two research mis-anchors, against the §E.1 first invariant ("never anchor to a
 * part that doesn't support the claim"): (1) "a greeting is a reflex: it skips the enrichment stack" was attributed to
 * <b>Part 05</b> (thalamus) — Part 05 contains no "greeting" or "reflex" at all; the rule is BRAIN-ROADMAP §B.2 rule 3,
 * with P4 (default-closed) as its research basis; (2) PHASE8-LOG labelled "separate content from parameters" as
 * synthesis <b>P11</b> — P11 is "Embodied value and homeostatic set-points"; the claim is Part 02 §10 principle 1.
 *
 * <p>A DETERMINISTIC citation-integrity check across ALL of {@code src/} and the phase logs (not a fixed list, so no copy
 * hides): no line attributes the greeting reflex to Part 05, no log labels the content/parameters split P11, and the
 * corrected anchors really contain the claim.
 */
public class AuditR7CitationTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static List<Path> sources() throws Exception {
        List<Path> out = new ArrayList<>();
        try (Stream<Path> s = Files.walk(Path.of("src"))) {
            s.filter(p -> p.toString().endsWith(".java") && !p.getFileName().toString().equals("AuditR7CitationTests.java"))
             .forEach(out::add);
        }
        try (Stream<Path> s = Files.list(Path.of("docs", "brain-research"))) {
            s.filter(p -> p.getFileName().toString().matches("PHASE\\d+-LOG\\.md")).forEach(out::add);
        }
        return out;
    }

    public static void r7_no_research_mis_anchors_remain() throws Exception {
        String part05 = Files.readString(Path.of("docs", "brain-research", "05-thalamus.md")).toLowerCase();
        check("r7: Part 05 really says nothing about greetings or reflexes (so citing it for that is false)",
                !part05.contains("greeting") && !part05.contains("reflex"));

        List<String> greetingMis = new ArrayList<>(), p11Mis = new ArrayList<>();
        for (Path f : sources()) {
            List<String> lines = Files.readAllLines(f);
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i), low = l.toLowerCase();
                if (l.contains("Part 05") && (low.contains("greeting") || low.contains("reflex")))
                    greetingMis.add(f.getFileName() + ":" + (i + 1));
                if (l.contains("P11") && low.contains("content from parameters"))
                    p11Mis.add(f.getFileName() + ":" + (i + 1));
            }
        }
        check("r7: no line attributes the greeting reflex to Part 05 — found: " + greetingMis, greetingMis.isEmpty());
        check("r7: no line labels 'separate content from parameters' as P11 — found: " + p11Mis, p11Mis.isEmpty());

        String roadmap = Files.readString(Path.of("docs", "BRAIN-ROADMAP.md"));
        check("r7: the corrected greeting anchor (BRAIN-ROADMAP §B.2 rule 3) really states the rule",
                roadmap.contains("A greeting / acknowledgement / one-word command is a **reflex**"));
        String part02 = Files.readString(Path.of("docs", "brain-research", "02-neurotransmitters-neuromodulators.md"));
        check("r7: the corrected content/parameters anchor (Part 02 §10) really states it",
                part02.contains("1. **Separate content from parameters.**"));
        String p8 = Files.readString(Path.of("docs", "brain-research", "PHASE8-LOG.md"));
        check("r7: PHASE8-LOG now cites Part 02 §10 for the content/parameters split",
                p8.contains("Part 02 §10") && p8.contains("separate content from parameters"));
    }
}
