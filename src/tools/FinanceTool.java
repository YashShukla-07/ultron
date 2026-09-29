import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * finance - a read-only stock/index quote lookup, via Stooq's free CSV endpoint (NO API KEY). This is
 * deliberately QUOTE-ONLY: Vyom must never execute a trade or give personalised investment advice (that is a
 * hard prohibition), so this tool only REPORTS a price. SAFE (read-only network call to a fixed endpoint).
 */
public class FinanceTool implements Tool {

    public String name() { return "finance"; }
    public String description() {
        return "Look up a stock or index quote (read-only, no trading). Args: symbol (a ticker, e.g. 'AAPL', "
             + "'MSFT', '^spx'; US tickers get '.us' added automatically). Returns the latest price, day "
             + "open/high/low and volume. Does NOT place trades or give investment advice.";
    }
    public List<String> argNames() { return List.of("symbol"); }
    public List<String> requiredArgs() { return List.of("symbol"); }
    public Risk risk() { return Risk.SAFE; }
    public String planHint() { return "use me to look up a stock/index PRICE — never for buying, selling, or investment advice"; }

    public ToolResult run(Map<String, Object> args) {
        if (Abort.stopped()) return Abort.stoppedResult();
        String symbol = Proc.str(args, "symbol");
        if (symbol == null) return ToolResult.fail("need 'symbol' (a ticker, e.g. AAPL)");
        String s = symbol.strip();
        // Stooq wants a suffixed symbol for US equities (aapl.us). Leave indices (^...) and already-suffixed alone.
        String q = (s.contains(".") || s.startsWith("^")) ? s.toLowerCase() : s.toLowerCase() + ".us";

        try {
            String url = "https://stooq.com/q/l/?s=" + URLEncoder.encode(q, StandardCharsets.UTF_8)
                    + "&f=sd2t2ohlcv&h&e=csv";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(java.time.Duration.ofSeconds(20))   // bound a stalled response (Http.CLIENT sets only a connect timeout)
                    .header("User-Agent", Http.nextUa()).GET().build();
            HttpResponse<String> resp = Http.CLIENT.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) return ToolResult.fail("quote service returned " + resp.statusCode());
            String[] lines = resp.body().strip().split("\\R");
            if (lines.length < 2) return ToolResult.fail("no data for symbol \"" + symbol + "\"");
            // Header: Symbol,Date,Time,Open,High,Low,Close,Volume
            String[] f = lines[1].split(",");
            if (f.length < 8 || f[6].equalsIgnoreCase("N/D"))
                return ToolResult.fail("no quote found for \"" + symbol + "\" (check the ticker)");
            StringBuilder sb = new StringBuilder();
            sb.append(f[0].toUpperCase()).append("  ").append(f[6]).append('\n');
            sb.append("date ").append(f[1]).append(' ').append(f[2]).append('\n');
            sb.append("open ").append(f[3]).append("  high ").append(f[4])
              .append("  low ").append(f[5]).append("  vol ").append(f[7]);
            return ToolResult.ok(sb.toString());
        } catch (Exception e) {
            return ToolResult.fail("quote lookup failed: " + e.getMessage());
        }
    }
}
