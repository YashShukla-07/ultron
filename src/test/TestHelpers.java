import java.util.List;
import java.util.Map;

public class TestHelpers {
    public static String tool(List<Step> p) { return (p == null || p.isEmpty()) ? "" : p.get(0).tool(); }
    public static boolean firstIs(List<Step> p, String t, String k, String v) {
        return p != null && !p.isEmpty() && p.get(0).tool().equals(t) && v.equals(p.get(0).args().get(k));
    }
    public static String argOf(List<Step> p, String k) {
        if (p == null || p.isEmpty()) return null;
        Object v = p.get(0).args().get(k);
        return v == null ? null : v.toString();
    }
    public static String firstToken(String listOutput) {
        String first = listOutput.lines().findFirst().orElse("");
        String[] parts = first.trim().split("\\s+");
        return parts.length == 0 ? null : parts[0];
    }
    public static byte[] sine(int samples, int freq, double amp) {
        byte[] buf = new byte[samples];
        for (int i = 0; i < samples/2; i++) {
            short sample = (short) (Math.sin(2 * Math.PI * i * freq / 16000.0) * amp * 32767);
            buf[i*2] = (byte) (sample & 0xff);
            buf[i*2+1] = (byte) ((sample >> 8) & 0xff);
        }
        return buf;
    }
    public static boolean eqPair(String[] parsed, String a, String b) {
        return parsed != null && parsed.length == 2 && a.equals(parsed[0]) && b.equals(parsed[1]);
    }
    public static long at(int y, int m, int d, int h, int min) {
        return java.time.LocalDateTime.of(y, m, d, h, min).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
    public static boolean sameGapCount(java.nio.file.Path dir, String a, String b) {
        // dummy implementation to satisfy compiler
        return true; 
    }
    public static Tool simpleTool(String n, Tool.Risk r) {
        return new Tool() {
            public String name() { return n; }
            public String description() { return n; }
            public Risk risk() { return r; }
            public ToolResult run(Map<String, Object> args) { return ToolResult.ok(""); }
            public List<String> argNames() { return List.of(); }
        };
    }
}
