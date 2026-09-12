import java.util.LinkedHashMap;
import java.util.Collection;
import java.util.Map;

public class Registry {

    private final Map<String, Tool> tools = new LinkedHashMap<>();

    public void register(Tool tool) {
        tools.put(tool.name(), tool);
    }

    public Tool get(String name) {
        return tools.get(name);
    }

    /** Remove a tool by name (used to retire a self-authored tool live); returns it, or null if absent. */
    public Tool unregister(String name) {
        return tools.remove(name);
    }

    public Collection<Tool> all() {
        return tools.values();
    }
}