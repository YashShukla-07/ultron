import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes the no-code plugin definitions in {@code ~/vyom-workspace/plugins.txt}.
 *
 * Format is a sequence of blocks, each opened by a {@code [plugin]} marker followed by {@code key=value}
 * lines — self-describing and safe to hand-edit, and it grows cleanly into the Phase-2 manifest:
 *
 *   [plugin]
 *   type=http          (sh | shell | http)
 *   name=weather.now
 *   risk=SAFE          (SAFE | WRITE | DANGEROUS)
 *   enabled=true
 *   desc=Current weather for a city
 *   method=GET
 *   url=https://wttr.in/{city}?format=3
 *   headers=User-Agent: Vyom
 *   body=
 *
 * For BACKWARD COMPATIBILITY the loader also accepts the old single-line shell format
 * ({@code name | risk | desc | command-template}); those are migrated to blocks on the next save.
 * Parsing/serialisation are pure String functions ({@link #parse}/{@link #serialize}) so they are unit-tested
 * without touching disk; {@link #load}/{@link #save} wrap them with file IO and never throw to the caller.
 */
public final class PluginStore {

    private PluginStore() {}

    private static Path file() { return Paths.get(AppDirs.workspace(), "plugins.txt"); }

    public static List<PluginSpec> load() {
        try {
            Path f = file();
            if (!Files.exists(f)) return new ArrayList<>();
            return parse(Files.readString(f));
        } catch (Exception e) {
            System.out.println("  plugin store read failed: " + e.getMessage());
            return new ArrayList<>();
        }
    }

    public static void save(List<PluginSpec> specs) {
        try {
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, serialize(specs));
        } catch (Exception e) {
            System.out.println("  plugin store write failed: " + e.getMessage());
        }
    }

    // ---- pure String <-> model (unit-tested directly) ----

    public static List<PluginSpec> parse(String text) {
        List<PluginSpec> out = new ArrayList<>();
        if (text == null) return out;
        java.util.Map<String, String> cur = null;
        for (String raw : text.split("\n", -1)) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (line.equalsIgnoreCase("[plugin]")) {
                if (cur != null) addBlock(out, cur);
                cur = new java.util.LinkedHashMap<>();
                continue;
            }
            int eq = line.indexOf('=');
            if (cur != null && eq > 0) {                      // key=value inside a block
                cur.put(line.substring(0, eq).strip().toLowerCase(), line.substring(eq + 1).strip());
            } else if (cur == null && line.contains("|")) {   // legacy: name | risk | desc | template
                PluginSpec legacy = parseLegacy(line);
                if (legacy != null) out.add(legacy);
            }
        }
        if (cur != null) addBlock(out, cur);
        return out;
    }

    private static void addBlock(List<PluginSpec> out, java.util.Map<String, String> b) {
        String name = b.getOrDefault("name", "").strip();
        if (name.isEmpty()) return;
        String type = b.getOrDefault("type", "sh").strip().toLowerCase();
        Tool.Risk risk = risk(b.get("risk"));
        boolean enabled = !"false".equalsIgnoreCase(b.getOrDefault("enabled", "true").strip());
        String desc = b.getOrDefault("desc", "");
        if (type.equals("http")) {
            out.add(PluginSpec.http(name, risk, enabled, desc,
                    b.getOrDefault("method", "GET"), b.getOrDefault("url", ""),
                    b.getOrDefault("headers", ""), b.getOrDefault("body", "")));
        } else {
            out.add(PluginSpec.shell(name, risk, enabled, desc, b.getOrDefault("cmd", "")));
        }
    }

    private static PluginSpec parseLegacy(String line) {
        String[] p = line.split("\\|");
        if (p.length < 4) return null;
        return PluginSpec.shell(p[0].strip(), risk(p[1]), true, p[2].strip(), p[3].strip());
    }

    private static Tool.Risk risk(String s) {
        if (s == null) return Tool.Risk.SAFE;
        try { return Tool.Risk.valueOf(s.strip().toUpperCase()); }
        catch (Exception e) { return Tool.Risk.SAFE; }
    }

    public static String serialize(List<PluginSpec> specs) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Vyom no-code plugins — managed from the Plugins panel; safe to hand-edit.\n");
        sb.append("# Each block starts with [plugin]. type=sh|http. {arg} placeholders become tool arguments.\n\n");
        for (PluginSpec s : specs) {
            sb.append("[plugin]\n");
            sb.append("type=").append(s.kind == PluginSpec.Kind.HTTP ? "http" : "sh").append('\n');
            sb.append("name=").append(s.name).append('\n');
            sb.append("risk=").append(s.risk).append('\n');
            sb.append("enabled=").append(s.enabled).append('\n');
            sb.append("desc=").append(oneLine(s.description)).append('\n');
            if (s.kind == PluginSpec.Kind.HTTP) {
                sb.append("method=").append(s.method).append('\n');
                sb.append("url=").append(oneLine(s.url)).append('\n');
                sb.append("headers=").append(oneLine(s.headers)).append('\n');
                sb.append("body=").append(oneLine(s.body)).append('\n');
            } else {
                sb.append("cmd=").append(oneLine(s.cmd)).append('\n');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** Values are single-line (newlines would break the key=value grammar); collapse any that slipped in. */
    private static String oneLine(String s) {
        return s == null ? "" : s.replace("\r", " ").replace("\n", " ").strip();
    }
}
