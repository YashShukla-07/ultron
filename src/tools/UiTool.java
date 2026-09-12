import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ui - GENERAL macOS app automation via the Accessibility API (System Events). This is Vyom's reliable
 * backbone for "do a task in any app": instead of guessing pixels, it reads an app's REAL controls and
 * drives them by name - click a button, pick a menu item, set a text field, type, press keys. It pairs
 * with the vision fallback (screen.read + input) for apps that expose no accessibility tree (games,
 * some canvases): when {@code dump} comes back empty, the planner should fall back to screen.read/input.
 *
 * Ops:
 *   apps                                   - list the visible app process names
 *   activate  | app                        - bring an app to the front
 *   dump      | app [| max]                - outline the front window's accessible controls (role | name)
 *   click     | app | target               - click the first control whose name/title/description matches
 *   setvalue  | app | target | value       - set a text field/area's value directly (most reliable "type")
 *   type      | text [| app]               - type text into the focused control (keystroke)
 *   key       | key  [| app]               - press a key or combo: return, tab, esc, up, cmd+f, cmd+shift+n
 *   menu      | app | path                 - click a menu-bar path, e.g. path="File>New Window" or "Edit>Find>Find…"
 *
 * SAFETY: every app/target/value/text is passed through {@link Osa#quote}, so user text can never break
 * out of the AppleScript string literal and inject script (parameterised-query discipline). Acting in
 * another app on the user's behalf is a real side effect, so the whole tool is WRITE => gated by the Gate
 * on every call. Requires the one-time macOS "Accessibility" permission for Vyom; if it's missing, every
 * op returns a single clear instruction instead of a raw AppleScript error.
 */
public class UiTool implements Tool {

    public String name() { return "ui"; }
    public String description() {
        return "Operate any Mac app by its real controls (Accessibility). Args: op "
             + "(apps|activate|dump|click|setvalue|type|key|menu). app=<app name>, target=<control name>, "
             + "value=<text>, text=<text to type>, key=<return|tab|esc|up|down|cmd+f|cmd+shift+n>, "
             + "path=<Menu>Item> for op=menu, max=<n> for dump. Use this to DO tasks inside apps "
             + "(send a message, click a button, use a menu); if dump is empty, fall back to screen.read+input.";
    }
    public List<String> argNames() { return List.of("op", "app", "target", "value", "text", "key", "path", "max"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "do a task inside a desktop app — click a button, pick a menu, fill a field, type & send a message; the reliable alternative to opening a web version or asking the user to do it";
    }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String op = Proc.str(args, "op");
        if (op == null) return ToolResult.fail("need 'op' (apps|activate|dump|click|setvalue|type|key|menu)");
        op = op.toLowerCase();

        String app    = Proc.str(args, "app");
        String target = Proc.str(args, "target");
        String value  = Proc.str(args, "value");
        String text   = Proc.str(args, "text");
        String key    = Proc.str(args, "key");
        String path   = Proc.str(args, "path");

        switch (op) {
            case "apps":
                return finish(Osa.run(
                    "tell application \"System Events\" to get name of every process whose visible is true", 15));

            case "activate": {
                if (app == null) return ToolResult.fail("activate needs 'app'");
                ToolResult r = Osa.run("tell application " + Osa.quote(app) + " to activate", 10);
                return r.ok() ? ToolResult.ok("activated " + app) : finish(r);
            }

            case "dump": {
                if (app == null) return ToolResult.fail("dump needs 'app'");
                int max = parseMax(Proc.str(args, "max"), 120);
                return finish(Osa.run(dumpScript(app, max), 25));
            }

            case "click": {
                if (app == null || target == null) return ToolResult.fail("click needs 'app' and 'target'");
                ToolResult r = Osa.run(clickScript(app, target), 25);
                return r.ok() ? ToolResult.ok("clicked: " + target + " (in " + app + ")") : finish(r);
            }

            case "setvalue": {
                if (app == null || target == null || value == null)
                    return ToolResult.fail("setvalue needs 'app', 'target' and 'value'");
                ToolResult r = Osa.run(setValueScript(app, target, value), 25);
                return r.ok() ? ToolResult.ok("set " + target + " = " + value + " (in " + app + ")") : finish(r);
            }

            case "type": {
                if (text == null) return ToolResult.fail("type needs 'text'");
                ToolResult r = Osa.run(typeScript(app, text), 15);
                return r.ok() ? ToolResult.ok("typed: " + text) : finish(r);
            }

            case "key": {
                if (key == null) return ToolResult.fail("key needs 'key' (e.g. return, tab, esc, cmd+f)");
                String cmd = keystrokeCmd(key);
                if (cmd == null) return ToolResult.fail("unsupported key: '" + key
                        + "' (try return|tab|esc|space|delete|up|down|left|right|home|end or a combo like cmd+f)");
                ToolResult r = Osa.run(keyScript(app, cmd), 12);
                return r.ok() ? ToolResult.ok("pressed: " + key) : finish(r);
            }

            case "menu": {
                if (app == null || path == null) return ToolResult.fail("menu needs 'app' and 'path' (e.g. File>New)");
                String script = menuScript(app, path);
                if (script == null) return ToolResult.fail("path must have at least Menu>Item, e.g. 'File>New Window'");
                ToolResult r = Osa.run(script, 20);
                return r.ok() ? ToolResult.ok("menu: " + path + " (in " + app + ")") : finish(r);
            }

            default:
                return ToolResult.fail("unknown op: " + op
                        + " (use apps|activate|dump|click|setvalue|type|key|menu)");
        }
    }

    /** Map a raw osascript failure to something the user can act on - especially the missing-permission case. */
    private static ToolResult finish(ToolResult r) {
        if (r.ok()) return r;
        String e = r.error() == null ? "" : r.error().toLowerCase();
        if (e.contains("assistive access") || e.contains("not allowed") || e.contains("1002") || e.contains("-25211"))
            return ToolResult.fail("Vyom needs macOS Accessibility permission to control apps. Grant it in "
                + "System Settings > Privacy & Security > Accessibility (enable Vyom), then try again.");
        if (e.contains("front window") || e.contains("invalid index") || e.contains("-1719"))
            return ToolResult.fail("couldn't reach that app's window - make sure it's open and has a window in front.");
        return r;
    }

    private static int parseMax(String s, int def) {
        if (s == null) return def;
        try { int n = Integer.parseInt(s.trim()); return n > 0 && n <= 1000 ? n : def; }
        catch (NumberFormatException e) { return def; }
    }

    // ---- AppleScript builders (package-visible + pure, so the test suite can assert escaping/shape) ----

    /** Outline the front window's accessible controls as "role | name" lines, bounded to {@code max}. */
    static String dumpScript(String app, int max) {
        return "tell application \"System Events\"\n"
             + "tell process " + Osa.quote(app) + "\n"
             + "set out to \"\"\n"
             + "set n to 0\n"
             + "repeat with el in (entire contents of front window)\n"
             + "try\n"
             + "set r to (role of el as text)\n"
             + "set nm to \"\"\n"
             + "try\n set nm to (name of el as text)\n end try\n"
             + "if nm is \"\" then\n try\n set nm to (title of el as text)\n end try\n end if\n"
             + "if nm is \"\" then\n try\n set nm to (description of el as text)\n end try\n end if\n"
             + "set out to out & r & \" | \" & nm & linefeed\n"
             + "set n to n + 1\n"
             + "if n > " + max + " then exit repeat\n"
             + "end try\n"
             + "end repeat\n"
             + "if out is \"\" then return \"(no accessible controls - this app may not expose its UI; use screen.read + input instead)\"\n"
             + "return out\n"
             + "end tell\n"
             + "end tell";
    }

    /** Click the first descendant of the front window whose name/title/description matches {@code target}. */
    static String clickScript(String app, String target) {
        return "tell application \"System Events\"\n"
             + "tell process " + Osa.quote(app) + "\n"
             + "set frontmost to true\n"
             + "set theTarget to " + Osa.quote(target) + "\n"
             + "set didClick to false\n"
             + "repeat with el in (entire contents of front window)\n"
             + "try\n"
             + "if (name of el is theTarget) or (title of el is theTarget) or (description of el is theTarget) then\n"
             + "click el\n"
             + "set didClick to true\n"
             + "exit repeat\n"
             + "end if\n"
             + "end try\n"
             + "end repeat\n"
             + "if not didClick then error \"no control matching: \" & theTarget\n"
             + "return \"clicked\"\n"
             + "end tell\n"
             + "end tell";
    }

    /** Set the value of the first matching text field/area directly (the most reliable way to fill a field). */
    static String setValueScript(String app, String target, String value) {
        return "tell application \"System Events\"\n"
             + "tell process " + Osa.quote(app) + "\n"
             + "set frontmost to true\n"
             + "set theTarget to " + Osa.quote(target) + "\n"
             + "set didSet to false\n"
             + "repeat with el in (entire contents of front window)\n"
             + "try\n"
             + "if (name of el is theTarget) or (title of el is theTarget) or (description of el is theTarget) then\n"
             + "set value of el to " + Osa.quote(value) + "\n"
             + "set didSet to true\n"
             + "exit repeat\n"
             + "end if\n"
             + "end try\n"
             + "end repeat\n"
             + "if not didSet then error \"no field matching: \" & theTarget\n"
             + "return \"set\"\n"
             + "end tell\n"
             + "end tell";
    }

    /** Keystroke {@code text} into whatever control is focused, optionally activating {@code app} first. */
    static String typeScript(String app, String text) {
        String activate = app == null ? "" :
            "tell application " + Osa.quote(app) + " to activate\ndelay 0.2\n";
        return activate + "tell application \"System Events\" to keystroke " + Osa.quote(text);
    }

    /** Run a prepared System Events keystroke/key-code command, optionally activating {@code app} first. */
    static String keyScript(String app, String keystrokeCmd) {
        String activate = app == null ? "" :
            "tell application " + Osa.quote(app) + " to activate\ndelay 0.2\n";
        return activate + "tell application \"System Events\" to " + keystrokeCmd;
    }

    /**
     * Translate a friendly key spec into a System Events command. Single keys map to a keystroke or key
     * code; a "+"-joined combo (cmd+f, cmd+shift+n) becomes a keystroke-with-modifiers. Returns null for
     * anything unrecognised so the caller can refuse cleanly rather than run a broken script.
     */
    static String keystrokeCmd(String key) {
        if (key == null) return null;
        String k = key.trim().toLowerCase();
        if (k.isEmpty()) return null;

        if (k.contains("+")) {
            List<String> mods = new ArrayList<>();
            String base = null;
            for (String part : k.split("\\+")) {
                switch (part.trim()) {
                    case "cmd": case "command": mods.add("command down"); break;
                    case "shift": mods.add("shift down"); break;
                    case "opt": case "option": case "alt": mods.add("option down"); break;
                    case "ctrl": case "control": mods.add("control down"); break;
                    case "": break;
                    default: base = part.trim();
                }
            }
            if (base == null || base.length() != 1 || mods.isEmpty()) return null;
            return "keystroke " + Osa.quote(base) + " using {" + String.join(", ", mods) + "}";
        }

        switch (k) {
            case "return": case "enter":     return "keystroke return";
            case "tab":                      return "keystroke tab";
            case "space":                    return "keystroke space";
            case "escape": case "esc":       return "key code 53";
            case "delete": case "backspace": return "key code 51";
            case "forwarddelete":            return "key code 117";
            case "up":                       return "key code 126";
            case "down":                     return "key code 125";
            case "left":                     return "key code 123";
            case "right":                    return "key code 124";
            case "home":                     return "key code 115";
            case "end":                      return "key code 119";
            case "pageup":                   return "key code 116";
            case "pagedown":                 return "key code 121";
            default:
                return k.length() == 1 ? "keystroke " + Osa.quote(k) : null;
        }
    }

    /** Build a nested System Events script that clicks a menu-bar path like "File>New Window" or "A>B>C". */
    static String menuScript(String app, String path) {
        List<String> seg = new ArrayList<>();
        for (String s : path.split(">")) { s = s.trim(); if (!s.isEmpty()) seg.add(s); }
        if (seg.size() < 2) return null;

        StringBuilder s = new StringBuilder();
        s.append("tell application \"System Events\"\n");
        s.append("tell process ").append(Osa.quote(app)).append("\n");
        s.append("set frontmost to true\n");
        s.append("tell menu bar 1\n");
        s.append("tell menu bar item ").append(Osa.quote(seg.get(0))).append("\n");
        s.append("tell menu 1\n");
        for (int i = 1; i < seg.size() - 1; i++) {                    // walk submenus
            s.append("tell menu item ").append(Osa.quote(seg.get(i))).append("\n");
            s.append("tell menu 1\n");
        }
        s.append("click menu item ").append(Osa.quote(seg.get(seg.size() - 1))).append("\n");
        for (int i = 1; i < seg.size() - 1; i++) { s.append("end tell\n"); s.append("end tell\n"); }
        s.append("end tell\n");   // menu 1
        s.append("end tell\n");   // menu bar item
        s.append("end tell\n");   // menu bar 1
        s.append("end tell\n");   // process
        s.append("end tell");     // application
        return s.toString();
    }
}
