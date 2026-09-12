import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandler;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Kavach (कवच - "shield/armor") - Vyom's security agent: the single choke-point every
 * OUTBOUND INTERNET call passes through. It does NOT rewrite the HTTP layer - it GUARDS a
 * request and then delegates to the CALLER'S OWN HttpClient, so for legitimate domains the
 * request and result are byte-identical.
 *
 * Two modes:
 *   callApi(...) - strict domain ALLOWLIST (only the providers Vyom actually uses).
 *   browse(...)  - for web.fetch only: any PUBLIC host, but blocks SSRF targets
 *                  (loopback / private / link-local / cloud-metadata IPs, non-http(s) schemes).
 * Both enforce a hard wall-clock timeout backstop and a max response size, and FAIL CLOSED:
 * any doubt -> deny fast with a KavachException (never hang). Callers already catch exceptions
 * and fall back, so a denial surfaces as their normal failure.
 *
 * LOCAL/OFFLINE paths (ollama 127.0.0.1, the 14B) never call Kavach - if Kavach failed on every
 * call, only internet features would degrade; local Vyom keeps working fully. Deterministic, no
 * LLM; thread-safe (immutable allowlist, atomic counter, no shared mutable state).
 */
public final class Kavach {

    /** the one shared shield. */
    public static final Kavach I = new Kavach();

    /** strict allowlist for API/provider calls (callApi mode) - the hosts Vyom legitimately uses. */
    private static final Set<String> ALLOW = Set.of(
        "api.groq.com",
        "api.mistral.ai",
        "openrouter.ai",
        "generativelanguage.googleapis.com",
        "image.pollinations.ai",
        "api.cloudflare.com",
        // HuggingFace moved its OpenAI-compatible inference to the router host; NVIDIA NIM is a first-party,
        // keyed provider. Both are wired into the model roster (CloudModel.hfOf / nvidiaOf) and return 200 -
        // they were only ever blocked here because their hosts were missing from this allowlist.
        "api-inference.huggingface.co",
        "router.huggingface.co",
        "integrate.api.nvidia.com",
        // web.search backends (multi-provider fallback chain, all key-free):
        //   api.duckduckgo.com  - Instant Answer JSON (direct factual answers)
        //   lite/html.duck...   - full-text result scraping (lite is the most rate-limit resistant)
        //   www.bing.com        - independent fallback engine when DDG soft-throttles (202/429)
        "api.duckduckgo.com",
        "lite.duckduckgo.com",
        "html.duckduckgo.com",
        "www.bing.com",
        // YouTube Data API v3 (youtube.play search/channel/embeddable checks go through callApi).
        // NOTE: the WebView embed loads via WebKit's OWN networking, which does NOT pass through Kavach.
        "www.googleapis.com",
        "youtube.googleapis.com",
        "www.youtube.com",
        "youtube.com",
        "youtu.be");

    // hard backstops (set ABOVE the callers' own timeouts so they never preempt a legit call -
    // they only catch a true hang) + max response size.
    private static final long API_TIMEOUT_MS    = 130_000;
    private static final long BROWSE_TIMEOUT_MS  = 30_000;
    private static final long API_MAX_BYTES      = 8L * 1024 * 1024;
    private static final long BROWSE_MAX_BYTES   = 5L * 1024 * 1024;

    private final AtomicLong blocked = new AtomicLong();
    private volatile Consumer<String> log;   // null -> stdout

    private Kavach() {}

    public void setLog(Consumer<String> l) { this.log = l; }
    public long blockedCount() { return blocked.get(); }
    public String summary() { long b = blocked.get(); return b == 0 ? "kavach ok" : "kavach blocked " + b; }

    // ---- read-only introspection for the detail view (ALLOW is already an immutable Set.of) ----
    public java.util.Set<String> allowlist()   { return ALLOW; }
    public long apiTimeoutMs()    { return API_TIMEOUT_MS; }
    public long browseTimeoutMs() { return BROWSE_TIMEOUT_MS; }
    public long apiMaxBytes()     { return API_MAX_BYTES; }
    public long browseMaxBytes()  { return BROWSE_MAX_BYTES; }

