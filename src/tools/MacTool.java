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
             + "automator (path to .workflow), applescript (script text), "
             + "volume (value 0-100, or 'mute'/'unmute'), brightness (value 0-100), "
             + "dnd (value on|off — Do Not Disturb / Focus), or wifi (value on|off). "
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
            case "volume" -> {
                String v = Proc.str(args, "value");
                if (v == null) return ToolResult.fail("volume needs 'value' (0-100, or mute/unmute)");
                if (v.equalsIgnoreCase("mute")) return once(Osa.run("set volume with output muted", 10), "muted");
                if (v.equalsIgnoreCase("unmute")) return once(Osa.run("set volume without output muted", 10), "unmuted");
                int pct = pct(v);
                if (pct < 0) return ToolResult.fail("volume 'value' must be 0-100 or mute/unmute");
                return once(Osa.run("set volume output volume " + pct, 10), "volume = " + pct + "%");
            }
            case "brightness" -> {
                String v = Proc.str(args, "value");
                int pct = pct(v);
                if (pct < 0) return ToolResult.fail("brightness needs 'value' 0-100");
                // The `brightness` CLI (brew) takes 0.0-1.0. Fall back to a clear message if it isn't installed.
                if (!Proc.has("brightness"))
                    return ToolResult.fail("setting brightness needs the 'brightness' CLI (brew install brightness)");
                return once(Proc.run(List.of("brightness", String.valueOf(pct / 100.0)), 10), "brightness = " + pct + "%");
            }
            case "dnd", "focus" -> {
                String v = Proc.str(args, "value");
                if (v == null) return ToolResult.fail("dnd needs 'value' (on|off)");
                boolean on = v.equalsIgnoreCase("on") || v.equalsIgnoreCase("true");
                // Toggle Focus/Do Not Disturb via the Shortcuts action (stable across recent macOS).
                if (!Proc.has("shortcuts"))
                    return ToolResult.fail("toggling Do Not Disturb needs the macOS 'shortcuts' CLI");
                String name = on ? "Turn On Do Not Disturb" : "Turn Off Do Not Disturb";
                ToolResult r = Proc.run(List.of("shortcuts", "run", name), 15);
                if (!r.ok()) return ToolResult.fail("couldn't toggle Do Not Disturb — create a Shortcut named \""
                        + name + "\" (Set Focus action), or toggle it from Control Center");
                return ToolResult.ok("Do Not Disturb " + (on ? "on" : "off"));
            }
            case "wifi" -> {
                String v = Proc.str(args, "value");
                if (v == null) return ToolResult.fail("wifi needs 'value' (on|off)");
                boolean on = v.equalsIgnoreCase("on") || v.equalsIgnoreCase("true");
                // Resolve the Wi-Fi device (usually en0) rather than hardcoding it.
                ToolResult dev = Proc.run(List.of("sh", "-c",
                        "networksetup -listallhardwareports | awk '/Wi-Fi|AirPort/{getline; print $2; exit}'"), 10);
                String iface = dev.ok() && dev.output() != null && !dev.output().isBlank()
                        ? dev.output().strip() : "en0";
                ToolResult r = Proc.run(List.of("networksetup", "-setairportpower", iface, on ? "on" : "off"), 15);
                return r.ok() ? ToolResult.ok("Wi-Fi (" + iface + ") " + (on ? "on" : "off")) : r;
            }
            default -> { return ToolResult.fail("unknown op: " + op); }
        }
    }

    /** Parse a 0-100 percentage; -1 if missing or out of range. */
    private static int pct(String v) {
        if (v == null) return -1;
        try {
            int n = (int) Math.round(Double.parseDouble(v.strip().replace("%", "")));
            return (n < 0 || n > 100) ? -1 : n;
        } catch (NumberFormatException e) { return -1; }
    }

    /** Map a bare osascript success onto a friendlier message. */
    private static ToolResult once(ToolResult r, String okMsg) {
        return r.ok() ? ToolResult.ok(okMsg) : r;
    }
}
