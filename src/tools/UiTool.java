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
 * BACKGROUND BY DEFAULT: the acting ops do NOT bring the app to the front or steal focus - they poke the
 * app's Accessibility elements in place (perform AXPress on a control, set a field's value directly), which
 * works on a non-frontmost window. Pass show=true only when the user actually wants the app brought forward.
 * The one exception is keystroke input (type/key): the OS routes keystrokes to whatever is focused, so those
 * ops can't target a specific background app - use setvalue + click (AXPress) for a quiet flow, or show=true.
 *
 * Ops:
 *   apps                                   - list the visible app process names
 *   launch    | app [| show]               - ensure app is running WITHOUT showing it (open -g); show=true foregrounds
 *   activate  | app                        - bring an app to the front (explicit foreground)
 *   dump      | app [| max]                - outline the front window's accessible controls (role | name)
 *   click     | app | target [| show]      - press the first control whose name/title/description matches (AXPress, in place)
 *   setvalue  | app | target | value       - set a text field/area's value directly (quiet; no focus change)
 *   type      | text [| app | show]        - type into the focused control (keystroke; needs show=true to target an app)
 *   key       | key  [| app | show]        - press a key/combo: return, tab, esc, up, cmd+f, cmd+shift+n (keystroke)
 *   menu      | app | path [| show]         - click a menu-bar path, e.g. path="File>New Window" or "Edit>Find>Find…"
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
        return "Operate any Mac app by its real controls (Accessibility), IN THE BACKGROUND by default - it "
             + "does not bring the app to the front. Args: op (apps|launch|activate|dump|click|setvalue|type|"
             + "key|menu). app=<app name>, target=<control name>, value=<text>, text=<text to type>, "
             + "key=<return|tab|esc|cmd+f|cmd+shift+n>, path=<Menu>Item> for op=menu, max=<n> for dump, "
             + "show=true to bring the app forward (default background). Use this to DO tasks inside apps quietly "
             + "(send a message, click a button, fill a field); if dump is empty, fall back to screen.read+input.";
    }
    public List<String> argNames() { return List.of("op", "app", "target", "value", "text", "key", "path", "max", "show"); }
    public List<String> requiredArgs() { return List.of("op"); }
    public Risk risk() { return Risk.WRITE; }
    public String planHint() {
        return "do a task inside a desktop app quietly in the background (fill a field, press a button, send a message) without bringing it to the screen; the reliable alternative to a web version or asking the user";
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
        boolean fg    = isTrue(Proc.str(args, "show"));   // default false => stay in the background, don't steal focus

        switch (op) {
            case "apps":
                return finish(Osa.run(
                    "tell application \"System Events\" to get name of every process whose visible is true", 15));

            case "launch": {
                if (app == null) return ToolResult.fail("launch needs 'app'");
                // `open -g` starts/reopens the app WITHOUT bringing it to the foreground; without -g it foregrounds.
                List<String> argv = fg ? List.of("open", "-a", app) : List.of("open", "-g", "-a", app);
                ToolResult r = Proc.run(argv, 12);
                return r.ok() ? ToolResult.ok((fg ? "opened " : "launched (background) ") + app) : finish(r);
            }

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
                ToolResult r = Osa.run(clickScript(app, target, fg), 25);
                return r.ok() ? ToolResult.ok("clicked: " + target + " (in " + app + (fg ? "" : ", background") + ")") : finish(r);
            }

            case "setvalue": {
                if (app == null || target == null || value == null)
                    return ToolResult.fail("setvalue needs 'app', 'target' and 'value'");
                ToolResult r = Osa.run(setValueScript(app, target, value, fg), 25);
                return r.ok() ? ToolResult.ok("set " + target + " = " + value + " (in " + app + (fg ? "" : ", background") + ")") : finish(r);
            }

            case "type": {
                if (text == null) return ToolResult.fail("type needs 'text'");
                // keystrokes go to whatever's focused; targeting a specific app needs it foreground.
                if (app != null && !fg)
                    return ToolResult.fail("type sends keystrokes to the focused app, so it can't stay in the "
                        + "background for '" + app + "'. Use setvalue to fill a field quietly, click (AXPress) to "
                        + "press a button, or pass show=true to bring " + app + " forward and type.");
                ToolResult r = Osa.run(typeScript(fg ? app : null, text), 15);
                return r.ok() ? ToolResult.ok("typed: " + text) : finish(r);
            }

            case "key": {
                if (key == null) return ToolResult.fail("key needs 'key' (e.g. return, tab, esc, cmd+f)");
                String cmd = keystrokeCmd(key);
                if (cmd == null) return ToolResult.fail("unsupported key: '" + key
                        + "' (try return|tab|esc|space|delete|up|down|left|right|home|end or a combo like cmd+f)");
                if (app != null && !fg)
                    return ToolResult.fail("key sends keystrokes to the focused app, so it can't stay in the "
                        + "background for '" + app + "'. Use click (AXPress) on the button, or pass show=true.");
                ToolResult r = Osa.run(keyScript(fg ? app : null, cmd), 12);
                return r.ok() ? ToolResult.ok("pressed: " + key) : finish(r);
            }

            case "menu": {
                if (app == null || path == null) return ToolResult.fail("menu needs 'app' and 'path' (e.g. File>New)");
                String script = menuScript(app, path, fg);
                if (script == null) return ToolResult.fail("path must have at least Menu>Item, e.g. 'File>New Window'");
                ToolResult r = Osa.run(script, 20);
                return r.ok() ? ToolResult.ok("menu: " + path + " (in " + app + ")") : finish(r);
            }

            default:
                return ToolResult.fail("unknown op: " + op
                        + " (use apps|launch|activate|dump|click|setvalue|type|key|menu)");
        }
    }

    /** truthy parse for the show flag: true/yes/1/on (case-insensitive); everything else (incl. null) is false. */
    private static boolean isTrue(String s) {
        if (s == null) return false;
        s = s.trim().toLowerCase();
        return s.equals("true") || s.equals("yes") || s.equals("1") || s.equals("on");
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

    /** Press the first descendant of the front window whose name/title/description matches {@code target}.
     *  Uses AXPress (works on a NON-frontmost window) so a background app can be driven; falls back to click.
     *  Only brings the app forward when {@code fg} is set. */
    static String clickScript(String app, String target, boolean fg) {
        return "tell application \"System Events\"\n"
             + "tell process " + Osa.quote(app) + "\n"
             + (fg ? "set frontmost to true\n" : "")
             + "set theTarget to " + Osa.quote(target) + "\n"
             + "set didClick to false\n"
             + "repeat with el in (entire contents of front window)\n"
             + "try\n"
             + "if (name of el is theTarget) or (title of el is theTarget) or (description of el is theTarget) then\n"
             + "try\n perform action \"AXPress\" of el\n on error\n click el\n end try\n"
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

    /** Set the value of the first matching text field/area directly (fills a field with NO focus change, so it
     *  works quietly on a background window). Only brings the app forward when {@code fg} is set. */
    static String setValueScript(String app, String target, String value, boolean fg) {
        return "tell application \"System Events\"\n"
             + "tell process " + Osa.quote(app) + "\n"
             + (fg ? "set frontmost to true\n" : "")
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

    /** Build a nested System Events script that clicks a menu-bar path like "File>New Window" or "A>B>C".
     *  Only brings the app forward when {@code fg} is set (menu AXPress works on a background process too). */
    static String menuScript(String app, String path, boolean fg) {
        List<String> seg = new ArrayList<>();
        for (String s : path.split(">")) { s = s.trim(); if (!s.isEmpty()) seg.add(s); }
        if (seg.size() < 2) return null;

        StringBuilder s = new StringBuilder();
        s.append("tell application \"System Events\"\n");
        s.append("tell process ").append(Osa.quote(app)).append("\n");
        if (fg) s.append("set frontmost to true\n");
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
