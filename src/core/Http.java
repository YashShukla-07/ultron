import java.net.http.HttpClient;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Http - one shared HTTP toolkit for Vyom's outward-facing tools.
 *
 * Before this, every tool built its own HttpClient and (worse) re-implemented the same
 * User-Agent rotation + retry-on-throttle logic by hand - so a fix to one didn't reach the
 * others. This centralises the three things they all actually need:
 *   - CLIENT    : one pooled, redirect-following client (connection reuse across tools).
 *   - nextUa()  : rotate realistic desktop UAs so a single fingerprint isn't throttled faster.
 *   - retryable(): the shared "worth another try" status set (202 throttle / 429 / transient 5xx).
 *
 * It deliberately does NOT wrap Kavach - callers still route through Kavach.callApi/browse for the
 * allowlist + SSRF guard. This is just the shared plumbing beneath that.
 */
public final class Http {

    private Http() {}

    /** One shared client: pooled connections, follows redirects (Bing /ck/a -> real URL, etc.). */
    public static final HttpClient CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    /**
     * One shared client for the AI hot path (local Ollama/colibrì + the cloud models + the health watchdog).
     *
     * Every one of those sites used to build its OWN HttpClient — and each HttpClient carries a dedicated
     * SelectorManager thread plus its own per-destination connection pool. Six clients meant six idle selector
     * threads and six cold pools, so back-to-back calls to the SAME endpoint (e.g. localhost Ollama from Ai,
     * AiRouter and Prahari) each re-opened a connection. Sharing ONE client collapses those to a single selector
     * thread and a single warm pool, so repeat calls reuse the live connection (lower per-call latency, less
     * native memory).
     *
     * Redirects are NEVER followed (matches the old per-site default — an API POST must not silently downgrade to
     * a GET on a 3xx), and the connect timeout is moderate; every AI call already sets a per-REQUEST timeout, which
     * bounds the whole exchange (connect included), so a shared connect timeout can never slow a probe.
     */
    public static final HttpClient AI = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5))
            .build();

    // Realistic desktop UAs - a single static UA gets fingerprinted and rate-limited sooner.
    private static final String[] UAS = {
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36",
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:126.0) Gecko/20100101 Firefox/126.0",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.4 Safari/605.1.15",
    };
    private static final AtomicInteger UA_ROT = new AtomicInteger();

    /** Next User-Agent in the rotation. */
    public static String nextUa() { return UAS[Math.floorMod(UA_ROT.getAndIncrement(), UAS.length)]; }

    /** Statuses worth a retry: 202 = "accepted, slow down" (DuckDuckGo), 429 = rate limit, 5xx = transient. */
    public static boolean retryable(int code) {
        return code == 202 || code == 429 || code == 500 || code == 502 || code == 503 || code == 504;
    }

    /** Sleep that preserves the interrupt flag (so a shut-down pool actually stops). */
    public static void sleep(long ms) {
        if (SpeakStream.cancelled()) return;
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