    /** thrown to DENY a request. Unchecked so callers' existing catch(Exception) handles it as a normal failure. */
    public static final class KavachException extends RuntimeException {
        private static final long serialVersionUID = 1L;
        public KavachException(String m) { super(m); }
    }

    // ===================== API mode: strict allowlist =====================

    public <T> HttpResponse<T> callApi(HttpClient client, HttpRequest req, BodyHandler<T> handler) {
        URI u = req.uri();
        String host = u.getHost();
        if (!"https".equalsIgnoreCase(u.getScheme()))
            throw deny("blocked non-https API request to " + host);
        if (host == null || !ALLOW.contains(host.toLowerCase()))
            throw deny("blocked request to " + host + " (not allowlisted)");
        return guardedSend(client, req, handler, API_TIMEOUT_MS, API_MAX_BYTES, host);
    }

    // ===================== browse mode: web.fetch, SSRF-guarded =====================

    public <T> HttpResponse<T> browse(HttpClient client, HttpRequest req, BodyHandler<T> handler) {
        URI u = req.uri();
        String host = u.getHost();
        String scheme = u.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")))
            throw deny("blocked non-web scheme: " + scheme);
        if (isSsrfTarget(host))
            throw deny("blocked browse to internal/private host " + host);
        return guardedSend(client, req, handler, BROWSE_TIMEOUT_MS, BROWSE_MAX_BYTES, host);
    }

    /** true if the host is loopback / private / link-local / unresolvable (fail closed). */
    private static boolean isSsrfTarget(String host) {
        if (host == null || host.isBlank()) return true;
        String h = host.toLowerCase();
        if (h.equals("localhost") || h.endsWith(".localhost") || h.equals("metadata.google.internal")) return true;
        try {
            for (InetAddress a : InetAddress.getAllByName(host))
                if (a.isLoopbackAddress() || a.isAnyLocalAddress()
                        || a.isSiteLocalAddress() || a.isLinkLocalAddress()) return true;
        } catch (Exception e) {
            return true;   // can't resolve -> deny (fail closed)
        }
        return false;
    }

    // ===================== shared guard: timeout + size + delegate =====================

    private <T> HttpResponse<T> guardedSend(HttpClient client, HttpRequest req, BodyHandler<T> handler,
                                            long timeoutMs, long maxBytes, String host) {
        try {
            var fut = client
                    .sendAsync(req, limited(handler, maxBytes))
                    .orTimeout(timeoutMs, TimeUnit.MILLISECONDS);
            HttpResponse<T> res;
            while (true) {
                if (Abort.stopped()) {
                    fut.cancel(true);
                    throw new KavachException("stopped");
                }
                try {
                    res = fut.get(120, TimeUnit.MILLISECONDS);
                    break;
                } catch (TimeoutException e) {
                    /* still in flight — poll abort again */
                }
            }
            if (Abort.stopped()) {
                fut.cancel(true);
                throw new KavachException("stopped");
            }
            if (res.statusCode() / 100 != 2)
                note("non-2xx " + res.statusCode() + " from " + host);
            return res;
        } catch (Exception e) {
            if (Abort.stopped()) throw new KavachException("stopped");
            for (Throwable c = e; c != null; c = c.getCause())
                if (c instanceof KavachException) { blocked.incrementAndGet(); emit(((KavachException) c).getMessage()); throw (KavachException) c; }
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new KavachException("request to " + host + " failed: " + e.getClass().getSimpleName());
        }
    }

    /** body handler that rejects a response whose declared Content-Length exceeds the cap. */
    private static <T> BodyHandler<T> limited(BodyHandler<T> h, long max) {
        return info -> {
            long len = info.headers().firstValueAsLong("content-length").orElse(-1);
            if (len > max) throw new KavachException("response too large: " + len + " bytes");
            return h.apply(info);
        };
    }

    // ===================== logging (fail loud) =====================

    private KavachException deny(String msg) { blocked.incrementAndGet(); emit(msg); return new KavachException(msg); }

    /** loud: security denials go to the HUD activity feed. */
    private void emit(String line) {
        Consumer<String> l = log;
        if (l != null) l.accept("kavach: " + line);
        else System.out.println("kavach: " + line);
    }
    /** quiet: non-security anomalies (non-2xx) to stdout only, so the HUD isn't spammed. */
    private void note(String line) { System.out.println("kavach: " + line); }
}
