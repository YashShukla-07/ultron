import java.util.List;
import java.util.Map;

public interface Tool {
    enum Risk { SAFE, WRITE, DANGEROUS }
    String name();
    String description();
    Risk risk();
    List<String> argNames();
    default List<String> requiredArgs() { return argNames(); }
    ToolResult run(Map<String, Object> args);
}