import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * SkillLoader - Vyom's Skills system (the Claude-Code "skills" gap): authored, reusable capability packs the
 * mind loads ON DEMAND instead of carrying in every prompt. A skill is a Markdown file with a small YAML-ish
 * frontmatter block:
 * <pre>
 * ---
 * name: release-notes
 * description: Draft release notes from a git log in Yash's house style
 * ---
 * (the instructions / procedure the model should follow when this skill applies)
 * </pre>
 *
 * This is the progressive-disclosure trick that keeps an agent sharp: {@code skill.list} shows only each
 * skill's one-line description (cheap, always available); {@code skill.load} pulls the full body only when a
 * task actually calls for it. It complements the LEARNED stores (Playbook / Lessons) with things Yash (or a
 * shared pack) writes by hand.
 *
 * Skills are read from {@code <workspace>/skills/} and the project's {@code skills/} folder; the frontmatter
 * parser is pure + static so the unit suite covers it without touching disk.
 */
public final class SkillLoader {

    private SkillLoader() {}

    /** A loaded skill: identity + one-line summary + the full instruction body, and where it came from. */
    public record Skill(String name, String description, String body, String source) {}

    /** Directories searched for {@code *.md} skills, workspace first (user-owned), then the repo's skills/. */
    public static List<Path> dirs() {
        List<Path> out = new ArrayList<>();
        out.add(Path.of(AppDirs.workspace(), "skills"));
        String home = System.getProperty("user.home");
        out.add(Path.of(home, "ALPHAP", "ultron", "skills"));
        return out;
    }

    /** Split a skill file into (name, description, body). Pure + static (unit-tested). A file without valid
     *  frontmatter still loads: the name falls back to {@code fallbackName} and the whole text is the body. */
    public static Skill parse(String text, String fallbackName) {
        String name = fallbackName, description = "";
        String body = text == null ? "" : text;
        if (text != null) {
            String t = text.replace("\r\n", "\n").replace('\r', '\n').stripLeading();   // normalise line endings
            if (t.startsWith("---")) {
                int firstNl = t.indexOf('\n');
                // closing fence must come strictly AFTER the opening '---' line, else there's no real frontmatter
                int end = firstNl < 0 ? -1 : t.indexOf("\n---", firstNl);
                if (firstNl > 0 && end > firstNl) {
                    String front = t.substring(firstNl + 1, end);
                    body = t.substring(end + 4).stripLeading();
                    for (String line : front.split("\n")) {
                        int c = line.indexOf(':');
                        if (c <= 0) continue;
                        String k = line.substring(0, c).strip().toLowerCase();
                        String v = line.substring(c + 1).strip();
                        if (v.length() >= 2 && ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))))
                            v = v.substring(1, v.length() - 1);
                        if (k.equals("name") && !v.isBlank()) name = v;
                        else if (k.equals("description") && !v.isBlank()) description = v;
                    }
                }
            }
        }
        return new Skill(name, description, body, fallbackName);
    }

    /** Every available skill, de-duplicated by name (workspace wins over repo), sorted by name. */
    public static List<Skill> all() {
        Map<String, Skill> byName = new LinkedHashMap<>();
        for (Path dir : dirs()) {
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> s = Files.list(dir)) {
                s.filter(p -> {
                    String fn = p.getFileName().toString().toLowerCase();
                    return fn.endsWith(".md") || fn.endsWith(".skill");
                }).sorted().forEach(p -> {
                    try {
                        String base = p.getFileName().toString().replaceAll("\\.(md|skill)$", "");
                        Skill sk = parse(Files.readString(p), base);
                        byName.putIfAbsent(sk.name(), new Skill(sk.name(), sk.description(), sk.body(), p.toString()));
                    } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
        List<Skill> out = new ArrayList<>(byName.values());
        out.sort(Comparator.comparing(Skill::name));
        return out;
    }

    /** Find a skill by name (case-insensitive), or null. */
    public static Skill find(String name) {
        if (name == null) return null;
        for (Skill s : all()) if (s.name().equalsIgnoreCase(name.strip())) return s;
        return null;
    }
}
