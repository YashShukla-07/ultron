import java.util.LinkedHashMap;
import java.util.Map;

public class Backends {
    private final Map<String, Backend> map = new LinkedHashMap<>();
    public void add(Backend b) { map.put(b.name().split(":")[0], b); map.put(b.name(), b); }
    public Backend get(String name) { return map.get(name); }
}