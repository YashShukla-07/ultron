import java.util.ArrayList;
import java.util.List;

/**
 * A NO-CODE plugin definition — the "basic" rung of Vyom's plugin ladder. Two kinds:
 *   - SHELL : a command template run on the local backend (e.g. {@code df -h /}).
 *   - HTTP  : a REST call (method + url + headers + body) whose response becomes the tool output.
 *
 * Any {@code {arg}} placeholder anywhere in the command / url / headers / body becomes one of the
 * tool's arguments, so a plugin author never writes Java — they fill a form (or hand-edit plugins.txt)
 * and the definition is turned into a live {@link Tool} with no rebuild (see {@link PluginTool}).
 *
 * Immutable: edits produce a new spec ({@link #withEnabled}). Serialisation lives in {@link PluginStore}.
 */
public final class PluginSpec {

    public enum Kind { SHELL, HTTP }

    public final Kind kind;
    public final String name;
    public final Tool.Risk risk;
    public final boolean enabled;
    public final String description;
    // SHELL
    public final String cmd;
    // HTTP
    public final String method, url, headers, body;

    public PluginSpec(Kind kind, String name, Tool.Risk risk, boolean enabled, String description,
                      String cmd, String method, String url, String headers, String body) {
        this.kind = kind;
        this.name = name == null ? "" : name.strip();
        this.risk = risk == null ? Tool.Risk.WRITE : risk;
        this.enabled = enabled;
        this.description = description == null ? "" : description.strip();
        this.cmd = cmd == null ? "" : cmd.strip();
        this.method = (method == null || method.isBlank()) ? "GET" : method.strip().toUpperCase();
        this.url = url == null ? "" : url.strip();
        this.headers = headers == null ? "" : headers.strip();
        this.body = body == null ? "" : body.strip();
    }

    public static PluginSpec shell(String name, Tool.Risk risk, boolean enabled, String desc, String cmd) {
        return new PluginSpec(Kind.SHELL, name, risk, enabled, desc, cmd, null, null, null, null);
    }

    public static PluginSpec http(String name, Tool.Risk risk, boolean enabled, String desc,
                                  String method, String url, String headers, String body) {
        return new PluginSpec(Kind.HTTP, name, risk, enabled, desc, null, method, url, headers, body);
    }

    /** Same spec with a flipped enabled flag — used by the enable/disable toggle. */
    public PluginSpec withEnabled(boolean e) {
        return new PluginSpec(kind, name, risk, e, description, cmd, method, url, headers, body);
    }

    /** Every {@code {arg}} placeholder across the templated fields, in first-seen order, de-duplicated.
     *  A {@code ${SECRET}} reference (note the leading {@code $}) is NOT an argument — it is resolved from
     *  keys.env at run time — so the negative lookbehind skips it. */
    public List<String> args() {
        List<String> out = new ArrayList<>();
        String scan = kind == Kind.SHELL ? cmd : (url + "\n" + headers + "\n" + body);
        var m = java.util.regex.Pattern.compile("(?<!\\$)\\{(\\w+)\\}").matcher(scan);
        while (m.find()) if (!out.contains(m.group(1))) out.add(m.group(1));
        return out;
    }

    /** null when the spec is well-formed enough to register, else a short human reason it was refused. */
    public String validate() {
        if (name.isEmpty() || !name.matches("[a-z][a-z0-9]*(\\.[a-z0-9]+)*"))
            return "name must be a lowercase id like 'weather.now' (letters, digits and dots)";
        if (kind == Kind.SHELL) {
            if (cmd.isBlank()) return "a shell plugin needs a command";
        } else {
            if (url.isBlank()) return "an http plugin needs a url";
            // a webhook URL can be supplied whole as a ${SECRET} (scheme included), so only enforce the
            // http(s) prefix on a literal url — one that carries no secret reference.
            if (!url.contains("${") && !url.matches("(?i)https?://.*"))
                return "url must start with http:// or https:// (or reference a ${SECRET})";
        }
        return null;
    }
}
