import java.util.LinkedHashMap;
import java.util.Map;

public class Backends {
    private final Map<String, Backend> map = new LinkedHashMap<>();
    public void add(Backend b) { map.put(b.name().split(":")[0], b); map.put(b.name(), b); }
    public Backend get(String name) {
        Backend b = map.get(name);
        if (b != null && !name.equals("local") && !b.isReady()) {
            System.out.println("  (backend '" + name + "' not ready, falling back to local...)");
            return map.get("local");
        }
        return b;
    }
}
