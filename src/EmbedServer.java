import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * EmbedServer - a tiny loopback HTTP server that serves a YouTube-embed wrapper page.
 *
 * WHY: loading https://www.youtube.com/embed/<id> as the WebView's TOP-LEVEL document sends no HTTP
 * Referer, and YouTube now rejects that with player "error 153". Hosting the embed inside an <iframe>
 * on a real http page makes the browser send Referer = this page's URL, which YouTube accepts for any
 * normally-embeddable video. We bind on 127.0.0.1 only (never exposed off-box), on an ephemeral port,
 * started lazily on first use and reused thereafter.
 */
final class EmbedServer {

    private static HttpServer server;
    private static int port;

    private EmbedServer() {}

    /** URL for a page that embeds video {@code id} in an iframe; falls back to the raw embed URL on error. */
    static synchronized String urlFor(String id) {
        try {
            if (server == null) start();
            return "http://localhost:" + port + "/" + id;   // YouTube treats localhost as a valid embed origin
        } catch (Exception e) {
            return "https://www.youtube.com/embed/" + id + "?autoplay=1&rel=0";
        }
    }

    private static void start() throws Exception {
        // bind to whatever "localhost" resolves to, so the client (which requests localhost) always reaches it
        server = HttpServer.create(new InetSocketAddress(java.net.InetAddress.getByName("localhost"), 0), 0);
        port = server.getAddress().getPort();
        server.createContext("/", ex -> {
            String vid = ex.getRequestURI().getPath().replaceAll("[^A-Za-z0-9_-]", "");
            // Use YouTube's IFrame Player API rather than a raw /embed/ iframe: it builds the CLEAN player
            // (just the video + minimal controls, no full-site header/search), and sets the origin/referer
            // correctly (fixes "error 153"). autoplay is attempted on ready (may need one click if the
            // browser blocks unmuted autoplay - then only the poster + play button shows, no page chrome).
            String html = "<!doctype html><html><head><meta charset=\"utf-8\">"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}"
                + "#player{width:100%;height:100%}</style></head><body><div id=\"player\"></div>"
                + "<script>var t=document.createElement('script');t.src='https://www.youtube.com/iframe_api';"
                + "document.head.appendChild(t);function onYouTubeIframeAPIReady(){window.__vyomYT=new YT.Player('player',"
                + "{videoId:'" + vid + "',width:'100%',height:'100%',playerVars:{autoplay:1,rel:0,"
                + "modestbranding:1,playsinline:1,iv_load_policy:3,fs:1},"
                + "events:{onReady:function(e){try{e.target.playVideo();}catch(_){}}}});}"
                // Java (WebEngine.executeScript) drives these to power the minimized media chip.
                + "window.vyomPlay=function(){try{window.__vyomYT.playVideo();}catch(_){}};"
                + "window.vyomPause=function(){try{window.__vyomYT.pauseVideo();}catch(_){}};"
                + "window.vyomSeek=function(d){try{var p=window.__vyomYT;p.seekTo(p.getCurrentTime()+d,true);}catch(_){}};"
                + "window.vyomVol=function(v){try{window.__vyomYT.setVolume(v);}catch(_){}};"
                + "window.vyomState=function(){try{var p=window.__vyomYT;return [p.getPlayerState(),p.getCurrentTime(),p.getDuration(),p.getVolume()].join(',');}catch(_){return '';}};"
                + "</script>"
                + "</body></html>";
            byte[] b = html.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.setExecutor(null);
        server.start();
    }
}
