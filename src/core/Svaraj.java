import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Svaraj (स्वराज - "self-governance") - Dynamic Autonomy: deciding when Vyom may ACT without asking, on trust
 * it has EARNED, instead of asking every single time.
 *
 * It sits IN FRONT of the {@link Gate} and is deliberately STRICTER than the Gate's existing "always allow":
 *   - it NEVER applies to DANGEROUS actions (those still always confirm) or to SAFE ones (already auto);
 *   - it auto-approves ONLY a small allowlist of REVERSIBLE writes (fs.write / fs.edit / fs.move / doc.create -
 *     every one undoable via Checkpoints), so a wrong autonomous action is always one restore away;
 *   - only once trust is EARNED - you approved that exact tool at least {@link #TRUST_AT} times and NEVER denied
 *     it (a natural consent gradient: repeated approval IS the consent);
 *   - and it RE-CHECKS the risk of THIS action every time (a Kalpana grave-risk read forces a normal ask).
 * Every autonomous action is written to an audit trail, and the whole thing is off with VYOM_AUTONOMY=off.
 *
 * Where the old "always allow" is a blunt, permanent, un-audited toggle, Svaraj is earned, reversible-only,
 * risk-checked per action, and logged - a safer mechanism, not a looser one. The decision is pure + testable.
 */
public final class Svaraj {

    static final int TRUST_AT = 3;                 // approvals (with ZERO denials) before a reversible WRITE may auto
    static final int MAX_AUDIT = 100;

    /** the ONLY writes Svaraj may ever auto-approve: reversible file ops that Checkpoints snapshots first. */
    static final Set<String> REVERSIBLE = Set.of("fs.write", "fs.edit", "fs.move", "doc.create");

    private final Path trustFile, auditFile;
    private final Map<String, int[]> record = new LinkedHashMap<>();   // tool -> [approvals, denials]
    private final Deque<String> audit = new ArrayDeque<>();            // recent autonomous actions (capped)

    public Svaraj() { this(Path.of(AppDirs.workspace(), "svaraj-trust.tsv"), Path.of(AppDirs.workspace(), "svaraj-audit.txt")); }

    /** test seam: back the stores with explicit files so unit tests never touch the real ones. */
    Svaraj(Path trustFile, Path auditFile) { this.trustFile = trustFile; this.auditFile = auditFile; load(); }

    /** Dynamic autonomy is on unless VYOM_AUTONOMY is explicitly off/false/0/manual/ask. */
    public boolean enabled() {
        String v = Env.get("VYOM_AUTONOMY");
        if (v == null) return true;
        String s = v.strip().toLowerCase();
        return !(s.equals("off") || s.equals("false") || s.equals("0") || s.equals("manual") || s.equals("ask"));
    }

    /** a write Svaraj could ever auto (reversible), regardless of trust. */
    static boolean reversible(String tool) { return REVERSIBLE.contains(tool); }

    /** earned trust: approved TRUST_AT+ times and NEVER denied. A single denial keeps it asking forever. */
    public synchronized boolean trusted(String tool) {
        int[] r = record.get(tool);
        return r != null && r[1] == 0 && r[0] >= TRUST_AT;
    }

    /**
     * May this action proceed WITHOUT asking? Only when: autonomy is enabled, the action is a WRITE (never
     * SAFE/DANGEROUS), the tool is REVERSIBLE, this specific action isn't a grave risk (re-checked via Kalpana),
     * and the tool is TRUSTED. Any doubt → false (ask). Pure decision (reads only its own trust tally).
     */
    public synchronized boolean autoApprove(String tool, Tool.Risk risk, String argsForRisk) {
        if (!enabled()) return false;
        if (risk != Tool.Risk.WRITE) return false;                 // SAFE auto-passes elsewhere; DANGEROUS always asks
        if (!reversible(tool)) return false;                       // a non-undoable WRITE always asks
        if (Kalpana.foresee(tool + " " + (argsForRisk == null ? "" : argsForRisk)).risk == Kalpana.Risk.GRAVE)
            return false;                                          // this specific action looks grave -> ask
        return trusted(tool);
    }

    // ---- outcome recording (the Gate calls these so trust is earned from real approvals/denials) ----
    public synchronized void recordApproval(String tool) { rec(tool)[0]++; saveTrust(); }
    public synchronized void recordDenial(String tool)   { rec(tool)[1]++; saveTrust(); }

    /** log an autonomous action to the audit trail so it's always reviewable. */
    public synchronized void recordAuto(String tool, String argSummary) {
        String a = arg(argSummary);
        audit.addLast(java.time.LocalDateTime.now().withNano(0) + "  " + tool + (a.isEmpty() ? "" : "  " + a));
        while (audit.size() > MAX_AUDIT) audit.removeFirst();
        saveAudit();
    }

    private int[] rec(String tool) { return record.computeIfAbsent(tool, k -> new int[]{0, 0}); }
    private static String arg(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").strip();
        return t.length() > 100 ? t.substring(0, 100) + " …" : t;
    }

    /** recent autonomous actions, newest last (for the HUD / an "autonomy" review). */
    public synchronized List<String> recentAuto() { return new ArrayList<>(audit); }

    /** one-line self-governance summary: whether on, how many tools trusted, how many actions taken on its own. */
    public synchronized String summary() {
        if (!enabled()) return "autonomy off (asks every time)";
        int trusted = 0;
        for (Map.Entry<String, int[]> e : record.entrySet())
            if (e.getValue()[1] == 0 && e.getValue()[0] >= TRUST_AT && reversible(e.getKey())) trusted++;
        return "autonomy on · " + trusted + " tool" + (trusted == 1 ? "" : "s") + " trusted · "
             + audit.size() + " action" + (audit.size() == 1 ? "" : "s") + " taken on its own";
    }

    // ---- persistence (atomic) ----
    private void load() {
        try {
            if (Files.exists(trustFile))
                for (String line : Files.readAllLines(trustFile)) {
                    String[] p = line.split("\t", 3);
                    if (p.length < 3) continue;
                    try { record.put(p[0], new int[]{ Math.max(0, Integer.parseInt(p[1].strip())),
                                                      Math.max(0, Integer.parseInt(p[2].strip())) }); }
                    catch (NumberFormatException ignore) {}
                }
            if (Files.exists(auditFile))
                for (String line : Files.readAllLines(auditFile)) if (!line.isBlank()) audit.addLast(line.strip());
            while (audit.size() > MAX_AUDIT) audit.removeFirst();
        } catch (IOException e) {
            System.out.println("  svaraj load failed: " + e.getMessage());
        }
    }

    private void saveTrust() {
        try {
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, int[]> e : record.entrySet())
                sb.append(e.getKey()).append('\t').append(e.getValue()[0]).append('\t').append(e.getValue()[1]).append('\n');
            AppDirs.writeAtomic(trustFile, sb.toString());
        } catch (IOException e) { System.out.println("  svaraj trust save failed: " + e.getMessage()); }
    }

    private void saveAudit() {
        try { AppDirs.writeAtomic(auditFile, String.join("\n", audit) + (audit.isEmpty() ? "" : "\n")); }
        catch (IOException e) { System.out.println("  svaraj audit save failed: " + e.getMessage()); }
    }
}
