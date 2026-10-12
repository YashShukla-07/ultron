/**
 * A tool's outcome. {@code data} is the tool's own declaration that {@code output} is raw MACHINE content (JSON, an
 * API payload, an HTTP response) — never prose to show as-is — so the engine always turns it into an answer, however
 * short it is, instead of guessing from the text.
 */
public record ToolResult(boolean ok, String output, String error, boolean retryable, boolean data) {

    /** Backwards-compatible 4-arg constructor: not declared as data. */
    public ToolResult(boolean ok, String output, String error, boolean retryable) {
        this(ok, output, error, retryable, false);
    }

    /** Backwards-compatible 3-arg constructor: retryable defaults to false. */
    public ToolResult(boolean ok, String output, String error) {
        this(ok, output, error, false);
    }

    public static ToolResult ok(String output) {
        return new ToolResult(true, output, null, false);
    }

    /** Success whose output is raw machine content (JSON / an API or HTTP payload) — see {@link #data}. */
    public static ToolResult data(String output) {
        return new ToolResult(true, output, null, false, true);
    }

    public static ToolResult fail(String error) {
        return new ToolResult(false, null, error, false);
    }

    /** A failure the caller should RETRY (timeout, rate-limit, transient network error). */
    public static ToolResult transientFail(String error) {
        return new ToolResult(false, null, error, true);
    }
}
