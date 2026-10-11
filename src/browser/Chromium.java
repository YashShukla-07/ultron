import me.friwi.jcefmaven.CefAppBuilder;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.browser.CefBrowser;
import java.io.File;
import java.util.function.Consumer;

/**
 * Chromium - Vyom's embedded-browser subsystem (JCEF / Chromium 146, WebGL2/WebGPU).
 *
 * A first-class organ like Prahari/Kavach/Netra/Vaani, but for the web: it owns the whole CEF lifecycle.
 * Init is lazy and one-time - the FIRST use downloads ~150 MB of Chromium into ~/vyom-workspace/jcef-bundle
 * (cached forever after), off the FX thread, streaming progress to the HUD. After that it hands WebFrames a
 * live browser. This is the modern engine JavaFX's built-in WebView can't be (no WebGL there).
 *
 * Fail-soft: if CEF can't init (offline first run, etc.) the subsystem records the error and WebFrames show
 * a friendly message - Vyom itself never crashes.
 */
public final class Chromium {
    private static final Chromium INSTANCE = new Chromium();
    public static Chromium get() { return INSTANCE; }

    private volatile CefApp app;
    private volatile boolean initing = false;
    private volatile boolean failed = false;
    private volatile String status = "idle";
    private Consumer<String> progress = s -> {};

    private Chromium() {
        // Listed by Lifecycle for the readout, but deliberately NOT stopped by it: CEF must go LAST at quit because
        // its shutdown may Runtime.halt(0) — VyomUI.stop() calls Lifecycle.shutdownAll() first, then this.
        final Chromium self = this;
        Lifecycle.resource("chromium", Lifecycle.Kind.PROCESS,
                "web engine: starts on first web.open; never idle-disposed (macOS embedding); shut down LAST at quit")
            .up(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.ready(); } })
            .ours(new java.util.function.BooleanSupplier() { public boolean getAsBoolean() { return self.ready(); } })
            .register();
    }

    public boolean ready()  { return app != null; }
    public boolean failed() { return failed; }
    public String  status() { return status; }
    public String  summary(){ return app != null ? "chromium ready" : (failed ? "chromium " + status : "chromium " + status); }
    public boolean ok()     { return !failed; }
    public void onProgress(Consumer<String> p) { this.progress = (p != null) ? p : s -> {}; }

    /**
     * Ensure CEF is initialized, then call onReady (or onError). Safe to call repeatedly; the heavy init
     * happens exactly once, on a background thread (so the first-run download never freezes the HUD).
     */
    public synchronized void ensure(Consumer<CefApp> onReady, Consumer<Throwable> onError) {
        if (app != null)  { onReady.accept(app); return; }
        if (failed)       { onError.accept(new IllegalStateException(status)); return; }
        if (initing) {     // an init is already running -> wait for it without starting a second CefApp
            new Thread(() -> {
                while (initing) { try { Thread.sleep(150); } catch (InterruptedException e) { break; } }
                if (app != null) onReady.accept(app); else onError.accept(new IllegalStateException(status));
            }, "chromium-wait").start();
            return;
        }
        initing = true; status = "starting…"; progress.accept(status);
        new Thread(() -> {
            try {
                CefAppBuilder b = new CefAppBuilder();
                b.setInstallDir(new File(AppDirs.workspace(), "jcef-bundle"));   // download once, reuse forever
                b.getCefSettings().windowless_rendering_enabled = false;         // windowed -> hosted in a real native window
                b.setProgressHandler((state, percent) -> {
                    String msg = String.valueOf(state) + (percent >= 0 ? " " + (int) percent + "%" : "");
                    status = msg; progress.accept(msg);
                });
                // Clean-shutdown handshake (fixes the macOS SIGTRAP in TempWindowMac::~TempWindowMac at quit):
                // once CEF finishes tearing itself down we halt the JVM ourselves, so its native atexit teardown -
                // which crashes on macOS - never runs. shutdown() below kicks this off via CefApp.dispose().
                b.setAppHandler(new me.friwi.jcefmaven.MavenCefAppHandlerAdapter() {
                    @Override public void stateHasChanged(CefApp.CefAppState state) {
                        if (state == CefApp.CefAppState.TERMINATED) Runtime.getRuntime().halt(0);
                    }
                });
                CefApp built = b.build();
                app = built;
                status = "ready";
                progress.accept("ready");
                initing = false;
                onReady.accept(built);
            } catch (Throwable t) {
                failed = true; initing = false;
                status = "failed: " + t.getMessage();
                progress.accept(status);
                onError.accept(t);
            }
        }, "chromium-init").start();
    }

    /** Create a browser for {@code url}. MUST be called after ensure() has succeeded (app != null).
     *  Windowed/heavyweight: the returned browser's UI component goes into a real top-level native window
     *  (JavaFX's SwingNode can't composite a heavyweight CEF surface on macOS -> it renders blank there). */
    public CefBrowser newBrowser(String url) {
        CefClient client = app.createClient();
        return client.createBrowser(url, false, false);   // false = windowed/heavyweight -> real native window
    }

    public String version() { return app != null ? app.getVersion().toString() : "(not initialized)"; }

    public void dispose() {
        try { if (app != null) app.dispose(); } catch (Throwable ignored) {}
        app = null;
    }

    /**
     * Shutdown for app exit. JCEF's CefApp installs its OWN JVM shutdown hook that disposes CEF, and on macOS that
     * teardown (Context::Destroy -> TempWindowMac::~TempWindowMac -> NSWindow close) SIGTRAPs - crashing the app on
     * every quit once a browser has been opened. Disposing it ourselves hits the exact same code, so there's no
     * "clean" dispose to do here. The fix: Runtime.halt() terminates the JVM WITHOUT running any shutdown hooks, so
     * JCEF's crashing dispose hook never fires. This is safe to do late in exit - stop() runs before the JVM's
     * shutdown-hook phase, after our own cleanup (ollama etc.) has already run. No-op if CEF never started, so a
     * Vyom session that never opened a web window exits completely normally. Safe to call on the FX thread.
     */
    public void shutdown() {
        if (app == null) return;                 // CEF never started -> let the JVM exit normally
        Runtime.getRuntime().halt(0);            // skip ALL shutdown hooks, incl. JCEF's crashing dispose hook
    }
}
