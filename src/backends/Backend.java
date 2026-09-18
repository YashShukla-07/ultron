import java.util.Map;

public interface Backend {
    String name();
    ToolResult run(String command);
    /** Check if the backend is available/reachable. Defaults to true. */
    default boolean isReady() { return true; }
}
