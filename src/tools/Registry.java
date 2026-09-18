import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;

public class Registry {

    private final Map<String, Tool> tools = new LinkedHashMap<>();

    /**
     * Add a tool to the live catalog.  A tool name is an authority boundary: plans, saved
     * approvals, and the HUD all address it by name.  Never let a late-loaded plugin silently
     * replace a built-in (or another plugin) under that authority.  Callers that intentionally
     * replace their own plugin unregister it first.
     *
     * @return true when the tool was added; false for a null/invalid/duplicate tool.
     */
    public synchronized boolean register(Tool tool) {
        if (tool == null) return false;
        String name;
        try { name = tool.name(); } catch (Throwable ignored) { return false; }
        if (name == null || name.isBlank() || !name.equals(name.strip())) return false;
        if (tools.containsKey(name)) return false;
        tools.put(name, tool);
        return true;
    }

    public synchronized Tool get(String name) {
        return tools.get(name);
    }

    /** Remove a tool by name (used to retire a self-authored tool live); returns it, or null if absent. */
    public synchronized Tool unregister(String name) {
        return tools.remove(name);
    }

    /** Snapshot rather than a live map view: plugins can be added from the HUD while the planner reads the catalog. */
    public synchronized Collection<Tool> all() {
        return new ArrayList<>(tools.values());
    }
}
