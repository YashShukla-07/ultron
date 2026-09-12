import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SelfTool - a capability Vyom AUTHORS for himself at runtime (docs/JARVIS-ROADMAP.md, "self-authored tools").
 * The model proposes {@code name | RISK | description | command-template}; once created it becomes a callable
 * tool. Because a self-tool runs through {@code sh -c} (LocalBackend), this class is written defence-in-depth,
 * and EVERY check below is enforced at BOTH creation ({@code tool.create}) and load ({@code SelfToolLoader}),
 * so a hand-edited {@code self_tools.txt} can never smuggle in an unsafe tool either:
 *
 *   1. NAME    - plain lowercase identifier, no dots (kept clearly separate from core dotted tools).
 *   2. COMMAND - the first token (the executable) MUST be in {@link #SAFE_CMDS}: a conservative set of
 *                read-only text/date utilities with no code-exec, no network, no fs-mutation, no privilege.
 *   3. NO SHELL PLUMBING - the template may not contain ; | & $ ` < > \ ( ) or a newline, so a self-tool is
 *                exactly ONE command: no chaining, redirection, sub-shell, or variable/command substitution.
 *   4. DENYLIST - a belt-and-suspenders scan rejects dangerous words / secret paths even inside an arg name.
 *   5. PLACEHOLDERS - each {@code {arg}} must stand alone (whitespace/edge bounded), so it's always one word.
 *   6. ESCAPING - at run time every arg VALUE is POSIX single-quote escaped, making it inert data that can
 *                never break out of its word and inject shell - regardless of what the value contains.
 *   7. VALUE GUARD - an arg value that names a secret/credential path is refused before the command runs.
 *   8. RISK FLOOR - a self-tool is never SAFE; risk is clamped to at least WRITE, so EVERY execution is gated
 *                by the approval Gate (the user sees the exact command + escaped args and can decline).
 *
 * Creation itself ({@code tool.create}) is DANGEROUS, so the user approves a new capability before it exists.
 */
public class SelfTool implements Tool {

    /** Executables a self-tool may invoke: read-only text/inspection utilities only. Deliberately excludes
     *  awk/sed/find/xargs (code-exec / fs side effects), any interpreter, tee/cp/mv/rm (fs mutation),
     *  curl/wget/nc/ssh (network), env/open/osascript/sudo/... (arbitrary or privileged action). */
    public static final Set<String> SAFE_CMDS = Set.of(
        "echo", "printf", "cat", "head", "tail", "wc", "sort", "uniq", "cut", "tr", "grep", "egrep", "fgrep",
        "date", "seq", "basename", "dirname", "pwd", "uname", "rev", "fold", "nl", "paste", "comm", "expr",
        "shasum", "md5", "base64", "sw_vers", "hostname", "whoami", "cal");

    /** Dangerous substrings / secret markers rejected anywhere in a template (case-insensitive). */
    private static final String[] DENY = {
        "rm ", "rmdir", "sudo", "curl", "wget", "mkfs", "dd if", ":(){", "shutdown", "reboot", "chmod",
        "chown", "launchctl", "osascript", "eval", "exec", "python", "perl", "ruby", "node", "ssh", "scp",
        " nc ", "/dev/", "/etc/", "keys.env", ".checklink-keys", "id_rsa", ".ssh", ".aws", "credential",
        "defaults write", "killall", "pkill", "crontab", "diskutil", "networksetup", "systemsetup", "pmset" };

    /** Secret/credential path markers rejected in an arg VALUE at run time. */
    private static final String[] SECRET_VALUES = {
        "keys.env", ".checklink-keys", "id_rsa", "id_ed25519", "/.ssh", "/.aws", "/etc/", "credential", ".pem" };

    private static final Pattern NAME = Pattern.compile("^[a-z][a-z0-9_-]{1,30}$");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)\\}");

    private final String name, description, template;
    private final Risk risk;
    private final List<String> args;
    private final Backends backends;

    private SelfTool(String name, Risk risk, String description, String template, List<String> args, Backends backends) {
        this.name = name; this.risk = risk; this.description = description;
        this.template = template; this.args = args; this.backends = backends;
    }

    public String name() { return name; }
    public String description() { return description + "  [self-authored]"; }
    public Risk risk() { return risk; }
    public List<String> argNames() { return args; }
    public String template() { return template; }

    /** The stored line form: name | RISK | description | template. */
    public String toLine() { return name + " | " + risk + " | " + description + " | " + template; }

    public ToolResult run(Map<String, Object> a) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String cmd = template;
        for (String arg : args) {
            Object v = a.get(arg);
            if (v == null) return ToolResult.fail("missing arg: " + arg);
            String val = String.valueOf(v);
            String bad = unsafeValue(val);
            if (bad != null) return ToolResult.fail(bad);
            cmd = cmd.replace("{" + arg + "}", escape(val));
        }
        return backends.get("local").run(cmd);
    }

    /** POSIX single-quote escape: the value becomes one inert shell word, injection-proof. */
    public static String escape(String s) {
        if (s == null) s = "";
        return "'" + s.replace("'", "'\\''") + "'";
    }

    /** null if the value is safe to pass; otherwise the reason it's refused. */
    static String unsafeValue(String v) {
        if (v.indexOf('\0') >= 0) return "argument contains a null byte";
        String low = v.toLowerCase();
        for (String s : SECRET_VALUES) if (low.contains(s)) return "argument refers to a protected path (" + s + ")";
        return null;
    }

    /**
     * Full safety validation of a proposed self-tool. Returns null when SAFE to create, else a human reason.
     * This is the single gate both {@code tool.create} and {@code SelfToolLoader} call, so the rules can't drift.
     */
    public static String validate(String name, String riskStr, String description, String template) {
        if (name == null || !NAME.matcher(name).matches())
            return "name must be a plain lowercase identifier (letters/digits/_/-, no dots), 2-31 chars";
        if (description == null || description.isBlank()) return "a description is required";
        if (description.length() > 200) return "description too long (max 200)";
        if (template == null || template.isBlank()) return "a command template is required";
        if (template.length() > 500) return "command too long (max 500)";

        // 3. no shell plumbing - one command only, no chaining/redirection/substitution
        for (char c : new char[]{';', '|', '&', '$', '`', '<', '>', '\\', '(', ')', '\n', '\r'})
            if (template.indexOf(c) >= 0) return "command may not contain shell character '" + c + "' (one plain command only)";

        // braces are allowed ONLY as {arg} placeholders
        String noPlaceholders = PLACEHOLDER.matcher(template).replaceAll(" ");
        if (noPlaceholders.indexOf('{') >= 0 || noPlaceholders.indexOf('}') >= 0)
            return "the only braces allowed are {arg} placeholders";

        // 4. denylist scan (belt-and-suspenders, even inside an arg name)
        String low = template.toLowerCase();
        for (String d : DENY) if (low.contains(d)) return "command contains a disallowed term: '" + d.strip() + "'";

        // 2. first token must be an allowlisted, safe executable
        String[] tok = template.strip().split("\\s+");
        String cmd0 = tok[0];
        if (cmd0.startsWith("{")) return "the command must start with a fixed program name, not an argument";
        if (!SAFE_CMDS.contains(cmd0))
            return "'" + cmd0 + "' is not an allowed command. Allowed: " + new java.util.TreeSet<>(SAFE_CMDS);

        // 5. every placeholder must stand alone (whitespace/edge bounded) so escaping yields one clean word
        Matcher m = PLACEHOLDER.matcher(template);
        while (m.find()) {
            int s = m.start(), e = m.end();
            boolean leftOk  = s == 0 || Character.isWhitespace(template.charAt(s - 1));
            boolean rightOk = e == template.length() || Character.isWhitespace(template.charAt(e));
            if (!leftOk || !rightOk) return "placeholder " + m.group() + " must be surrounded by spaces (it's substituted as one whole argument)";
        }
        return null;
    }

    /** Clamp a requested risk: a self-tool is NEVER SAFE - always at least WRITE, so every run is gated. */
    public static Risk clampRisk(String riskStr) {
        try {
            Risk r = Risk.valueOf(riskStr == null ? "WRITE" : riskStr.strip().toUpperCase());
            return r == Risk.SAFE ? Risk.WRITE : r;
        } catch (Exception e) { return Risk.WRITE; }
    }

    /** Build a validated SelfTool, or null if it fails any check (used by create + load). */
    public static SelfTool build(String name, String riskStr, String description, String template, Backends backends) {
        if (validate(name, riskStr, description, template) != null) return null;
        List<String> args = new ArrayList<>();
        Matcher m = PLACEHOLDER.matcher(template);
        while (m.find()) if (!args.contains(m.group(1))) args.add(m.group(1));
        if (args.size() > 6) return null;   // keep the surface small
        return new SelfTool(name.strip(), clampRisk(riskStr), description.strip(), template.strip(), args, backends);
    }

    /** Parse a stored line (name | RISK | description | template), re-validating every field. */
    public static SelfTool parse(String line, Backends backends) {
        if (line == null) return null;
        line = line.strip();
        if (line.isEmpty() || line.startsWith("#")) return null;
        String[] p = line.split("\\|", 4);
        if (p.length < 4) return null;
        return build(p[0].strip(), p[1].strip(), p[2].strip(), p[3].strip(), backends);
    }
}
