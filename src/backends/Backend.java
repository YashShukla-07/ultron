import java.util.Map;

public interface Backend {
    String name();
    ToolResult run(String command);
}