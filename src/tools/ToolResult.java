public record ToolResult(boolean ok, String output, String error, boolean retryable) {

    /** Backwards-compatible 3-arg constructor: retryable defaults to false. */
    public ToolResult(boolean ok, String output, String error) {
        this(ok, output, error, false);
    }

    public static ToolResult ok(String output) {
        return new ToolResult(true, output, null, false);
    }

    public static ToolResult fail(String error) {
        return new ToolResult(false, null, error, false);
    }

    /** A failure the caller should RETRY (timeout, rate-limit, transient network error). */
    public static ToolResult transientFail(String error) {
        return new ToolResult(false, null, error, true);
    }
}
