import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * mac - macOS system integration the agent previously lacked: read/write system & app preferences
 * (`defaults`), read/write Keychain items (`security`), run an Automator workflow, and run arbitrary
 * AppleScript. Fills the "no system-prefs / Keychain / Automator" gaps. DANGEROUS: every op either
 * changes system state or touches secrets, so all of it runs through the Gate.
 */
public class MacTool implements Tool {

    public String name() { return "mac"; }

    public String description() {
        return "macOS system integration. Args: op = "
             + "defaults-read (domain,key), defaults-write (domain,key,value,optional type bool|int|float|string), "
             + "keychain-get (service,account), keychain-set (service,account,value), "
             + "automator (path to .workflow), or applescript (script text). "
             + "Changes system settings or secrets, so it asks for approval.";
    }

    public List<String> argNames() {
        return List.of("op", "domain", "key", "value", "type", "service", "account", "path", "script");
    }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.DANGEROUS; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op'");

        switch (op.toLowerCase()) {
            case "defaults-read" -> {
                String dom = Proc.str(args, "domain");
                if (dom == null) return ToolResult.fail("defaults-read needs 'domain'");
                List<String> c = new ArrayList<>(List.of("defaults", "read", dom));
                String key = Proc.str(args, "key");
                if (key != null) c.add(key);
                return Proc.run(c, 15);
            }
            case "defaults-write" -> {
                String dom = Proc.str(args, "domain"), key = Proc.str(args, "key"), val = Proc.str(args, "value");
                if (dom == null || key == null || val == null)
                    return ToolResult.fail("defaults-write needs 'domain', 'key', 'value'");
                List<String> c = new ArrayList<>(List.of("defaults", "write", dom, key));
                String type = Proc.str(args, "type");
                if (type != null) c.add("-" + type.toLowerCase());
                c.add(val);
                ToolResult r = Proc.run(c, 15);
                return r.ok() ? ToolResult.ok("set " + dom + " " + key + " = " + val) : r;
            }
            case "keychain-get" -> {
                String svc = Proc.str(args, "service"), acct = Proc.str(args, "account");
                if (svc == null || acct == null) return ToolResult.fail("keychain-get needs 'service' and 'account'");
                return Proc.run(List.of("security", "find-generic-password", "-s", svc, "-a", acct, "-w"), 15);
            }
            case "keychain-set" -> {
                String svc = Proc.str(args, "service"), acct = Proc.str(args, "account"), val = Proc.str(args, "value");
                if (svc == null || acct == null || val == null)
                    return ToolResult.fail("keychain-set needs 'service', 'account', 'value'");
                // -U updates if the item already exists
                ToolResult r = Proc.run(List.of("security", "add-generic-password",
                        "-s", svc, "-a", acct, "-w", val, "-U"), 15);
                return r.ok() ? ToolResult.ok("stored keychain item " + svc + "/" + acct) : r;
            }
            case "automator" -> {
                String path = Proc.str(args, "path");
                if (path == null) return ToolResult.fail("automator needs 'path' to a .workflow");
                return Proc.run(List.of("automator", path), 120);
            }
            case "applescript" -> {
                String script = Proc.str(args, "script");
                if (script == null) return ToolResult.fail("applescript needs 'script'");
                return Osa.run(script, 60);
            }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
    }
}
