import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * BRAIN-AUDIT residual <b>R2</b> (LOW) — the research index lied about the research. {@code docs/brain-research/README.md}
 * marked Parts 15–24 and the synthesis "⏳ Not written" with no file link, although all eleven files exist and are cited
 * as load-bearing anchors throughout the code and {@code BRAIN-AUDIT.md}. A reviewer verifying the §E.1 first invariant
 * ("research-grounded, never invented") from the index would be told the anchor dossiers don't exist.
 *
 * <p>A DETERMINISTIC cross-check of the index against the filesystem (the two artefacts a reviewer actually reads
 * together), so the index cannot silently drift from the dossiers again: every dossier on disk has a "✅ Done" row that
 * links it, no row claims "Not written" for a part whose dossier exists, and every link in the table resolves.
 */
public class AuditR2DossierIndexTests {
    private static void check(String n, boolean ok) { TestRunner.check(n, ok); }

    private static final Path DIR = Path.of("docs", "brain-research");
    private static final Pattern ROW = Pattern.compile("^\\|\\s*(\\d\\d|—)\\s*\\|(.*)\\|\\s*([^|]+?)\\s*\\|\\s*$");
    private static final Pattern LINK = Pattern.compile("\\[[^\\]]*\\]\\(([^)]+\\.md)\\)");

    public static void r2_readme_status_table_matches_the_dossiers_on_disk() {
        List<String> lines;
        try { lines = Files.readAllLines(DIR.resolve("README.md")); }
        catch (Exception e) { check("r2: README.md readable (" + e + ")", false); return; }

        // the Status table rows: "| 15 | D.15 … | [15-….md](15-….md) | ✅ Done |" (and the "—" synthesis row)
        List<String[]> rows = new ArrayList<>();   // {partNo, linkedFile or "", status}
        boolean inStatus = false;
        for (String l : lines) {
            if (l.startsWith("## ")) inStatus = l.startsWith("## Status");
            if (!inStatus) continue;
            Matcher m = ROW.matcher(l);
            if (!m.matches()) continue;
            Matcher lk = LINK.matcher(m.group(2));
            rows.add(new String[]{ m.group(1), lk.find() ? lk.group(1) : "", m.group(3) });
        }
        check("r2: the README status table was found and parsed (" + rows.size() + " rows)", rows.size() >= 25);

        // the dossiers that actually exist: NN-*.md (00 = the synthesis)
        List<String> onDisk = new ArrayList<>();
        try (var s = Files.list(DIR)) {
            s.map(p -> p.getFileName().toString()).filter(n -> n.matches("\\d\\d-.*\\.md")).sorted().forEach(onDisk::add);
        } catch (Exception e) { check("r2: list dossiers (" + e + ")", false); return; }
        check("r2: all 24 parts + the synthesis exist on disk (" + onDisk.size() + ")", onDisk.size() == 25);

        for (String file : onDisk) {
            String[] row = null;
            for (String[] r : rows) if (r[1].equals(file)) { row = r; break; }
            check("r2: " + file + " has a status row that LINKS it", row != null);
            check("r2: " + file + " is marked ✅ Done (exists on disk) — got: " + (row == null ? "no row" : row[2]),
                    row != null && row[2].contains("Done"));
        }
        for (String[] r : rows) {
            boolean exists = !r[1].isEmpty() && Files.exists(DIR.resolve(r[1]));
            if (!r[1].isEmpty()) check("r2: status-table link resolves: " + r[1], exists);
            boolean partOnDisk = r[0].equals("—") ? onDisk.contains("00-synthesis.md")
                                                  : onDisk.stream().anyMatch(f -> f.startsWith(r[0] + "-"));
            check("r2: row " + r[0] + " does not claim 'Not written' for a dossier that exists",
                    !(r[2].contains("Not written") && partOnDisk));
        }
    }
}
