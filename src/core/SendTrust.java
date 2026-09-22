import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SendTrust - per-recipient trust for MESSAGE SENDS. The first time Vyom sends a message to a given person the
 * Gate asks for confirmation; once approved, that person is remembered so it never asks again for THEM. Everyone
 * else, and every other outward action (delete, submit, settings, …), still confirms. This is the "ask once per
 * person" tier - narrower than the Gate's per-tool "always allow" (which would trust sending to anyone) and
 * kinder than DANGEROUS (which re-asks every time).
 *
 * The recipient key is normalised (case/space-folded) so "Priya", "priya " and "PRIYA" are the same person.
 * Persisted next to the Gate's allow-list so the trust survives restarts and can be reviewed/revoked.
 */
public class SendTrust {

    private final Set<String> trusted = ConcurrentHashMap.newKeySet();
    private final Path file;

    public SendTrust(Path file) { this.file = file; load(); }

    /** Has the user already approved messaging this person? */
    public boolean trusted(String recipient) {
        String k = normalize(recipient);
        return !k.isEmpty() && trusted.contains(k);
    }

    /** Remember that the user approved messaging this person, so we never ask again for them. */
    public void trust(String recipient) {
        String k = normalize(recipient);
        if (!k.isEmpty() && trusted.add(k)) save();
    }

    /** Forget a person (the user revokes), so the next message to them asks again. */
    public void revoke(String recipient) {
        if (trusted.remove(normalize(recipient))) save();
    }

    /** the people currently trusted, for a HUD / review. */
    public Set<String> all() { return Set.copyOf(trusted); }

    /** Fold case + whitespace so the same person maps to one key. Pure + static for testing. */
    static String normalize(String s) {
        if (s == null) return "";
        return s.toLowerCase().strip().replaceAll("\\s+", " ");
    }

    private void load() {
        try {
            if (Files.exists(file))
                for (String line : Files.readAllLines(file)) {
                    String t = line.strip();
                    if (!t.isEmpty() && !t.startsWith("#")) trusted.add(t);
                }
        } catch (Exception ignored) {}
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            AppDirs.writeAtomic(file, "# people you've approved Vyom to message (delete a line to be asked again)\n"
                    + String.join("\n", new TreeSet<>(trusted)) + "\n");
        } catch (Exception ignored) {}
    }
}
