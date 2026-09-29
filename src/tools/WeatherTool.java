import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * weather - a dedicated current-conditions + short-forecast lookup. "What's the weather" is the canonical
 * example all over the codebase, yet there was no weather tool - it fell through to web.search. This uses
 * the Open-Meteo free API (NO API KEY): geocode the place name, then fetch current weather + a 3-day daily
 * forecast. SAFE (read-only network call to a fixed, trusted endpoint).
 */
public class WeatherTool implements Tool {

    public String name() { return "weather"; }
    public String description() {
        return "Current weather and a short forecast for a place. Args: location (a city/place name, e.g. "
             + "'Mumbai' or 'Paris, France'). Uses Open-Meteo (no API key). Returns current temperature, "
             + "conditions, wind, and the next 3 days' high/low.";
    }
    public List<String> argNames() { return List.of("location"); }
    public List<String> requiredArgs() { return List.of("location"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() { return "use me for the actual weather/forecast of a place — not web.search"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String loc = Proc.str(args, "location");
        if (loc == null) return ToolResult.fail("need 'location' (a city or place name)");
        try {
            // 1) geocode
            String geoUrl = "https://geocoding-api.open-meteo.com/v1/search?count=1&name="
                    + URLEncoder.encode(loc, StandardCharsets.UTF_8);
            String geo = get(geoUrl);
            if (geo == null) return ToolResult.fail("couldn't reach the geocoding service");
            String lat = jsonNum(geo, "latitude");
            String lon = jsonNum(geo, "longitude");
            if (lat == null || lon == null) return ToolResult.fail("couldn't find a place called \"" + loc + "\"");
            String placeName = jsonStr(geo, "name");
            String country = jsonStr(geo, "country");

            // 2) forecast
            String wxUrl = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon
                    + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code"
                    + "&daily=weather_code,temperature_2m_max,temperature_2m_min&forecast_days=3&timezone=auto";
            String wx = get(wxUrl);
            if (wx == null) return ToolResult.fail("couldn't reach the weather service");

            String temp = jsonNum(wx, "temperature_2m");
            String feels = jsonNum(wx, "apparent_temperature");
            String hum = jsonNum(wx, "relative_humidity_2m");
            String wind = jsonNum(wx, "wind_speed_10m");
            String code = jsonNum(wx, "weather_code");

            StringBuilder sb = new StringBuilder();
            sb.append("Weather for ").append(placeName == null ? loc : placeName);
            if (country != null) sb.append(", ").append(country);
            sb.append(":\n");
            sb.append("Now: ").append(temp).append("°C");
            if (feels != null) sb.append(" (feels ").append(feels).append("°C)");
            sb.append(", ").append(describe(code));
            if (hum != null) sb.append(", humidity ").append(hum).append("%");
            if (wind != null) sb.append(", wind ").append(wind).append(" km/h");
            sb.append('\n');

            // daily arrays
            String[] hi = jsonArray(wx, "temperature_2m_max");
            String[] lo = jsonArray(wx, "temperature_2m_min");
            String[] dates = jsonStrArray(wx, "time");
            if (hi != null && lo != null) {
                for (int i = 0; i < hi.length && i < 3; i++) {
                    sb.append(dates != null && i < dates.length ? dates[i] : ("Day " + (i + 1)))
                      .append(": ").append(lo[i]).append("–").append(hi[i]).append("°C\n");
                }
            }
            return ToolResult.ok(sb.toString().strip());
        } catch (Exception e) {
            return ToolResult.fail("weather lookup failed: " + e.getMessage());
        }
    }

    private static String get(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(java.time.Duration.ofSeconds(20))   // bound a stalled response (Http.CLIENT sets only a connect timeout)
                    .header("User-Agent", Http.nextUa()).GET().build();
            HttpResponse<String> resp = Http.CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200 ? resp.body() : null;
        } catch (Exception e) { return null; }
    }

    // --- tiny, dependency-free JSON scrapers (first occurrence of a key) ---
    private static String jsonNum(String json, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"" + java.util.regex.Pattern.quote(key) + "\"\\s*:\\s*(-?[0-9.]+)").matcher(json);
        return m.find() ? m.group(1) : null;
    }
    private static String jsonStr(String json, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"" + java.util.regex.Pattern.quote(key) + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return m.find() ? m.group(1) : null;
    }
    private static String[] jsonArray(String json, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\"" + java.util.regex.Pattern.quote(key) + "\"\\s*:\\s*\\[([^\\]]*)\\]").matcher(json);
        if (!m.find()) return null;
        String inner = m.group(1).strip();
        return inner.isEmpty() ? new String[0] : inner.split("\\s*,\\s*");
    }
    private static String[] jsonStrArray(String json, String key) {
        String[] raw = jsonArray(json, key);
        if (raw == null) return null;
        for (int i = 0; i < raw.length; i++) raw[i] = raw[i].replace("\"", "");
        return raw;
    }

    /** WMO weather-code -> a short human description (the common buckets). */
    private static String describe(String code) {
        if (code == null) return "—";
        int c;
        try { c = (int) Double.parseDouble(code); } catch (NumberFormatException e) { return "—"; }
        if (c == 0) return "clear sky";
        if (c <= 2) return "partly cloudy";
        if (c == 3) return "overcast";
        if (c <= 48) return "fog";
        if (c <= 57) return "drizzle";
        if (c <= 67) return "rain";
        if (c <= 77) return "snow";
        if (c <= 82) return "rain showers";
        if (c <= 86) return "snow showers";
        return "thunderstorm";
    }
}
