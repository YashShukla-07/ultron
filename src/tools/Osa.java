import java.util.List;

/**
 * Osa - tiny AppleScript helpers shared by the macOS integration tools (notify, calendar, email,
 * a11y, automator). {@link #quote} turns an arbitrary Java string into a safe AppleScript string
 * literal (escaping backslash and double-quote) so user text can never break out of the literal and
 * inject script - the AppleScript equivalent of parameterised queries. {@link #run} executes a script.
 */
final class Osa {

    private Osa() {}

    /** Wrap s as a quoted AppleScript string literal, escaping \ and ". */
    static String quote(String s) {
        if (s == null) s = "";
        return '"' + s.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /** Run an AppleScript source string via osascript, returning its result/stdout. */
    static ToolResult run(String script, int timeoutSec) {
        return Proc.run(List.of("osascript", "-e", script), timeoutSec);
    }
}
