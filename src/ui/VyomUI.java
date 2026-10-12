import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.Cursor;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.GaussianBlur;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.*;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.concurrent.Worker;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import java.lang.management.ManagementFactory;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Scanner;

/**
 * VyomUI - the unified Vyom app. Click the icon -> this opens -> the real Vyom engine
 * runs inside it. The orb is Vyom's face; around it a heads-up display shows live
 * telemetry, an activity feed of the engine's work, and a chat transcript.
 *
 * Refined amber-on-black identity: warm near-black base, amber (#F0902E) accents,
 * translucent "glass" cards with a soft glow. Default package so it can build the
 * engine classes directly.
 */
public class VyomUI extends Application {

    // ---- palette (refined amber-on-black) ----
    private static final String BASE   = "#050302";           // warm near-black
    private static final String AMBER  = "#F0902E";           // primary accent
    private static final String BRIGHT = "#FFB25A";           // highlight
    private static final String DIM    = "#9A5A20";           // muted accent
    private static final String INK     = "#E8C9A0";          // warm body text
    private static final String GLASS  = "rgba(22,13,6,0.55)";// card fill
    private static final String STROKE = "rgba(240,144,46,0.28)"; // card border
    private static final String OKGRN  = "#57E389";
    private static final String OFFRED = "#E0603A";
    private static final String MONO   = "'SF Mono','Menlo',System-ui,Arial,monospace";
    private static final String SANS   = "System-ui, 'San Francisco', 'Helvetica Neue', Arial, sans-serif";

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Orb orb;
    private VoiceOutput voiceOut;
    private final SpeechToText stt = new SpeechToText();
    private Wake wake;
    private VyomEngine vyom;
    private Stage stage;
    private final OllamaManager ollama = new OllamaManager();
    private final Powertrain powertrain = new Powertrain(ollama);   // supervises the local engines (launch/health/restart)

    // HUD nodes
    private Label procLabel, procSub, voiceState, toolLabel, routeLabel, cpuLabel, ramLabel;
    private Label prahariLabel, kavachLabel, netraLabel, vaaniLabel, karaLabel, buddhiLabel;   // agent HUD chips
    private HBox prahariPill, kavachPill, netraPill, vaaniPill, karaPill, buddhiPill;          // kept, so they can take a warning tint
    private javafx.scene.control.Tooltip mindTip;                                  // full mind readout on hover of the mind chip
    private VBox orbColumn;                                            // left-edge agent-orb column
    private VBox leftRail;                                             // whole left column: IDLE+backends above the agent orbs
    private HBox leftTopBlock;                                         // the IDLE card + LOCAL/KALI/PHONE buttons cluster
    // User-draggable right rail width. Orb shrinks as this grows (orbHost.maxWidth is
    // bound to rootStack.width - railWidth), so the two never overlap.
    private final javafx.beans.property.DoubleProperty railWidth = new javafx.beans.property.SimpleDoubleProperty(360);
    private AgentOrb[] agentOrbs;                                      // distinct emblems: prahari, kavach, netra, vaani
    private AgentOrb vaaniOrb;                                         // the equalizer emblem, driven by Vyom's voice
    private Circle phaseDot, ollamaDot;
    private VBox chat, activity;
    private WorkBlock work;    // live "what Vyom is doing right now" block for the turn in flight
    // count of vyom-run threads currently in flight. >0 means a task is running, so a NEW command supersedes
    // it (interrupt, don't queue). Incremented in submit() before spawning, decremented in the run's finally.
    private final java.util.concurrent.atomic.AtomicInteger running = new java.util.concurrent.atomic.AtomicInteger(0);
    private ScrollPane chatScroll, activityScroll;
    private TextField cmdBox;                                   // the command input (for history + "reuse")
    private final java.util.List<String> cmdHistory = new java.util.ArrayList<>();   // typed/spoken commands, oldest first
    private final java.util.List<Object[]> sessionMsgs = new java.util.ArrayList<>();  // {who, Label} for the current session, persisted on switch/new
    private String currentSessionId;   // id of the session now open; null until the first message is saved
    private int histIdx = 0;                                    // cursor into history; == size() means the fresh line
    private String histDraft = "";                             // the half-typed line, stashed while arrowing through history
    private Label kaliChip, phoneChip;
    // ---- composer attachments: files staged (via the + button or drag-drop) to hand Vyom next turn ----
    private final java.util.List<File> attachments = new java.util.ArrayList<>();   // pending files for the next submit
    private FlowPane attachBar;    // the chip tray above the input row (hidden when empty)
    private FlowPane quickBar;     // one-tap feature buttons (quick actions) above the input row
    private QuickActions quickActions;   // the persisted, user-editable set of feature buttons
    private StackPane dropHint;    // full-window "drop files to attach" overlay, shown only while dragging
    private StackPane rootStack;   // scene root, for the full-image overlay
    private Pane fxLayer;          // absolute-positioned overlay for the image animation
    private Region voiceGlow;      // Siri-style bottom-edge glow while taking voice input
    private FadeTransition glowPulse;
    private PauseTransition glowTimeout;
    private Timeline currentType;  // the reply currently typing out (so it can be interrupted)
    private PauseTransition fillerWait;
    private volatile boolean lastInputVoice = false;   // was the current turn started by voice? (for auto follow-up)
    // ---- multi-frame media viewer: several photo/video/YouTube frames can be open at once ----
    private final java.util.List<MediaFrame> frames = new java.util.ArrayList<>();
    private MediaFrame fullscreenFrame;      // the ONE frame currently in OS fullscreen (null if none)
    private MediaFrame pendingFsFrame;       // frame that requested fullscreen (until the property flips true)
    private int micAudioCount = 0;           // # of open audio frames (video/YouTube) -> mic pause ref-count
    private boolean mediaHoldsMic = false;   // did media pause the mic? (resume only then, to prior state)
    private boolean cmdFocused = false;      // is the command box focused (typing)? - so mic-resume respects typing
    private javafx.beans.value.ChangeListener<Boolean> videoFsListener;   // stage.fullScreenProperty driver (installed once)
    private StackPane detailPanel;           // transient agent-detail / YouTube-picker panel (single; not a media frame)
    private StackPane helpPanel;             // the HELP overlay (commands + server controls); single, toggle
    private Label focusBanner;               // transient "cloud energy lost / restored" warning below the orb
    private FadeTransition focusBlink;       // its ~5s blink, then it hides
    private Boolean lastCloud;               // last cloudWorking() the orb saw (null = not yet observed)
    private Label helpFab;                    // floating "?" button, bottom-right of the HUD
    private Label stopFab;                     // STOP button - shown only while a task is running (Cancel + TTS cut)
    private Label wakeToggle;                  // wake-word on/off toggle (persistent mute of "Hey Vyom")
    private Label muteToggle;                  // mutes Vyom's VOICE (spoken replies); text still appears on screen
    private MacToggle effortDrop, brainDrop;   // macOS-style expanding segmented toggles in the mode bar (click -> slide)
    private Label slashDrop;                    // "/shortcut" launcher beside BRAIN (click -> searchable dropdown of slash commands)
    private javafx.stage.Popup shortcutPopup;  // the open shortcuts dropdown, if any (so a re-click toggles it)
    private boolean micMuted = false;          // user turned OFF the wake word - survives typing/media changes
    private static final int MAX_FRAMES = 7, MAX_WEBVIEWS = 3;   // total frames; simultaneous WebViews (memory-heavy)
    private Node hudTop, hudRail, hudBottom;   // HUD regions the media must not cover

    // True while any Chromium window is open -> the orb/agents throttle their framerate to hand the GPU to the
    // browser (read by Orb + AgentOrb render loops). Back to full speed once every web window is closed.
    static volatile boolean WEB_ACTIVE = false;
    // False while the HUD is hidden (browser focused) -> AgentOrb loops skip drawing entirely (near-zero cost).
    static volatile boolean AGENTS_ACTIVE = true;
    // True while the Vyom window is minimized or not showing -> ALL render loops (orb, agents, chips) skip: you
    // can't see it, so drawing it is pure wasted GPU/CPU. Resumes instantly (dt is clamped) on restore. Zero-loss.
    static volatile boolean RENDER_PAUSED = false;
    private boolean hudHidden = false;   // is the HUD chrome currently hidden for focus?

    // ---- Chromium window switcher: chips that ORBIT + bob around the orb, one per open native web window ----
    private final java.util.Map<javax.swing.JFrame, Node> webChips = new java.util.LinkedHashMap<>();
    // Tracks Chromium windows opened for Golden Eye URLs; when the LAST closes we call
    // GoldenEye.shutdown() to stop the npm dev server that ensureUp() started.
    private final java.util.Set<javax.swing.JFrame> goldenEyeWindows =
        java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private final java.util.Map<javax.swing.JFrame, javafx.scene.shape.Polyline> webTethers = new java.util.LinkedHashMap<>();
    private final java.util.Map<javax.swing.JFrame, javafx.scene.shape.Path> webBoltGlow = new java.util.LinkedHashMap<>();
    private final java.util.Map<javax.swing.JFrame, javafx.scene.shape.Path> webBoltCore = new java.util.LinkedHashMap<>();
    private javafx.animation.AnimationTimer webChipAnimator;
    private long webChipT0 = 0;

    /** One open media frame (photo/video/YouTube): all its own state + teardown, so frames are independent. */
    private final class MediaFrame {
        StackPane node; final String kind;   // "photo" | "video" | "youtube"
        MediaPlayer player; WebView web;
        double ar = 16.0 / 9.0, cascade = 0;
        boolean userPlaced = false, dragging = false, silent = false, minimized = false;   // silent: WebView with no audio (report) -> no mic ref-count
        Region strip, grip; javafx.scene.Node controls; Button close;
        StackPane chip; javafx.animation.Timeline chipPoll;   // minimized media-control chip + its poller
        Slider chipSeek; Button chipPP; Label chipTime;
        javafx.animation.PauseTransition idle;
        javafx.event.EventHandler<javafx.scene.input.MouseEvent> fsMove;
        MediaFrame(String k){ kind = k; }
        MediaFrame(StackPane n, String k){ node = n; kind = k; }
        boolean hasAudio(){ return player != null || web != null; }
        void release(){
            if (player != null){ try { player.stop(); } catch (Exception e){} try { player.dispose(); } catch (Exception e){} player = null; }
            if (web != null){ try { web.getEngine().load("about:blank"); } catch (Exception e){} web = null; }
        }
    }

    // detect a saved image path in engine output, so we can show it inline.
    // NOTE: macOS paths routinely contain spaces ("WhatsApp Image ....jpeg", "Screenshot 2026-... .png"),
    // so we allow spaces inside the path (bounded to one line, reluctant, ending at a known extension).
    private static final Pattern IMG_PATH =
        Pattern.compile("(/[^\\r\\n\"']*?\\.(?:jpg|jpeg|png|gif|webp))(?=[\\s\"']|$)", Pattern.CASE_INSENSITIVE);
    // photo.show marks a path to PREVIEW (display only, no save/discard prompt) - path runs to end of line
    private static final Pattern VIEW_PATH =
        Pattern.compile("VYOM_VIEW[ \\t]+(\\S.*?\\.(?:jpg|jpeg|png|gif|webp))[ \\t]*$",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
    // video.show marks a path to PLAY in the HUD frame - path runs to end of line
    private static final Pattern PLAY_PATH =
        Pattern.compile("VYOM_PLAY[ \\t]+(\\S.*?\\.(?:mp4|mov|m4v))[ \\t]*$",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);
    // youtube.play markers: play an id in the WebView frame, or open a blocked video in the browser
    private static final Pattern YT_PLAY    = Pattern.compile("VYOM_YT_PLAY\\s+([A-Za-z0-9_-]{11})");
    private static final Pattern YT_BROWSER = Pattern.compile("VYOM_YT_BROWSER\\s+(\\S+)");
    // console.run marker: open a live console frame and run <command> in it (tab-separated title + command)
    private static final Pattern CONSOLE_MARK = Pattern.compile("VYOM_CONSOLE\\t([^\\t]*)\\t(.+)");
    // link.check marker: open the generated HTML safety report in a WebView frame
    private static final Pattern REPORT_MARK  = Pattern.compile("VYOM_LINKREPORT\\s+(\\S+\\.html)(?:\\s+(\\S+))?(?:\\s+(\\S+))?");
    // web.open marker: open a URL in the Chromium subsystem (modern engine, WebGL) inside a HUD frame
    private static final Pattern WEB_MARK     = Pattern.compile("VYOM_WEB\\s+(\\S+)");
    private final Set<String> shownImages = new HashSet<>();

    @Override
    public void start(Stage stage) { System.err.println("DEBUG: start(Stage) entered"); 
        this.stage = stage;
        Presence.startAppHeartbeat();   // let the background learner (VyomLearn) know the app is up, so it stands down
        // Powertrain is the engine supervisor: it ensures Ollama is up, keeps the FAST tier warm so a local "hii"
        // is instant, launches + restarts a real fast engine on :8000 when one is configured, and logs a loud
        // readiness table at boot. Replaces the old bare ensureUp()/startKeepWarm() calls (which never LAUNCHED
        // the fast engine, so a closed :8000 silently forced every turn onto a cold Ollama).
        powertrain.startAll();

        orb = new Orb(760, 760);
        voiceOut = new VoiceOutput();
        voiceOut.warmUp();
        voiceOut.setSpeechListener(new VoiceOutput.SpeechListener(){
            public void onSpeakStart(){
                if (wake != null) wake.setSpeaking(true);
                if (vaaniOrb != null) vaaniOrb.setSpeaking(true);
            }
            public void onSpeakEnd(){
                if (wake != null) { wake.setSpeaking(false); }
                if (vaaniOrb != null) vaaniOrb.setSpeaking(false);
                if (wake != null && wake.isRunning() && lastInputVoice && !micMuted
                        && voiceOut != null && voiceOut.keepListening()) {
                    Platform.runLater(() -> { wake.follow(); voiceState.setText("LISTENING…"); setVoiceGlow(true); armGlowTimeout(); });
                }
            }
        });

        new Thread(() -> {
            try { Thread.sleep(15000); } catch (Exception e) {}
            System.err.println("=== THREAD DUMP ===");
            for (java.util.Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
                if (e.getKey().getName().contains("vyom-engine-init") || e.getKey().getName().contains("main")) {
                    System.err.println("Thread: " + e.getKey().getName() + " (" + e.getKey().getState() + ")");
                    for (StackTraceElement ste : e.getValue()) {
                        System.err.println("  " + ste);
                    }
                }
            }
            System.err.println("===================");
        }).start();


        Scanner sharedIn = new Scanner(System.in);
        new Thread(() -> {
            java.nio.file.Path logFile = java.nio.file.Paths.get(AppDirs.workspace(), "boot.log");
            java.util.function.Consumer<String> step = msg -> {
                try {
                    java.nio.file.Files.writeString(logFile, msg + "\n", 
                        java.nio.file.StandardOpenOption.CREATE, 
                        java.nio.file.StandardOpenOption.APPEND);
                    System.err.println(msg);
                } catch (Exception e) {}
            };
            
            try {
                java.nio.file.Files.deleteIfExists(logFile);
                step.accept("--- BOOT START ---");
                step.accept("1. Creating VyomEngine");
                vyom = new VyomEngine(sharedIn);
                step.accept("2. VyomEngine created");
                
                step.accept("3. Creating Vaani");
                Vaani vaani = new Vaani(stt, voiceOut, vyom != null ? vyom.prahari() : null);
                step.accept("4. Vaani created");
                
                stt.setVaani(vaani);
                voiceOut.setVaani(vaani);
                vyom.setVaani(vaani);
                
                step.accept("5. Setting listener");
                vyom.setListener(new VyomEngine.Listener() {
                    public void onStatus(String line){ Platform.runLater(() -> log(line)); }
                    public void onPhase(String phase){ Platform.runLater(() -> applyPhase(phase)); }
                    public void onStep(String tool, String label){
                        Platform.runLater(() -> { if (work != null) work.step(label); });
                    }
                    public void onStepEnd(String tool, boolean ok){
                        Platform.runLater(() -> { if (work != null) work.stepEnd(ok); });
                    }
                    public void onProactive(String goal, String result){
                        Platform.runLater(() -> deliverProactive(goal, result));
                    }
                });
                vyom.setApprover(this::requestApproval);
                vyom.onReminderFired(text -> Platform.runLater(() -> {
                    String say = "Reminder — you asked me to " + text + ".";
                    addMsg("VYOM", say);
                    if (voiceOut != null) voiceOut.speak(say, d -> {});
                }));
                vyom.onMessageReceived((from, text) -> Platform.runLater(() -> {
                    addMsg("VYOM", "💬 " + from + ": " + text);
                    macNotify("Vyom · " + from, text.length() > 120 ? text.substring(0, 118) + "…" : text);
                }));
                
                step.accept("6. Queuing Platform.runLater");
                Platform.runLater(() -> {
                    step.accept("7. Inside Platform.runLater");
                    if (toolLabel!=null) toolLabel.setText(vyom.toolCount()+" TOOLS");
                    addMsg("VYOM", "Core online. " + vyom.toolCount() + " tools ready.");
                    log("engine ready - " + vyom.toolCount() + " tools");
                    applyPhase("idle");
                    startWakeWord();
                    updateBrainDrop();
                    step.accept("8. Boot fully complete");
                });
            } catch (Throwable t) {
                step.accept("CRASH: " + t.toString());
                for (StackTraceElement e : t.getStackTrace()) step.accept("  at " + e.toString());
                Platform.runLater(() -> {
                    addMsg("VYOM", "Engine crash: " + t.toString());
                    log("engine crash: " + t.toString());
                    applyPhase("idle");
                });
            }
        }, "vyom-engine-init").start();

        stage.setScene(buildScene());
        stage.setTitle("Vyom");
        // Fit the window to the visible screen area (excludes the menu bar + Dock), leaving
        // a safety MARGIN so the title bar + any Dock overlap can never push the bottom
        // input row off-screen. stage height includes the title bar, and the exact interplay
        // with the Dock/notch varies, so we deliberately keep clear of the edges.
        javafx.geometry.Rectangle2D vb = javafx.stage.Screen.getPrimary().getVisualBounds();
        double MARGIN = 24;                         // keep this much clear on every side
        double winW = Math.min(1200, vb.getWidth()  - MARGIN * 2);
        double winH = Math.min(920,  vb.getHeight() - MARGIN * 2);
        stage.setWidth(winW);
        stage.setHeight(winH);
        stage.setMinWidth(720);
        stage.setMinHeight(560);
        stage.setMaxWidth(vb.getWidth());
        stage.setMaxHeight(vb.getHeight());
        // center within the visible area
        stage.setX(vb.getMinX() + (vb.getWidth()  - winW) / 2);
        stage.setY(vb.getMinY() + (vb.getHeight() - winH) / 2);
        stage.show();

        // When the HUD loses focus (a browser window comes to the front, or Vyom is backgrounded), collapse the orb
        // to a cheap star so it stops hammering the GPU; big-bang it back when focus returns. Only meaningful while
        // a Chromium window is open - a lone HUD losing focus (e.g. tabbing to another app) still collapses, which
        // also saves power. Gate on WEB_ACTIVE so the orb never collapses just because you clicked the command box.
        stage.focusedProperty().addListener((o, was, focused) -> {
            if (orb == null) return;
            if (!focused && WEB_ACTIVE) { orb.setCollapsed(true); hideHud(); }
            else if (focused)          { revealHud(); }   // revealHud blooms the orb AFTER the HUD, then the agents
        });
        // Pause ALL rendering while the window can't be seen - zero visual/functional loss. Covers: minimized to
        // the Dock (iconified), stage hidden (!showing), and the whole app hidden via Cmd-H (macOS app event, which
        // JavaFX doesn't surface). NOT paused for a mere background switch - the orb may still be visible then.
        final boolean[] appHidden = { false };
        Runnable updPause = () -> RENDER_PAUSED = appHidden[0] || stage.isIconified() || !stage.isShowing();
        stage.iconifiedProperty().addListener((o, a, b) -> updPause.run());
        stage.showingProperty().addListener((o, a, b) -> updPause.run());
        try {
            java.awt.Desktop.getDesktop().addAppEventListener(new java.awt.desktop.AppHiddenListener(){
                public void appHidden(java.awt.desktop.AppHiddenEvent e){ appHidden[0] = true;  Platform.runLater(updPause); }
                public void appUnhidden(java.awt.desktop.AppHiddenEvent e){ appHidden[0] = false; Platform.runLater(updPause); }
            });
        } catch (Throwable ignored) {}

        startTelemetry();
    }

    /** Flash a transient status banner under the orb on an online<->offline flip: amber "deep focus" when the
     *  cloud drops, green "back to performance" when it returns. Blinks ~5s (10 * 500ms), then hides. */
    private void showFocusBanner(boolean online){
        if (focusBanner == null) return;
        if (focusBlink != null) focusBlink.stop();
        focusBanner.setText(online ? "◇  CLOUD ENERGY RESTORED — BACK TO FULL PERFORMANCE"
                                   : "◆  CLOUD ENERGY LOST — DEEP FOCUS MODE");
        String col = online ? "#66D69A" : "#F0A63C";
        focusBanner.setStyle("-fx-font-family:'Menlo','monospace'; -fx-font-size:13px; -fx-font-weight:bold; -fx-text-fill:" + col + ";"
            + " -fx-background-color: rgba(18,11,4,0.74); -fx-background-radius:8; -fx-padding:7 16 7 16;"
            + " -fx-border-color:" + col + "; -fx-border-radius:8; -fx-border-width:0.8;");
        focusBanner.setOpacity(1.0);
        focusBanner.setVisible(true);
        focusBlink = new FadeTransition(Duration.millis(500), focusBanner);
        focusBlink.setFromValue(1.0); focusBlink.setToValue(0.22);
        focusBlink.setCycleCount(10); focusBlink.setAutoReverse(true);
        focusBlink.setOnFinished(e -> focusBanner.setVisible(false));
        focusBlink.play();
    }

    /** Keep the orb's core in sync with whether a CLOUD brain is working, and flash the banner on a real flip.
     *  IMPORTANT: cloudWorking() -> router.online() can do a BLOCKING TCP probe (up to ~2s) whenever its 15s
     *  reachability cache is cold. This method is called from applyPhase() on the JavaFX Application Thread, so
     *  the probe must run OFF-thread - otherwise the orb (and the whole UI) freezes for up to 2s on every phase
     *  change, and the frozen frame looks like the animation broke. Probe on a daemon thread, apply on FX. */
    private void refreshOrbOnline(){
        if (orb == null || vyom == null) return;
        Thread t = new Thread(() -> {
            boolean cw;
            try { cw = vyom.cloudWorking(); } catch (Exception e) { return; }   // engine mid-teardown -> skip
            Platform.runLater(() -> {
                if (orb == null) return;
                if (lastCloud != null && lastCloud == cw) return;   // unchanged -> nothing to do
                boolean first = (lastCloud == null);
                lastCloud = cw;
                orb.setOnline(cw);
                if (!first) showFocusBanner(cw);                    // banner only on an actual transition, not the initial state
            });
        }, "orb-online-check");
        t.setDaemon(true);
        t.start();
    }

    private void applyPhase(String phase){
        // OFFLINE FOCUS: still the orb core (GPU -> local model) unless a CLOUD brain is working. Also flashes the
        // "cloud energy lost/restored" banner on a real flip. Refreshed every phase so connectivity drops are caught.
        refreshOrbOnline();
        switch (phase){
            case "thinking" -> { orb.setThinking(); setProc("THINKING","reasoning", BRIGHT); armFiller(); }
            case "unload"   -> { orb.setUnload();   setProc("UNLOADING","freeing model", DIM); cancelFiller(); }
            case "download" -> { orb.setDownload(); setProc("LOADING","loading model", DIM); cancelFiller(); }
            case "speaking" -> { orb.setSpeaking(); setProc("WORKING","executing", OKGRN); cancelFiller(); }
            default          -> { orb.setIdle();     setProc("IDLE","all systems nominal", AMBER); cancelFiller(); }
        }
        // The STOP button is the steering wheel: visible ONLY while a task is working, so it always means
        // "there is something running you can halt". Idle hides it (managed=false so the row re-centres).
        boolean working = phase != null && (phase.equals("thinking") || phase.equals("unload")
            || phase.equals("download") || phase.equals("speaking"));
        if (stopFab != null) { stopFab.setVisible(working); stopFab.setManaged(working); }
    }

    /**
     * STOP - abort the running task now (the steering wheel the app was missing). Requests cancellation
     * through {@link Cancel} (which fires the interrupt hooks, so a live process / socket / browser wait is
     * torn down immediately, not merely noticed at the next step), cuts any TTS in flight, freezes the
     * typing animation, closes the live work block, and returns the HUD to idle. Safe to call when nothing
     * is running - it's a no-op the engine simply never observes. Runs on the FX thread (button / Esc).
     */
    private void stopCurrentTask(){
        if (stopFab != null && !stopFab.isVisible()) return;   // nothing running -> ignore (Esc while idle)
        Cancel.request("stop");                                 // abort the engine + fire teardown hooks NOW
        try { if (voiceOut != null) voiceOut.stop(); } catch (Exception ignore) {}   // cut any speech
        if (currentType != null) { try { currentType.stop(); } catch (Exception ignore) {} }   // freeze typing
        cancelFiller();
        if (work != null) { try { work.finish(); } catch (Exception ignore) {} work = null; }   // close the work block
        log("■ stopped");
        applyPhase("idle");
    }

    private void armFiller() {
        cancelFiller();
        if (!lastInputVoice) return;
        // Optional instant acknowledgement: close the silent gap before the filler (VYOM_VOICE_ACK; off = today).
        if (VoiceCue.ackEnabled() && voiceOut != null
                && VoiceCue.shouldSpeak(true, voiceOut.isPlaying(), voiceOut.liveSpoke(),
                                        voiceOut.aborted(), SpeakStream.cancelled()))
            voiceOut.speakQuick(VoiceCue.ackText());
        fillerWait = new PauseTransition(Duration.millis(VoiceCue.fillerDelayMs()));
        fillerWait.setOnFinished(e -> {
            if (voiceOut != null && VoiceCue.shouldSpeak(true, voiceOut.isPlaying(), voiceOut.liveSpoke(),
                                                         voiceOut.aborted(), SpeakStream.cancelled()))
                voiceOut.speakQuick(VoiceCue.fillerText());
        });
        fillerWait.play();
    }

    private void cancelFiller() {
        if (fillerWait != null) { fillerWait.stop(); fillerWait = null; }
    }

    private Scene buildScene() {
        StackPane orbHost = new StackPane(orb);
        // orb.width is bound AFTER rootStack exists (see below) so it can track
        // rootStack.width - railWidth. Height still tracks the container.
        orb.heightProperty().bind(orbHost.heightProperty());
        // Canvas spans the full width (incl. the agent column), so bias the DRAWN orb
        // right by ~half the agent column to center it in the open area, and shrink it a
        // touch. Draw-space (not node transform), so media open/close never disturbs it.
        orb.setCenterBiasX(90);
        orb.setSizeScale(0.82);

        // ---------- TOP BAR: brand + global telemetry ----------
        Label brand = new Label("व्योम");
        brand.setStyle("-fx-font-size:26px;-fx-text-fill:"+AMBER+";-fx-font-family:'Georgia';");
        brand.setEffect(glow(14, 0.5));
        Label brandSub = new Label("VYOM");
        brandSub.setStyle("-fx-font-size:9px;-fx-text-fill:"+DIM+";-fx-font-family:"+MONO+";-fx-padding:9 0 0 2;");

        ollamaDot = dot(OFFRED);
        HBox ollamaChip = chip(ollamaDot, mono("OLLAMA", 10, AMBER));
        cpuLabel = mono("CPU --", 10, INK);
        ramLabel = mono("RAM --", 10, INK);
        toolLabel = mono("… TOOLS", 10, AMBER);
        routeLabel = mono("LOCAL", 10, DIM);
        prahariLabel = mono("clouds …", 10, DIM);   // agent #1: Prahari health watchdog
        kavachLabel  = mono("kavach …", 10, DIM);    // agent #2: Kavach security shield
        netraLabel   = mono("netra …", 10, DIM);     // agent #3: Netra vision agent
        vaaniLabel   = mono("vaani …", 10, DIM);      // agent #4: Vaani voice agent
        karaLabel    = mono("kara …", 10, DIM);       // agent #5: Kara hands (desktop automation)
        buddhiLabel  = mono("mind …", 10, DIM);       // agent #6: Buddhi the mind (Chetana/Prerna/Ahamkara/Smriti)
        prahariPill  = pill(prahariLabel);
        kavachPill   = pill(kavachLabel);
        netraPill    = pill(netraLabel);
        vaaniPill    = pill(vaaniLabel);
        karaPill     = pill(karaLabel);
        buddhiPill   = pill(buddhiLabel);
        mindTip = new javafx.scene.control.Tooltip("the mind");
        javafx.scene.control.Tooltip.install(buddhiPill, mindTip);
        HBox telem = new HBox(8, ollamaChip, pill(cpuLabel), pill(ramLabel), pill(routeLabel),
                              pill(toolLabel), prahariPill, kavachPill, netraPill, vaaniPill, karaPill, buddhiPill);
        telem.setAlignment(Pos.CENTER_RIGHT);

        HBox top = new HBox(10, brand, brandSub, spacer(), telem);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(16,20,16,22));
        top.setStyle(cardStyle());
        top.setEffect(bubbleFloat());
        BorderPane.setMargin(top, new Insets(12,12,0,12));

        // ---------- PROCESS STATE (under top, right) ----------
        phaseDot = dot(AMBER);
        procLabel = new Label("BOOTING");
        procLabel.setStyle("-fx-font-size:14px;-fx-text-fill:"+AMBER+";-fx-font-family:"+MONO+";-fx-font-weight:bold;");
        procSub = new Label("starting engine…");
        procSub.setStyle("-fx-font-size:10px;-fx-text-fill:"+DIM+";-fx-font-family:"+MONO+";");
        VBox procText = new VBox(1, procLabel, procSub);
        HBox proc = new HBox(10, phaseDot, procText);
        proc.setAlignment(Pos.CENTER_LEFT);
        // shorter vertically (8 top/bottom vs 12) and wider (min 210px) so it reads as
        // a horizontal pill rather than a squarish box
        proc.setPadding(new Insets(8,20,8,20));
        proc.setMinWidth(210);
        proc.setStyle(cardStyle());

        // ---------- CHAT card ----------
        chat = new VBox(10);
        chat.setPadding(new Insets(12));
        chatScroll = transparentScroll(chat);
        // auto-scroll to the newest message: fires AFTER layout, so it lands on the true bottom
        // (covers new bubbles and the letter-by-letter typing which keeps growing the height)
        chat.heightProperty().addListener((o, old, h) -> chatScroll.setVvalue(1.0));
        VBox.setVgrow(chatScroll, Priority.ALWAYS);
        // transcript header controls: [Sessions] [Plugins] pills + a circular (+) new-session button
        Label sessionsBtn = miniPill("Sessions");
        javafx.scene.control.Tooltip.install(sessionsBtn, new javafx.scene.control.Tooltip("List all saved sessions"));
        sessionsBtn.setOnMouseClicked(e -> { e.consume(); showSessions(); });
        Label pluginsBtn = miniPill("Plugins");
        javafx.scene.control.Tooltip.install(pluginsBtn, new javafx.scene.control.Tooltip("List loaded plugins"));
        pluginsBtn.setOnMouseClicked(e -> { e.consume(); showPlugins(); });
        Label newSessionFab = miniFab("+", 26);
        javafx.scene.control.Tooltip.install(newSessionFab, new javafx.scene.control.Tooltip("New session (saves the current one)"));
        newSessionFab.setOnMouseClicked(e -> { e.consume(); newSession(); });
        HBox chatControls = new HBox(8, sessionsBtn, pluginsBtn, newSessionFab);
        chatControls.setAlignment(Pos.CENTER_RIGHT);
        VBox chatCard = titledCardControls("TRANSCRIPT", chatScroll, chatControls);
        VBox.setVgrow(chatCard, Priority.ALWAYS);

        // ---------- ACTIVITY feed card ----------
        activity = new VBox(3);
        activity.setPadding(new Insets(10));
        activityScroll = transparentScroll(activity);
        activityScroll.setMinHeight(110); activityScroll.setMaxHeight(160);
        VBox activityCard = titledCard("ACTIVITY", activityScroll);

        // ---------- BACKENDS: run targets, docked under ACTIVITY (click a chip -> terminal in a frame) ----------
        Label localChip = backendChip("LOCAL");
        kaliChip  = backendChip("KALI");
        phoneChip = backendChip("PHONE");
        // horizontal row beside the (wider, shorter) IDLE card
        HBox backends = new HBox(8, localChip, kaliChip, phoneChip);
        backends.setAlignment(Pos.CENTER_LEFT);
        backends.setPadding(new Insets(2, 0, 2, 0));
        // LOCAL is always available; kali/phone light up if configured
        setChip(localChip, true);
        setChip(kaliChip,  hasEnv("KALI_HOST"));
        setChip(phoneChip, hasEnv("PHONE_HOST"));
        // click a backend chip -> open an interactive terminal for that machine inside a Vyom frame
        for (Label bc : new Label[]{ localChip, kaliChip, phoneChip }) {
            bc.setCursor(Cursor.HAND);
            String where = ((String) bc.getUserData()).toLowerCase();
            bc.setOnMouseClicked(e -> openTerminal(where));
        }

        // proc (IDLE) and backends live on the LEFT now (see leftRail below), so the
        // right rail only carries transcript + activity.
        VBox rail = new VBox(12, chatCard, activityCard);
        rail.setPadding(new Insets(12));
        rail.setPickOnBounds(false);
        // rail width tracks a shared DoubleProperty so the drag-handle can widen it and
        // the orb shrinks in lock-step (see orbHost.maxWidth binding below).
        rail.prefWidthProperty().bind(railWidth);
        rail.minWidthProperty().bind(railWidth);
        rail.maxWidthProperty().bind(railWidth);

        // ---- drag handle on the LEFT edge of the rail: dragging left widens the rail. ----
        // Wide hit-box (16px) so the handle is easy to grab on the FIRST try, but the
        // visible amber bar is only ~3px thick on its right edge - reads thin, hits fat.
        Region resizeHandle = new Region();
        resizeHandle.setPrefWidth(16);
        resizeHandle.setMinWidth(16);
        resizeHandle.setMaxWidth(16);
        // Fill vertically or the strip is 0px tall (HBox uses maxHeight to fill; Region
        // default maxHeight = USE_COMPUTED_SIZE = 0 for a plain Region).
        resizeHandle.setMaxHeight(Double.MAX_VALUE);
        resizeHandle.setCursor(Cursor.H_RESIZE);
        resizeHandle.setPickOnBounds(true);
        // Gradient paints a thin amber bar at the RIGHT edge (adjacent to transcript) with
        // a soft wash across the rest - looks like a divider, feels like a grip.
        String handleIdle = "-fx-background-color: linear-gradient(to right,"
                          + " rgba(240,144,46,0.04) 0%,"
                          + " rgba(240,144,46,0.06) 70%,"
                          + " rgba(240,144,46,0.35) 88%,"
                          + " rgba(255,178,90,0.60) 100%);";
        String handleHot  = "-fx-background-color: linear-gradient(to right,"
                          + " rgba(240,144,46,0.10) 0%,"
                          + " rgba(240,144,46,0.18) 70%,"
                          + " rgba(255,178,90,0.75) 88%,"
                          + " rgba(255,210,140,0.95) 100%);";
        resizeHandle.setStyle(handleIdle);
        resizeHandle.setOnMouseEntered(e -> resizeHandle.setStyle(handleHot));
        resizeHandle.setOnMouseExited (e -> resizeHandle.setStyle(handleIdle));
        final double[] dragStartX = new double[1];
        final double[] dragStartW = new double[1];
        resizeHandle.setOnMousePressed(e -> {
            // sceneX (logical pixels) - not screenX (physical pixels on Retina, which
            // makes drag distance mismatch layout and feel jerky).
            dragStartX[0] = e.getSceneX();
            dragStartW[0] = railWidth.get();
            resizeHandle.setStyle(handleHot);   // keep bright while dragging
            e.consume();
        });
        resizeHandle.setOnMouseDragged(e -> {
            // dragging LEFT (sceneX shrinks) -> delta positive -> rail widens
            double delta = dragStartX[0] - e.getSceneX();
            double target = dragStartW[0] + delta;
            double sceneW = (rootStack != null) ? rootStack.getWidth() : 1040;
            double maxAllowed = Math.max(280, sceneW - 340);
            target = Math.max(260, Math.min(maxAllowed, target));
            railWidth.set(target);
            e.consume();
        });
        resizeHandle.setOnMouseReleased(e -> resizeHandle.setStyle(handleIdle));
        HBox rightPane = new HBox(0, resizeHandle, rail);
        rightPane.setPickOnBounds(false);

        voiceState = new Label("TAP TO SPEAK");
        voiceState.setStyle("-fx-font-size:12px;-fx-text-fill:"+AMBER+";-fx-font-family:"+MONO+";");

        // One shared height for EVERY control in the input row (textbox, SPEAK, WAKE, the round
        // + / ? buttons) so they line up on a single axis and read as one bar. The round buttons
        // are exactly this tall and wide, so they match the pills instead of floating small.
        final double ctrlH = 44;
        final int fabR = (int) Math.round(ctrlH / 2);   // radius that keeps the fabs perfectly circular

        Label mic = new Label("◉  SPEAK");
        mic.setStyle(micStyle(false));
        mic.setMinHeight(ctrlH); mic.setPrefHeight(ctrlH);
        mic.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);   // never let SPEAK compress to "S…"
        mic.setOnMouseEntered(e -> mic.setStyle(micStyle(true)));
        mic.setOnMouseExited(e -> mic.setStyle(micStyle(wake != null && wake.isTap())));
        mic.setOnMouseClicked(e -> { toggleVoice(); mic.setStyle(micStyle(wake != null && wake.isTap())); });

        // WAKE toggle — sits beside SPEAK in the input row; turns the "Hey Vyom" listener OFF (Tap SPEAK still works).
        wakeToggle = new Label();
        wakeToggle.setCursor(Cursor.HAND);
        wakeToggle.setMinHeight(ctrlH); wakeToggle.setPrefHeight(ctrlH);
        javafx.scene.control.Tooltip.install(wakeToggle, new javafx.scene.control.Tooltip(
            "Wake word — whether Vyom listens for “Hey Vyom”. Tapping SPEAK always works either way."));
        wakeToggle.setOnMouseClicked(e -> setMicMuted(!micMuted));
        updateWakeToggle();   // paint initial state (wake on)

        // MUTE toggle — silences Vyom's VOICE (his spoken replies); the on-screen text still appears. Beside WAKE.
        muteToggle = new Label();
        muteToggle.setCursor(Cursor.HAND);
        muteToggle.setMinHeight(ctrlH); muteToggle.setPrefHeight(ctrlH);
        javafx.scene.control.Tooltip.install(muteToggle, new javafx.scene.control.Tooltip(
            "Mute Vyom's voice — he stops speaking aloud (his replies still appear on screen)."));
        muteToggle.setOnMouseClicked(e -> {
            e.consume();
            if (voiceOut == null) return;
            voiceOut.setMuted(!voiceOut.isMuted());
            updateMuteToggle();
            log(voiceOut.isMuted() ? "voice muted" : "voice on");
        });
        updateMuteToggle();

        // EFFORT — a macOS-style expanding segmented toggle. Collapsed it shows just the current level; click it
        // and it slides open to the full row (QUICK/AUTO/DEEP/MAX) with a draggable amber thumb — click a segment
        // or drag the thumb, then it shrinks back to the choice. Sets Vivek's effort override -> the cognition tier.
        effortDrop = new MacToggle(new String[]{"QUICK", "AUTO", "DEEP", "MAX"}, Vivek.effort().ordinal(),
            i -> false,   // EFFORT never tints teal — that's reserved for BRAIN·LOCAL
            idx -> {
                Vivek.setEffort(Vivek.Effort.values()[idx]);
                log("effort: " + Vivek.effort().label());
            });
        javafx.scene.control.Tooltip.install(effortDrop, new javafx.scene.control.Tooltip(
            "Effort — how hard Vyom thinks: QUICK (instant) · AUTO (Vyom decides) · DEEP (harder) · MAX (full debate + web)."));

        // BRAIN — the same expanding toggle: AUTO (best cloud brain when it helps) vs LOCAL (fully on-device, private;
        // web search still works). The engine loads async, so this is null-safe here and repainted the moment it's up.
        // LOCAL tints teal to read as "off the cloud".
        brainDrop = new MacToggle(new String[]{"ONLINE", "AUTO", "LOCAL"},
            (vyom != null) ? (vyom.brain() == AiRouter.Brain.ONLINE ? 0 : vyom.brain() == AiRouter.Brain.LOCAL ? 2 : 1) : 1,
            i -> i == 2,   // the LOCAL segment is teal
            idx -> {
                if (vyom == null) { log("brain: engine still starting…"); return; }
                vyom.setBrain(idx == 0 ? AiRouter.Brain.ONLINE : idx == 2 ? AiRouter.Brain.LOCAL : AiRouter.Brain.AUTO);
                refreshOrbOnline();   // pinning LOCAL stills the core (+ flashes the banner); ONLINE/AUTO revives it
                log("brain: " + vyom.brain());
            });
        javafx.scene.control.Tooltip.install(brainDrop, new javafx.scene.control.Tooltip(
            "Brain — ONLINE strictly disables local fallback; AUTO uses cloud with local 3B voice assist; LOCAL stays fully on-device."));

        // SHORTCUT — a "/shortcut" button beside BRAIN. Click it and a searchable dropdown of slash commands
        // appears; type to filter, click (or Enter on the top match) to run it. The "/" is compulsory — that's
        // what marks a line as a direct command rather than natural language.
        slashDrop = new Label("/shortcut");
        slashDrop.setCursor(Cursor.HAND);
        slashDrop.setMinHeight(26); slashDrop.setPrefHeight(26);
        slashDrop.setAlignment(Pos.CENTER);
        slashDrop.setStyle(shortcutPillStyle());
        javafx.scene.control.Tooltip.install(slashDrop, new javafx.scene.control.Tooltip(
            "Shortcuts — searchable quick commands (/system, /compact, /tools …). The “/” is required."));
        slashDrop.setOnMouseClicked(e -> { e.consume(); openShortcuts(slashDrop); });

        // circular "?" help button - lives at the END of the input row (bottom-right of the
        // controls) so it never overlaps the WAKE button. Amber glass to match the theme.
        helpFab = roundFab(ctrlH, fabR);
        helpFab.setText("?");   // light-weight glyph; roundFab sets a non-bold font
        helpFab.setOnMouseClicked(e -> { e.consume(); toggleHelp(); });

        // circular STOP button - the steering wheel. Hidden while idle; applyPhase() reveals it the moment
        // a task starts working. A click aborts the run NOW: Cancel.request fires the interrupt hooks (live
        // processes/waits torn down), TTS is cut, the typing freezes, and the HUD returns to idle. Red glass
        // so it reads as "halt", distinct from the amber controls. Esc also triggers it (wired on the cmd box).
        final int stopR = 17;   // smaller than the row fabs — it lives INSIDE the text box, at the right edge
        stopFab = roundFab(2 * stopR, stopR);
        stopFab.setGraphic(stopGlyph(11));
        String stopIdle = "-fx-background-radius:"+stopR+";-fx-border-radius:"+stopR+","+(stopR-1)+";-fx-cursor:hand;"
            + "-fx-background-color: linear-gradient(to bottom, rgba(180,48,34,0.62) 0%, rgba(140,30,22,0.68) 100%);"
            + "-fx-border-color: rgba(255,150,120,0.50), rgba(255,120,90,0.24);-fx-border-width:1,1;-fx-border-insets:0,1;";
        String stopHot = stopIdle.replace("0.30)", "0.48)").replace("0.36)", "0.54)");
        stopFab.setStyle(stopIdle);
        stopFab.setOnMouseEntered(e -> stopFab.setStyle(stopHot));
        stopFab.setOnMouseExited (e -> stopFab.setStyle(stopIdle));
        stopFab.setVisible(false); stopFab.setManaged(false);   // idle by default; applyPhase() toggles it
        javafx.scene.control.Tooltip.install(stopFab, new javafx.scene.control.Tooltip("Stop the current task (Esc)"));
        stopFab.setOnMouseClicked(e -> { e.consume(); stopCurrentTask(); });

        // circular "+" attach button - lives at the START of the input row. Opens a native file
        // picker; the chosen files stage as chips above the row and ride the next command to Vyom
        // (fs.read for docs, image.look for pictures). Same amber glass as the "?" fab.
        Label attachFab = roundFab(ctrlH, fabR);
        // a THIN vector "+" (two rounded bars) instead of a heavy bold glyph — perfectly centered
        // because a StackPane crosses the two bars on its own midpoint, not the font's baseline box.
        attachFab.setGraphic(plusGlyph(15, 2.2));
        javafx.scene.control.Tooltip.install(attachFab, new javafx.scene.control.Tooltip("Attach files (or drag them onto the window)"));
        attachFab.setOnMouseClicked(e -> {
            e.consume();
            javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
            fc.setTitle("Attach files for Vyom");
            java.util.List<File> chosen = fc.showOpenMultipleDialog(stage);
            if (chosen != null) addAttachments(chosen);
        });

        // the chip tray: one pill per staged file, wraps to multiple rows; collapses when empty.
        attachBar = new FlowPane(8, 8);
        attachBar.setAlignment(Pos.CENTER);
        attachBar.setPadding(new Insets(0, 8, 0, 8));
        attachBar.setVisible(false);
        attachBar.setManaged(false);

        // quick-action bar: one-tap feature buttons that submit a real goal. Persisted + user-editable
        // (right-click a chip to remove, tap ＋ to add your own), seeded with useful defaults on first run.
        quickActions = new QuickActions();
        quickBar = new FlowPane(8, 8);
        quickBar.setAlignment(Pos.CENTER);
        quickBar.setPadding(new Insets(0, 8, 0, 8));
        refreshQuickBar();

        TextField cmd = new TextField();
        cmd.setPromptText("type command…");
        cmd.setMaxWidth(680);
        cmd.setPrefWidth(680);
        cmd.setMinWidth(220);   // shrinks on narrow windows so the row's buttons never clip
        cmd.setMinHeight(ctrlH); cmd.setPrefHeight(ctrlH);   // same height as SPEAK / WAKE / the round buttons
        cmd.setStyle("-fx-background-color: linear-gradient(to bottom,"
            +" rgba(130,90,50,0.22) 0%,"
            +" rgba(90,58,30,0.26) 100%);"
            +"-fx-text-fill:"+INK+";-fx-font-family:"+MONO+";"
            +"-fx-prompt-text-fill:#7a481a;-fx-background-radius:22;-fx-padding:10 48 10 18;"
            +"-fx-border-color: rgba(255,232,200,0.24), rgba(255,220,180,0.12);"
            +"-fx-border-width:1, 1;-fx-border-insets:0, 1;-fx-border-radius:22, 21;");
        cmd.setOnAction(e -> {
            String t = cmd.getText().strip();
            if (t.isEmpty() && attachments.isEmpty()) return;   // nothing to send
            if (t.startsWith("/")) { runSlashCommand(t); cmd.clear(); return; }   // "/<tool>" = direct tool command
            lastInputVoice = false;
            String[] gd = withAttachments(t);   // folds staged files into the goal + a clean display line
            submit(gd[0], gd[1]);
            cmd.clear();
        });
        cmdBox = cmd;
        // terminal-style history: ↑ walks back through previous commands, ↓ forward (and back to your draft).
        cmd.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.UP) {
                if (cmdHistory.isEmpty()) return;
                if (histIdx == cmdHistory.size()) histDraft = cmd.getText();   // stash the fresh line before leaving it
                if (histIdx > 0) histIdx--;
                cmd.setText(cmdHistory.get(histIdx));
                cmd.positionCaret(cmd.getText().length());
                e.consume();
            } else if (e.getCode() == javafx.scene.input.KeyCode.DOWN) {
                if (histIdx >= cmdHistory.size()) return;
                histIdx++;
                cmd.setText(histIdx == cmdHistory.size() ? histDraft : cmdHistory.get(histIdx));
                cmd.positionCaret(cmd.getText().length());
                e.consume();
            } else if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                stopCurrentTask();   // Esc = STOP the running task (no-op when idle)
                e.consume();
            }
        });
        // while you're typing: close the mic AND cancel any auto-listen follow-up, so afterwards
        // Vyom waits for the wake word again (not a lingering armed state).
        cmd.focusedProperty().addListener((o, was, typing) -> {
            cmdFocused = typing;
            // keep the mic paused while typing OR while media is holding it (so ending typing mid-video
            // doesn't re-open the mic and re-muffle playback)
            if (wake != null) { wake.setPaused(typing || mediaHoldsMic || micMuted); if (typing) wake.disarm(); }
            voiceState.setText(micMuted ? "WAKE WORD OFF" : (typing ? "MIC OFF — TYPING" : "SAY “VYOM” or tap"));
        });
        cmd.textProperty().addListener((o, old, txt) -> {   // every keystroke re-asserts it, not just on focus
            if (wake != null && !txt.isEmpty()) { wake.setPaused(true); wake.disarm(); }
        });

        // STOP lives INSIDE the text box, pinned to its right edge (like a modern chat composer): hidden while
        // idle, it appears there the moment a task runs. The field reserves right padding so text never slides
        // under it. A StackPane overlays the two; only the field drives the row's width.
        StackPane cmdStack = new StackPane(cmd, stopFab);
        cmdStack.setAlignment(Pos.CENTER_LEFT);
        cmdStack.setMaxWidth(680); cmdStack.setPrefWidth(680); cmdStack.setMinWidth(220);
        StackPane.setAlignment(stopFab, Pos.CENTER_RIGHT);
        StackPane.setMargin(stopFab, new Insets(0, 7, 0, 0));

        // input row: attach · the text box (STOP inside) · SPEAK · WAKE · MUTE · help — the voice controls
        // grouped together on the right, each kept compact so the row stays clean.
        HBox inputRow = new HBox(10, attachFab, cmdStack, mic, wakeToggle, muteToggle, helpFab);
        inputRow.setAlignment(Pos.CENTER);
        HBox.setHgrow(cmdStack, Priority.NEVER);

        // mode bar: the "how Vyom works" pop-up buttons (EFFORT + BRAIN), captioned macOS-toolbar style. Sits
        // BELOW the input line, small and centered, so it reads as settings under the composer.
        HBox effortGroup = new HBox(8, modeCaption("EFFORT"), effortDrop); effortGroup.setAlignment(Pos.CENTER_LEFT);
        HBox brainGroup  = new HBox(8, modeCaption("BRAIN"),  brainDrop);  brainGroup.setAlignment(Pos.CENTER_LEFT);
        HBox modeBar = new HBox(22, effortGroup, brainGroup, slashDrop);
        modeBar.setAlignment(Pos.CENTER_LEFT);
        // indent so the mode bar lines up under the TEXT BOX (clear of the + button at the row's left: 44 + 10 gap)
        modeBar.setPadding(new Insets(4, 0, 0, 54));

        // group the composer with its settings so the mode bar's left edge tracks the input row's, then center
        // the whole block as a unit — the mode bar ends up left-aligned right beneath the text box. fillWidth=false
        // + maxWidth=pref keep the block sized to the input row (not stretched full width by the BorderPane), so
        // the 54px indent measures from the ROW's left edge and lands under the text box, not the window edge.
        VBox composer = new VBox(4, inputRow, modeBar);
        composer.setFillWidth(false);
        composer.setAlignment(Pos.TOP_LEFT);
        composer.setMaxWidth(javafx.scene.layout.Region.USE_PREF_SIZE);

        // quickBar (the one-tap feature chips) is intentionally NOT mounted — the shortcuts live in the
        // "/shortcut" dropdown now, so the space above the text box stays clean.
        VBox voice = new VBox(9, voiceState, attachBar, composer);
        voice.setAlignment(Pos.CENTER);
        voice.setPadding(new Insets(0,0,20,0));

        BorderPane hud = new BorderPane();
        hud.setTop(top);
        hud.setRight(rightPane);
        hud.setBottom(voice);
        hud.setPickOnBounds(false);
        // Allow the HUD to shrink below its content's natural min height. Without this the
        // tall left agent column (~600px) forces a large min height, so a short window
        // overflows and the BOTTOM input row spills off-screen. With min=0 the BorderPane
        // keeps top+bottom pinned and lets the middle band (orb + agent column) clip first.
        hud.setMinHeight(0);
        hudTop = top; hudRail = rightPane; hudBottom = voice;   // the image is staged clear of these

        // ---- LEFT: agent-orb column - a DISTINCT animated emblem per agent (radar/shield/eye/equalizer) ----
        String[] agentNames = { "prahari", "kavach", "netra", "vaani" };
        AgentOrb.Kind[] agentKinds = { AgentOrb.Kind.PRAHARI, AgentOrb.Kind.KAVACH, AgentOrb.Kind.NETRA, AgentOrb.Kind.VAANI };
        agentOrbs = new AgentOrb[agentNames.length];
        orbColumn = new VBox(14);
        orbColumn.setAlignment(Pos.CENTER);
        orbColumn.setPadding(new Insets(0, 6, 0, 6));
        orbColumn.setMaxWidth(150); orbColumn.setPrefWidth(150);
        orbColumn.setPickOnBounds(false);
        for (int i = 0; i < agentNames.length; i++) {
            AgentOrb mini = new AgentOrb(130, agentKinds[i]);   // each agent draws its own motif
            agentOrbs[i] = mini;
            if (agentKinds[i] == AgentOrb.Kind.VAANI) vaaniOrb = mini;   // the voice-reactive equalizer
            Label lbl = mono(agentNames[i], 9, DIM);
            VBox cell = new VBox(4, mini, lbl);
            cell.setAlignment(Pos.CENTER);
            cell.setPickOnBounds(true);
            cell.setCursor(Cursor.HAND);
            final String agentName = agentNames[i];
            cell.setOnMouseClicked(e -> showAgentDetail(agentName, mini));   // opens beside this orb
            orbColumn.getChildren().add(cell);
        }
        // LEFT-side cluster: the IDLE proc card + the 3 backend buttons beside it,
        // sitting above the agent-orb column. (Moved here from the right rail.)
        HBox.setHgrow(proc, Priority.NEVER);
        leftTopBlock = new HBox(10, proc, backends);
        leftTopBlock.setAlignment(Pos.CENTER_LEFT);
        leftRail = new VBox(14, leftTopBlock, orbColumn);
        leftRail.setAlignment(Pos.TOP_LEFT);
        VBox.setMargin(orbColumn, new Insets(26, 0, 0, 0));   // drop the agent orbs clear of the IDLE/WORKING card
        leftRail.setPickOnBounds(false);
        leftRail.setMinHeight(0); orbColumn.setMinHeight(0);   // let the agent column clip, not force the window taller
        // clip the left rail to its own bounds so, on a short window, the lowest agent
        // orbs get hidden cleanly instead of drawing over the bottom input row.
        javafx.scene.shape.Rectangle leftClip = new javafx.scene.shape.Rectangle();
        leftClip.widthProperty().bind(leftRail.widthProperty());
        leftClip.heightProperty().bind(leftRail.heightProperty());
        leftRail.setClip(leftClip);
        hud.setLeft(leftRail);
        BorderPane.setMargin(leftRail, new Insets(12, 0, 12, 10));

        // narrow-window guard: hide the agent column only if the orb's SOLID rings (radius
        // R = min(w,h)*0.306) would actually reach it. The orb is centered in orbTargetWidth
        // (left edge at x=0), so its ring left extent = w/2 - R. Column is ~150px + gap.
        Runnable orbColumnGuard = () -> {
            double w = orb.getWidth(), h = orb.getHeight();
            // drawn core = w/2 + biasX; ring radius = min(w,h)*0.28*sizeScale (matches Orb.draw)
            double orbLeftExtent = (w / 2 + orb.centerBiasX()) - Math.min(w, h) * 0.28 * orb.sizeScale();
            boolean room = orbLeftExtent > 150 && (h <= 0 || h > 480);
            orbColumn.setVisible(room); orbColumn.setManaged(room);
        };
        orb.widthProperty().addListener((o, a, b) -> orbColumnGuard.run());
        orb.heightProperty().addListener((o, a, b) -> orbColumnGuard.run());
        orbColumnGuard.run();

        fxLayer = new Pane();
        fxLayer.setPickOnBounds(false);   // only the frame/particles catch clicks; empty area passes through
        // keep a shown image frame + orb-shift correctly placed when the window is resized
        fxLayer.widthProperty().addListener((o, a, b) -> repositionImageFrame());
        fxLayer.heightProperty().addListener((o, a, b) -> repositionImageFrame());
        // also re-fit once the HUD panels have actually moved/resized (fullscreen <-> windowed),
        // so the stage uses their fresh positions rather than stale ones
        hudTop.boundsInParentProperty().addListener((o, a, b) -> repositionImageFrame());
        hudRail.boundsInParentProperty().addListener((o, a, b) -> repositionImageFrame());
        hudBottom.boundsInParentProperty().addListener((o, a, b) -> repositionImageFrame());

        // Siri-style glowing light hugging the bottom edge, shown while listening
        voiceGlow = new Region();
        voiceGlow.setMouseTransparent(true);
        voiceGlow.setPrefHeight(150); voiceGlow.setMaxHeight(150);
        // A many-stop gradient gives a soft feathered band with NO blur effect - so pulsing its opacity while
        // listening doesn't re-rasterise it every frame (the crash pattern). Extra stops replace the blur's softness.
        voiceGlow.setBackground(new Background(new BackgroundFill(
            new LinearGradient(0, 1, 0, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0.00, Color.web(BRIGHT, 0.85)),
                new Stop(0.18, Color.web(BRIGHT, 0.55)),
                new Stop(0.40, Color.web(AMBER, 0.28)),
                new Stop(0.68, Color.web(AMBER, 0.10)),
                new Stop(1.00, Color.web(AMBER, 0.0))),
            CornerRadii.EMPTY, Insets.EMPTY)));
        voiceGlow.setOpacity(0);
        StackPane.setAlignment(voiceGlow, Pos.BOTTOM_CENTER);

        // full-window hint shown only while a file drag hovers the window (see the drag handlers below)
        Label dropLabel = new Label("＋   Drop files to attach");
        dropLabel.setStyle("-fx-font-family:"+MONO+";-fx-font-size:24px;-fx-font-weight:bold;-fx-text-fill:"+BRIGHT+";");
        dropHint = new StackPane(dropLabel);
        dropHint.setStyle("-fx-background-color: rgba(20,10,4,0.62);"
            + "-fx-border-color:"+BRIGHT+";-fx-border-width:3;-fx-border-radius:18;-fx-border-insets:14;");
        dropHint.setVisible(false);
        dropHint.setMouseTransparent(true);   // never intercept clicks or the drag itself

        // glow sits behind the HUD so the controls stay crisp on top of it
        // transient warning banner under the orb: blinks for ~5s on an online<->offline flip, then hides.
        focusBanner = new Label();
        focusBanner.setVisible(false);
        focusBanner.setMouseTransparent(true);
        StackPane.setAlignment(focusBanner, Pos.BOTTOM_CENTER);
        StackPane.setMargin(focusBanner, new Insets(0, 0, 150, 0));
        rootStack = new StackPane(orbHost, voiceGlow, hud, fxLayer, focusBanner, dropHint);
        rootStack.setMinHeight(0); rootStack.setMinWidth(0);   // shrink to the window; children clip before the bottom bar

        // drag-and-drop files anywhere on the window -> stage them as attachments for the next command.
        rootStack.setOnDragOver(e -> {
            if (e.getDragboard().hasFiles()) {
                e.acceptTransferModes(javafx.scene.input.TransferMode.COPY);
                dropHint.setVisible(true);
            }
            e.consume();
        });
        rootStack.setOnDragExited(e -> { dropHint.setVisible(false); e.consume(); });
        rootStack.setOnDragDropped(e -> {
            javafx.scene.input.Dragboard db = e.getDragboard();
            boolean ok = db.hasFiles();
            if (ok) addAttachments(db.getFiles());
            dropHint.setVisible(false);
            e.setDropCompleted(ok);
            e.consume();
        });

        // Shrink the orb as the rail widens OR the window narrows. Canvas isn't a
        // Region so it ignores maxWidth - bind its width DIRECTLY. Clamp to 300 so
        // startup transients (rootStack.width == 0 briefly) don't ever pass a negative
        // width to the Canvas. orbHost's own pref/min/max are also bound so StackPane
        // lays it out at the same width and no visual overflow can happen.
        // The orb host spans from the left edge to just before the rail (no left inset).
        // A left inset would clip the orb's glow/particles at the Canvas edge and leave a
        // hard vertical "partition" mid-screen. The orb centers itself in this width; its
        // solid rings clear the agent column, and only its faint outer glow overlaps it.
        javafx.beans.binding.DoubleBinding orbTargetWidth =
            javafx.beans.binding.Bindings.createDoubleBinding(
                () -> Math.max(300, rootStack.getWidth() - railWidth.get() - 16),
                rootStack.widthProperty(), railWidth);
        StackPane.setAlignment(orbHost, Pos.CENTER_LEFT);
        orb.widthProperty().bind(orbTargetWidth);
        orbHost.prefWidthProperty().bind(orbTargetWidth);
        orbHost.minWidthProperty().bind(orbTargetWidth);
        orbHost.maxWidthProperty().bind(orbTargetWidth);
        // If the user SHRINKS the window past what the current rail width leaves for
        // the orb, auto-clamp the rail down so nothing overlaps. Runs on every window
        // resize; only shrinks (never widens) the rail on its own.
        rootStack.widthProperty().addListener((o, oldW, newW) -> {
            double sceneW = newW.doubleValue();
            if (sceneW <= 0) return;
            double maxRail = Math.max(260, sceneW - 340);
            if (railWidth.get() > maxRail) railWidth.set(maxRail);
        });
        // warm→dark diagonal so translucent HUD glass actually reads as translucent
        // (a flat fill would let a semi-transparent card look identical to a solid one).
        LinearGradient rootBg = new LinearGradient(0, 0, 1, 1, true, CycleMethod.NO_CYCLE,
            new Stop(0.00, Color.web("#140a05")),
            new Stop(0.55, Color.web("#0a0603")),
            new Stop(1.00, Color.web("#040201")));
        rootStack.setBackground(new Background(new BackgroundFill(rootBg, CornerRadii.EMPTY, Insets.EMPTY)));

        // ---- SCALE-TO-FIT: the whole HUD is designed at a fixed reference size and then
        // FLUID layout (like the Claude app): rootStack fills the whole window and every
        // region reflows to the available space - the orb grows into the center, the rail
        // and panels resize, the top/bottom bars stretch. No zoom, no letterbox. Works
        // identically windowed and fullscreen.
        javafx.scene.control.MenuBar menuBar = buildMenuBar();
        VBox sceneRoot = new VBox(menuBar, rootStack);
        VBox.setVgrow(rootStack, Priority.ALWAYS);   // menuBar is 0-height on macOS (system bar), rootStack fills the rest

        Scene scene = new Scene(sceneRoot, 1200, 860);
        scene.getStylesheets().add(scrollbarCss());   // amber scrollbars that match the HUD
        // Esc closes the HELP overlay (and any transient detail panel) without touching media frames.
        scene.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                if (helpPanel != null) { dismissHelp(); e.consume(); }
                else if (detailPanel != null) { dismissDetail(); e.consume(); }
            }
        });
        return scene;
    }

    /**
     * Approval for a risky (WRITE/DANGEROUS) tool. Runs on the engine's worker
     * thread; shows a modal dialog on the FX thread and blocks until the user
     * chooses. Replaces the terminal's stdin y/n prompt (which the GUI lacks).
     */
    private Gate.Decision requestApproval(Tool tool, Step step){
        // image generation isn't gated up front - we generate, show it, then ask
        // whether to SAVE it (see askSaveImage). So allow the generate step to run.
        if (tool.name().equals("image.generate")) return Gate.Decision.ALLOW_ONCE;
        java.util.concurrent.CompletableFuture<Gate.Decision> f = new java.util.concurrent.CompletableFuture<>();
        // INLINE approval, in the transcript (no popup). Still an explicit per-action confirm - the engine
        // thread blocks on f.get() until you choose. "Always" (WRITE tools only) stops it asking next time.
        Platform.runLater(() -> {
            log("approval needed: " + tool.name() + " [" + tool.risk() + "]");
            if (work != null) work.note("Waiting for your approval — " + tool.name() + "…");
            Label q = mono("Allow  " + tool.name() + "  [" + tool.risk() + "] ?", 11, INK);
            Label detail = mono(String.valueOf(step.args()), 9, DIM);
            detail.setWrapText(true); detail.setMaxWidth(360);
            Button allow = pillButton("Allow once");
            Button deny  = pillButton("Deny");
            boolean canAlways = tool.risk() == Tool.Risk.WRITE;   // DANGEROUS always re-asks (see Gate)
            Button always = canAlways ? pillButton("Always allow") : null;
            HBox btns = new HBox(8, allow);
            if (always != null) btns.getChildren().add(always);
            btns.getChildren().add(deny);
            btns.setAlignment(Pos.CENTER_LEFT);
            Label hint = canAlways
                ? mono("“Always allow” stops asking for " + tool.name() + " (manage it in the ? panel)", 8, DIM)
                : mono("high-risk — asked every time", 8, DIM);
            VBox box = new VBox(6, q, detail, btns, hint);
            box.setPadding(new Insets(10));
            box.setStyle(cardStyle());
            HBox rowc = new HBox(box); rowc.setAlignment(Pos.CENTER_LEFT);
            chat.getChildren().add(rowc); fadeIn(rowc);
            if (chatScroll != null) Platform.runLater(() -> chatScroll.setVvalue(1.0));
            allow.setOnAction(e -> { chat.getChildren().remove(rowc); log("approved: " + tool.name()); f.complete(Gate.Decision.ALLOW_ONCE); });
            deny.setOnAction(e  -> { chat.getChildren().remove(rowc); log("denied: " + tool.name());  f.complete(Gate.Decision.DENY); });
            if (always != null) always.setOnAction(e -> { chat.getChildren().remove(rowc); log("always allow: " + tool.name()); f.complete(Gate.Decision.ALLOW_ALWAYS); });
        });
        try { return f.get(); } catch (Exception e){ return Gate.Decision.DENY; }
    }

    /** thin amber, HUD-matching scroll bars (no white track/arrows), as an inline stylesheet. */
    private String scrollbarCss(){
        String css =
            ".scroll-pane, .scroll-pane > .viewport { -fx-background-color: transparent; }" +
            ".scroll-bar:vertical, .scroll-bar:horizontal { -fx-background-color: transparent; }" +
            ".scroll-bar:vertical { -fx-pref-width: 9; }" +
            ".scroll-bar:horizontal { -fx-pref-height: 9; }" +
            ".scroll-bar .track, .scroll-bar .track-background { -fx-background-color: transparent; -fx-border-color: transparent; }" +
            ".scroll-bar .thumb { -fx-background-color: rgba(240,144,46,0.40); -fx-background-radius: 6; }" +
            ".scroll-bar .thumb:hover { -fx-background-color: rgba(240,144,46,0.75); }" +
            ".scroll-bar .increment-button, .scroll-bar .decrement-button { -fx-background-color: transparent; -fx-padding: 0; }" +
            ".scroll-bar .increment-arrow, .scroll-bar .decrement-arrow { -fx-shape: \" \"; -fx-padding: 0; }" +
            ".scroll-pane .corner { -fx-background-color: transparent; }" +
            // ---- right-click context menu (Cut/Copy/Paste) themed to match Vyom ----
            ".context-menu { -fx-background-color: rgba(20,12,6,0.97); -fx-background-radius: 10;" +
            "  -fx-border-color: rgba(240,144,46,0.5); -fx-border-radius: 10; -fx-padding: 5;" +
            "  -fx-effect: dropshadow(gaussian, rgba(0,0,0,0.6), 20, 0.1, 0, 5); }" +
            ".menu-item { -fx-background-radius: 6; -fx-padding: 5 16 5 12; }" +
            ".menu-item .label { -fx-text-fill: #ffcf8f; -fx-font-family: 'SF Mono','Menlo',monospace; -fx-font-size: 12px; }" +
            ".menu-item:focused { -fx-background-color: rgba(240,144,46,0.22); -fx-background-radius: 6; }" +
            ".menu-item:focused .label { -fx-text-fill: #fff2dc; }" +
            ".menu-item:disabled .label { -fx-text-fill: #6f5228; }" +
            ".context-menu .separator .line { -fx-border-color: rgba(240,144,46,0.28); -fx-border-insets: 2 0 0 0; }" +
            // ---- text field caret + selection tint ----
            ".text-field { -fx-highlight-fill: rgba(240,144,46,0.35); -fx-highlight-text-fill: #fff2dc;" +
            "  -fx-text-fill: #ffcf8f; }";
        return "data:text/css;base64," +
            java.util.Base64.getEncoder().encodeToString(css.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    // ---------- telemetry loop ----------
    private void startTelemetry(){
        Thread t = new Thread(() -> {
            com.sun.management.OperatingSystemMXBean os =
                (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            while (true) {
                if (RENDER_PAUSED) { try { Thread.sleep(2000); } catch (InterruptedException e){ return; } continue; }  // hidden -> skip the poll + vm_stat spawn
                boolean up = ollama.isUp();
                double cpu = os.getCpuLoad();
                long total = os.getTotalMemorySize(), free = os.getFreeMemorySize();
                int cpuPct = (Double.isNaN(cpu) || cpu < 0) ? -1 : (int)Math.round(cpu*100);
                // honest RAM: macOS keeps "free" ~0 (it caches), so (total-free) always reads ~99%.
                // Use vm_stat's Activity-Monitor-style used% instead; fall back to the MXBean calc.
                int ram = macMemUsedPct();
                if (ram < 0) ram = total > 0 ? (int) Math.round((total - free) * 100.0 / total) : -1;
                final int ramPct = ram;
                Platform.runLater(() -> {
                    ollamaDot.setFill(Color.web(up ? OKGRN : OFFRED));
                    ollamaDot.setEffect(glow(10, up?0.8:0.4));
                    cpuLabel.setText(cpuPct<0 ? "CPU --" : "CPU "+cpuPct+"%");
                    ramLabel.setText(ramPct<0 ? "RAM --" : "RAM "+ramPct+"%");
                    // agent chips + mini-orbs: read each agent's CACHED status only (no new polling/data path)
                    boolean prahariWarn = vyom != null && !vyom.prahariOk();
                    boolean kavachWarn  = Kavach.I.blockedCount() > 0;
                    boolean netraWarn   = vyom != null && !vyom.netraOk();
                    boolean vaaniWarn   = vyom != null && !vyom.vaaniOk();
                    if (prahariLabel != null && vyom != null) {
                        prahariLabel.setText(vyom.healthSummary());
                        prahariLabel.setTextFill(Color.web(prahariWarn ? OFFRED : DIM));
                        prahariPill.setStyle(prahariWarn ? warnPill() : okPill());
                    }
                    if (kavachLabel != null) {
                        kavachLabel.setText(Kavach.I.summary());
                        kavachLabel.setTextFill(Color.web(kavachWarn ? OFFRED : DIM));
                        kavachPill.setStyle(kavachWarn ? warnPill() : okPill());
                    }
                    if (netraLabel != null && vyom != null) {
                        netraLabel.setText(vyom.netraSummary());
                        netraLabel.setTextFill(Color.web(netraWarn ? OFFRED : DIM));
                        netraPill.setStyle(netraWarn ? warnPill() : okPill());
                    }
                    if (vaaniLabel != null && vyom != null) {
                        vaaniLabel.setText(vyom.vaaniSummary());
                        vaaniLabel.setTextFill(Color.web(vaaniWarn ? OFFRED : DIM));
                        vaaniPill.setStyle(vaaniWarn ? warnPill() : okPill());
                    }
                    if (karaLabel != null && vyom != null) {
                        boolean karaWarn = !vyom.karaOk();   // OFFLINE / needs-grant reads as a soft warning tint
                        karaLabel.setText(vyom.karaSummary());
                        karaLabel.setTextFill(Color.web(karaWarn ? OFFRED : DIM));
                        karaPill.setStyle(karaWarn ? warnPill() : okPill());
                    }
                    if (buddhiLabel != null && vyom != null) {
                        buddhiLabel.setText(vyom.mindChip());       // compact live state on the chip
                        buddhiLabel.setTextFill(Color.web(DIM));
                        buddhiPill.setStyle(okPill());
                        if (mindTip != null) mindTip.setText(vyom.mindSummary());   // full read on hover
                    }
                    // agent emblems go OFFRED in agreement with their chips (order: prahari, kavach, netra, vaani)
                    if (agentOrbs != null) {
                        boolean[] warns = { prahariWarn, kavachWarn, netraWarn, vaaniWarn };
                        for (int i = 0; i < agentOrbs.length; i++) agentOrbs[i].setWarn(warns[i]);
                    }
                });
                try { Thread.sleep(2000); } catch (InterruptedException e){ return; }
            }
        }, "vyom-telemetry");
        t.setDaemon(true);
        t.start();
    }

    /** start always-on "Hey Vyom" listening (whisper.cpp and/or the ear sidecar). */
    private void startWakeWord(){
        if (!stt.available()) { log("voice off - whisper/ear not set up"); return; }
        VaaniEar ear = new VaaniEar(stt, vyom != null ? vyom.vaani() : null);
        ear.setLevelListener(v -> {
            orb.setVoiceLevel(v);
            orb.setVoiceActive(v > 0.04);
        });
        wake = ear;
        log("voice engine: vaani (portable AEC/NS/AGC, smart-turn, sentence TTS" + (stt.hasEar() ? ", ear sidecar" : "") + ")");
        wake.setListener(new Wake.Listener(){
            public void onCommand(String cmd){ Platform.runLater(() -> voiceSubmit(cmd, false)); }
            public void onOverlap(String cmd){ Platform.runLater(() -> voiceSubmit(cmd, true)); }
            public void onArmed(){ Platform.runLater(() -> {
                lastInputVoice = true;
                voiceState.setText("LISTENING…"); setVoiceGlow(true); armGlowTimeout();
            }); }
            public void onInterrupt(){ Platform.runLater(() -> stopSpeaking()); }
            public void onUnclear(){ Platform.runLater(() -> {
                lastInputVoice = true;
                voiceState.setText("LISTENING…"); setVoiceGlow(true); armGlowTimeout();
                addMsg("VYOM", "Sorry, say that again.");
                voiceOut.speakQuick("Sorry, say that again");
                if (wake != null) wake.arm();
            }); }
        });
        wake.start();
        voiceState.setText(idlePrompt());
        log("wake word active - say “Hey Vyom”");
    }

    private String idlePrompt(){ return (wake != null && wake.isRunning()) ? "SAY “HEY VYOM” or tap" : "TAP TO SPEAK"; }

    /** Siri-style bottom glow while Vyom is taking voice input. */
    private void setVoiceGlow(boolean on){
        if (voiceGlow == null) return;
        if (on){
            if (glowPulse == null){
                glowPulse = new FadeTransition(Duration.millis(850), voiceGlow);
                glowPulse.setFromValue(0.45); glowPulse.setToValue(1.0);
                glowPulse.setCycleCount(Animation.INDEFINITE);
                glowPulse.setAutoReverse(true);
                glowPulse.setInterpolator(Interpolator.EASE_BOTH);
            }
            glowPulse.playFromStart();
        } else {
            if (glowPulse != null) glowPulse.stop();
            FadeTransition out = new FadeTransition(Duration.millis(300), voiceGlow);
            out.setToValue(0); out.play();
        }
    }

    /** auto-hide the glow if an armed "Hey Vyom" gets no follow-up command. */
    private void armGlowTimeout(){
        if (glowTimeout != null) glowTimeout.stop();
        glowTimeout = new PauseTransition(Duration.seconds(12));
        glowTimeout.setOnFinished(e -> setVoiceGlow(false));
        glowTimeout.play();
    }

    /** honest macOS memory usage % (wired+active+compressed)/total via vm_stat; -1 if unavailable. */
    private static int macMemUsedPct(){
        try {
            Process p = new ProcessBuilder("vm_stat").redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            p.waitFor();
            long free = vmVal(out,"Pages free"), active = vmVal(out,"Pages active"),
                 inactive = vmVal(out,"Pages inactive"), spec = vmVal(out,"Pages speculative"),
                 wired = vmVal(out,"Pages wired down"), comp = vmVal(out,"occupied by compressor");
            long tot = free+active+inactive+spec+wired+comp;
            long used = active+wired+comp;   // Activity Monitor "Memory Used"-style
            return tot > 0 ? (int)Math.round(used*100.0/tot) : -1;
        } catch (Exception e){ return -1; }
    }
    private static long vmVal(String out, String label){
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(java.util.regex.Pattern.quote(label)+"\\D*(\\d+)").matcher(out);
        return m.find() ? Long.parseLong(m.group(1)) : 0;
    }

    /** Turn the wake-word listener ON/OFF persistently. When muted, Vyom never activates on
     *  hearing "Hey Vyom" (tap SPEAK still works). Survives typing/media state changes. */
    private void setMicMuted(boolean muted){
        micMuted = muted;
        if (wake != null){
            if (muted){ wake.tapDisarm(); wake.disarm(); wake.setPaused(true); }
            else       { wake.setPaused(cmdFocused || mediaHoldsMic); }
        }
        if (orb != null && muted){ orb.setVoiceActive(false); }
        setVoiceGlow(false);
        updateWakeToggle();
        voiceState.setText(muted ? "WAKE WORD OFF" : idlePrompt());
        log(muted ? "wake word muted — Vyom won't respond to its name" : "wake word active — say “Hey Vyom”");
    }

    // Vector microphone icons (Material Design paths, 24x24) - drawn as SVGPath so they
    // take an amber fill instead of a fixed-color emoji. MIC_OFF has the diagonal slash.
    private static final String MIC_ON =
        "M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3z"
      + "M17 11c0 2.76-2.24 5-5 5s-5-2.24-5-5H5c0 3.53 2.61 6.43 6 6.92V21h2v-3.08c3.39-.49 6-3.39 6-6.92h-2z";
    private static final String MIC_OFF =
        "M19 11h-1.7c0 .74-.16 1.43-.43 2.05l1.23 1.23c.56-.98.9-2.09.9-3.28z"
      + "M15 11.16V5c0-1.66-1.34-3-3-3S9 3.34 9 5v.18l6 5.98zM4.27 3L3 4.27l6 6V11c0 1.66 1.33 3 2.99 3 .22 0 .44-.03.65-.08l1.66 1.66c-.71.33-1.5.52-2.31.52-2.76 0-5.3-2.1-5.3-5.1H5c0 3.41 2.72 6.23 6 6.72V21h2v-3.28c.91-.13 1.77-.45 2.54-.9L19.73 21 21 19.73 4.27 3z";

    private javafx.scene.Node micIconNode(boolean muted){
        javafx.scene.shape.SVGPath p = new javafx.scene.shape.SVGPath();
        p.setContent(muted ? MIC_OFF : MIC_ON);
        p.setFill(Color.web(muted ? "#8a6636" : BRIGHT));   // amber to match the theme
        p.setScaleX(0.72); p.setScaleY(0.72);
        return new javafx.scene.Group(p);   // Group reports the scaled bounds for tight layout
    }

    /** WAKE toggle in the input row: "WAKE ON" (bright amber) when listening, "WAKE OFF" (dim) when muted. */
    private void updateWakeToggle(){
        if (wakeToggle == null) return;
        wakeToggle.setGraphic(null);   // text-only in the input row, kept short
        wakeToggle.setText(micMuted ? "WAKE OFF" : "WAKE ON");
        wakeToggle.setStyle(togglePillStyle(!micMuted, false));
    }

    /** MUTE toggle in the input row: "VOICE ON" when Vyom speaks, "VOICE OFF" (red) when his voice is muted. */
    private void updateMuteToggle(){
        if (muteToggle == null) return;
        boolean on = (voiceOut == null) || !voiceOut.isMuted();   // ON = Vyom speaks aloud
        muteToggle.setText(on ? "VOICE ON" : "VOICE OFF");
        muteToggle.setStyle(togglePillStyle(on, !on));   // muted -> red alert tint
    }

    /** shared input-row toggle-pill style: bright amber when on, dim amber when off, red when {@code alert}
     *  (a deliberately-silenced state). Height comes from the label's own min/pref height. */
    private String togglePillStyle(boolean on, boolean alert){
        String txt, border, bg;
        if (alert) {            // off + alert (voice muted): red-ish, clearly silenced
            txt = "#eaa892"; border = "rgba(224,120,92,0.50)"; bg = "rgba(84,34,26,0.36)";
        } else if (on) {        // on: warm amber glass
            txt = BRIGHT; border = "rgba(240,144,46,0.55)";
            bg = "linear-gradient(to bottom, rgba(130,90,50,0.40) 0%, rgba(90,58,30,0.44) 100%)";
        } else {                // off: dim amber
            txt = "#8a6636"; border = "rgba(240,144,46,0.28)"; bg = "rgba(60,42,24,0.30)";
        }
        return "-fx-font-size:11px;-fx-font-family:"+MONO+";-fx-text-fill:"+txt+";-fx-alignment:center;"
            + "-fx-padding:0 15;-fx-background-radius:22;-fx-border-radius:22;-fx-border-width:1;-fx-cursor:hand;"
            + "-fx-background-color:"+bg+";-fx-border-color:"+border+";";
    }

    /** a small dim caption that labels a segmented control ("EFFORT", "BRAIN"), macOS-toolbar style. */
    private Label modeCaption(String text){
        Label l = new Label(text);
        l.setStyle("-fx-font-size:9px;-fx-font-family:"+MONO+";-fx-text-fill:#9a7648;");
        return l;
    }


    /** repaint the EFFORT toggle to the current level (used after the engine loads / an external change). */
    private void updateEffortDrop(){
        if (effortDrop != null) effortDrop.setActive(Vivek.effort().ordinal());
    }

    /** repaint the BRAIN toggle; index 1 (LOCAL) when pinned. Null-safe until the engine is ready. */
    private void updateBrainDrop(){
        if (brainDrop == null) return;
        int active = (vyom != null) ? (vyom.brain() == AiRouter.Brain.ONLINE ? 0 : vyom.brain() == AiRouter.Brain.LOCAL ? 2 : 1) : 1;
        brainDrop.setActive(active);
    }

    /** A macOS-style expanding segmented toggle for the mode bar with a frosted "clear glass" finish. Collapsed,
     *  it's a small glass pill showing only the current value (no caret). Click it and it slides open into the full
     *  segmented row — every option under one glass track, a glossy amber thumb (teal for BRAIN·LOCAL) riding over
     *  the active one. You pick either by clicking a segment or by DRAGGING the thumb, which tracks the cursor 1:1
     *  and snaps to the nearest segment when you let go. It does NOT slam shut on a pick — it stays open on your
     *  choice, and closes only when you click somewhere else or after ~5s of no interaction, then shrinks back to
     *  just the value.
     *
     *  Built as a StackPane that swaps between the collapsed pill and the expanded track, so it sizes to whichever
     *  is showing and the mode bar reflows around it. {@code teal} decides which option index tints teal (BRAIN's
     *  LOCAL); everything else is amber. */
    private final class MacToggle extends StackPane {
        private final String[] opts;
        private final java.util.function.IntConsumer onPick;
        private final java.util.function.IntPredicate teal;
        private int active;
        private boolean expanded = false;
        private static final double SEG_W = 58, H = 26;

        private final Label pill = new Label();                 // collapsed view
        private final StackPane track = new StackPane();        // expanded view (thumb + segment labels)
        private final Region thumb = new Region();
        private final Label[] segs;
        private final javafx.animation.PauseTransition idleClose;   // ~5s no-interaction auto-collapse
        private TranslateTransition slide;                      // the running snap animation, if any
        private javafx.event.EventHandler<javafx.scene.input.MouseEvent> outsideCollapse;

        MacToggle(String[] opts, int active, java.util.function.IntPredicate teal,
                  java.util.function.IntConsumer onPick){
            this.opts = opts; this.active = active; this.teal = teal; this.onPick = onPick;
            this.segs = new Label[opts.length];
            setAlignment(Pos.CENTER_LEFT);

            idleClose = new javafx.animation.PauseTransition(Duration.seconds(5));
            idleClose.setOnFinished(e -> collapse());

            // ---- collapsed pill: the resting state, shows only the current value ----
            pill.setMinHeight(H); pill.setPrefHeight(H);
            pill.setMinWidth(66); pill.setAlignment(Pos.CENTER);
            pill.setCursor(Cursor.HAND);
            pill.setOnMouseClicked(e -> { e.consume(); expand(); });

            // ---- expanded track: fixed width = one segment per option ----
            double trackW = SEG_W * opts.length;
            track.setPrefSize(trackW, H); track.setMinSize(trackW, H); track.setMaxSize(trackW, H);
            track.setAlignment(Pos.CENTER_LEFT);
            track.setCursor(Cursor.HAND);
            track.setStyle(trackGlass());

            thumb.setPrefSize(SEG_W, H); thumb.setMinSize(SEG_W, H); thumb.setMaxSize(SEG_W, H);
            thumb.setMouseTransparent(true);   // the track owns the drag; the thumb just follows
            StackPane.setAlignment(thumb, Pos.CENTER_LEFT);

            HBox row = new HBox();
            row.setAlignment(Pos.CENTER_LEFT);
            row.setMouseTransparent(true);     // segments are visual; the track's handlers drive selection
            for (int i = 0; i < opts.length; i++){
                Label s = new Label(opts[i]);
                s.setPrefSize(SEG_W, H); s.setMinSize(SEG_W, H); s.setMaxSize(SEG_W, H);
                s.setAlignment(Pos.CENTER);
                segs[i] = s; row.getChildren().add(s);
            }
            track.getChildren().addAll(thumb, row);

            // press/drag: the thumb follows the cursor 1:1 (no lag). release: snap to the nearest segment + commit.
            track.setOnMousePressed(ev -> { ev.consume(); follow(ev.getX()); });
            track.setOnMouseDragged(ev -> { ev.consume(); follow(ev.getX()); });
            track.setOnMouseReleased(ev -> { ev.consume(); snapCommit(); });

            getChildren().add(pill);
            repaintCollapsed();
        }

        /** external repaint (engine came up, or effort/brain changed elsewhere). */
        void setActive(int idx){
            this.active = Math.max(0, Math.min(opts.length - 1, idx));
            if (expanded){ animateThumbTo(active); paintSegs(active); }
            else repaintCollapsed();
        }

        private void expand(){
            if (expanded) return;
            expanded = true;
            getChildren().setAll(track);
            placeThumb(active * SEG_W); paintThumb(active); paintSegs(active);
            track.setOpacity(0);
            FadeTransition ft = new FadeTransition(Duration.millis(120), track);
            ft.setToValue(1); ft.play();
            // click-away closes it unchanged
            outsideCollapse = ev -> {
                if (!localToScene(getBoundsInLocal()).contains(ev.getSceneX(), ev.getSceneY())) collapse();
            };
            if (getScene() != null)
                getScene().addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, outsideCollapse);
            idleClose.playFromStart();   // arm the 5s auto-close
        }

        private void collapse(){
            idleClose.stop();
            if (!expanded){ repaintCollapsed(); return; }
            expanded = false;
            if (outsideCollapse != null && getScene() != null)
                getScene().removeEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, outsideCollapse);
            outsideCollapse = null;
            repaintCollapsed();
            getChildren().setAll(pill);
        }

        /** the thumb follows the cursor directly while dragging: its centre sits under the pointer (clamped to the
         *  row), so it moves smoothly with the mouse rather than hopping between segments. Highlights the nearest. */
        private void follow(double localX){
            stopSlide();
            double x = Math.max(0, Math.min((opts.length - 1) * SEG_W, localX - SEG_W / 2));
            thumb.setTranslateX(x);
            int near = (int) Math.round(x / SEG_W);
            near = Math.max(0, Math.min(opts.length - 1, near));
            paintThumb(near); paintSegs(near);
            idleClose.playFromStart();   // any touch resets the idle timer
        }

        /** on release: snap the thumb to the segment it's nearest, commit that choice, and stay open (the row only
         *  closes on an outside click or the 5s idle timer). */
        private void snapCommit(){
            int idx = (int) Math.round(thumb.getTranslateX() / SEG_W);
            idx = Math.max(0, Math.min(opts.length - 1, idx));
            active = idx;
            animateThumbTo(idx); paintSegs(idx);
            onPick.accept(idx);
            idleClose.playFromStart();
        }

        private void stopSlide(){ if (slide != null){ slide.stop(); slide = null; } }
        private void placeThumb(double x){ stopSlide(); thumb.setTranslateX(x); }

        private void animateThumbTo(int idx){
            paintThumb(idx);
            stopSlide();
            slide = new TranslateTransition(Duration.millis(150), thumb);
            slide.setToX(idx * SEG_W); slide.setInterpolator(Interpolator.EASE_OUT); slide.play();
        }

        /** the label riding the thumb reads bright (with a soft shadow so it holds on the glass); the rest read dim. */
        private void paintSegs(int idx){
            for (int i = 0; i < segs.length; i++){
                boolean on = (i == idx);
                segs[i].setStyle("-fx-font-size:10px;-fx-font-family:"+MONO+";"
                    + "-fx-text-fill:" + (on ? "#fff4e6" : "#c49a6a") + ";"
                    + (on ? "-fx-font-weight:bold;-fx-effect:dropshadow(gaussian, rgba(0,0,0,0.55), 2,0,0,1);" : ""));
            }
        }

        private void repaintCollapsed(){
            boolean t = teal.test(active);
            pill.setText(opts[active]);
            pill.setStyle(pillGlass(t));
        }

        // ---- the "warm glass" finishes: a translucent near-black base under a WARM amber sheen (not a cold white
        // frost — that fought the theme), an amber hairline border to match the app's cards, and (on the thumb) a
        // soft drop shadow so the selected key lifts like a macOS control. ----

        private void paintThumb(int idx){ thumb.setStyle(thumbGlass(teal.test(idx))); }

        private String trackGlass(){
            return "-fx-background-color:"
                + " rgba(20,12,6,0.50),"
                + " linear-gradient(to bottom, rgba(255,196,132,0.10) 0%, rgba(255,180,110,0.03) 44%, rgba(255,180,110,0.0) 100%);"
                + "-fx-background-radius:12,12;-fx-background-insets:0,0;"
                + "-fx-border-color: rgba(240,144,46,0.30);-fx-border-width:1;-fx-border-radius:12;";
        }

        private String thumbGlass(boolean t){
            String tint = t ? "linear-gradient(to bottom, rgba(96,214,186,0.60) 0%, rgba(58,176,150,0.56) 100%)"
                            : "linear-gradient(to bottom, rgba(246,166,74,0.66) 0%, rgba(214,124,36,0.60) 100%)";
            // a warm top sheen (amber-tinted, or faintly warm on teal) rather than a cold white gloss
            String sheen = t ? "linear-gradient(to bottom, rgba(224,255,246,0.34) 0%, rgba(210,250,240,0.08) 55%, rgba(210,250,240,0.0) 100%)"
                             : "linear-gradient(to bottom, rgba(255,224,180,0.38) 0%, rgba(255,210,150,0.09) 55%, rgba(255,210,150,0.0) 100%)";
            String edge = t ? "rgba(150,232,212,0.70)" : "rgba(255,198,132,0.72)";
            return "-fx-background-color: " + tint + ", " + sheen + ";"
                + "-fx-background-radius:10,10;-fx-background-insets:0,0;"
                + "-fx-border-color:"+edge+";-fx-border-width:1;-fx-border-radius:10;"
                + "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.40), 7, 0.0, 0, 1);";
        }

        private String pillGlass(boolean t){
            String txt  = t ? "#a8ecdc" : BRIGHT;
            String edge = t ? "rgba(120,220,198,0.42)" : "rgba(240,144,46,0.42)";
            return "-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-text-fill:"+txt+";-fx-alignment:center;"
                + "-fx-padding:3 12;-fx-cursor:hand;"
                + "-fx-background-color:"
                + " rgba(20,12,6,0.44),"
                + " linear-gradient(to bottom, rgba(255,196,132,0.12) 0%, rgba(255,180,110,0.02) 100%);"
                + "-fx-background-radius:11,11;-fx-background-insets:0,0;"
                + "-fx-border-color:"+edge+";-fx-border-width:1;-fx-border-radius:11;";
        }
    }

    private void toggleVoice(){
        if (wake == null || !wake.isRunning()) {
            log("voice off - ear not running");
            return;
        }
        if (micMuted) { setMicMuted(false); }   // tapping SPEAK while muted re-enables the wake word
        if (wake.isTap()) {
            wake.tapDisarm();
            orb.setVoiceActive(false); setVoiceGlow(false);
            voiceState.setText(idlePrompt());
            return;
        }
        lastInputVoice = true;
        wake.tapArm();
        orb.setVoiceActive(true); setVoiceGlow(true); armGlowTimeout();
        voiceState.setText("LISTENING…");
        log("tap listen — speak");
    }

    private void voiceSubmit(String cmd, boolean overlap) {
        lastInputVoice = true;
        setVoiceGlow(false);
        orb.setThinking();
        boolean mid = overlap || (voiceOut != null && (voiceOut.isPlaying() || voiceOut.isLive())) || work != null;
        String heard = (voiceOut != null) ? voiceOut.heardText() : "";
        if (mid) stopSpeaking();
        String goal = (mid && heard != null && !heard.isBlank()) ? VaaniLex.continueTurn(heard, cmd) : cmd;
        submit(goal, cmd);
    }

    private void cue(String say, String shown) {
        if (voiceOut == null) { addMsg("VYOM", shown); return; }
        if (voiceOut.aborted() || voiceOut.liveSpoke() || voiceOut.isBusy()) {
            typeMsg("VYOM", shown, speechDurationMs(shown));
            return;
        }
        voiceOut.speak(say, d -> Platform.runLater(() ->
            typeMsg("VYOM", shown, d > 0 ? d : speechDurationMs(shown))));
    }

    // ---------- composer attachments ----------

    /** Stage files (from the + picker or a drag-drop) as pending attachments, de-duped by path. */
    private void addAttachments(java.util.List<File> files) {
        if (files == null) return;
        for (File f : files) {
            if (f == null || !f.isFile()) continue;   // skip folders / vanished paths
            boolean dup = attachments.stream().anyMatch(a -> a.getAbsolutePath().equals(f.getAbsolutePath()));
            if (!dup && attachments.size() < 20) {
                attachments.add(f);
                if (vyom != null) vyom.allowAttachment(f);   // picking a file is consent to read it, wherever it lives
            }
        }
        refreshAttachBar();
        if (cmdBox != null) cmdBox.requestFocus();   // land back in the text box, ready to type
    }

    private void clearAttachments() { attachments.clear(); refreshAttachBar(); }

    /** Rebuild the chip tray from the pending list; collapse it when nothing is staged. */
    private void refreshAttachBar() {
        if (attachBar == null) return;
        attachBar.getChildren().clear();
        boolean has = !attachments.isEmpty();
        attachBar.setVisible(has);
        attachBar.setManaged(has);
        for (File f : new java.util.ArrayList<>(attachments)) attachBar.getChildren().add(attachChip(f));
    }

    /** Rebuild the quick-action bar from the saved set: one chip per feature button (click runs it, right-click
     *  removes it) plus a trailing ＋ to add your own. Hidden only if it would be completely empty. */
    private void refreshQuickBar() {
        if (quickBar == null || quickActions == null) return;
        quickBar.getChildren().clear();
        for (QuickActions.Action a : quickActions.all()) {
            Label chip = miniPill(a.label());
            javafx.scene.control.Tooltip.install(chip,
                new javafx.scene.control.Tooltip(a.goal() + "\n(click to run  ·  right-click to remove)"));
            chip.setOnMouseClicked(e -> {
                e.consume();
                if (e.getButton() == javafx.scene.input.MouseButton.SECONDARY) { quickActions.remove(a.label()); refreshQuickBar(); }
                else submit(a.goal());
            });
            quickBar.getChildren().add(chip);
        }
        if (!quickActions.isFull()) {
            Label add = miniPill("＋");
            javafx.scene.control.Tooltip.install(add, new javafx.scene.control.Tooltip("Add your own feature button"));
            add.setOnMouseClicked(e -> { e.consume(); addQuickActionFlow(); });
            quickBar.getChildren().add(add);
        }
        boolean any = !quickBar.getChildren().isEmpty();
        quickBar.setVisible(any); quickBar.setManaged(any);
    }

    /** Add-a-quick-action flow: ask for a label, then the goal it should run, then save + re-render the bar. */
    private void addQuickActionFlow() {
        String label = promptText("New feature button", "Button label (e.g. \"Inbox\"):");
        if (label == null || label.strip().isEmpty()) return;
        String goal = promptText("New feature button", "What should it ask Vyom to do?");
        if (goal == null || goal.strip().isEmpty()) return;
        String err = quickActions.add(label, goal);
        if (err != null) log("quick action: " + err);
        refreshQuickBar();
    }

    /** A small modal text prompt; returns the entered text, or null if cancelled/closed. */
    private String promptText(String title, String prompt) {
        javafx.scene.control.TextInputDialog d = new javafx.scene.control.TextInputDialog();
        d.setTitle(title);
        d.setHeaderText(null);
        d.setContentText(prompt);
        if (stage != null) d.initOwner(stage);
        java.util.Optional<String> r = d.showAndWait();
        return r.orElse(null);
    }

    /** One removable pill for a staged file: glyph + name + ✕. */
    private Node attachChip(File f) {
        Label name = new Label(fileGlyph(f) + "  " + f.getName());
        name.setStyle("-fx-text-fill:"+INK+";-fx-font-family:"+MONO+";-fx-font-size:11px;");
        Label x = new Label("✕");
        x.setStyle("-fx-text-fill:"+DIM+";-fx-font-family:"+MONO+";-fx-font-size:11px;-fx-cursor:hand;-fx-padding:0 2 0 4;");
        x.setOnMouseEntered(e -> x.setStyle(x.getStyle().replace(DIM, BRIGHT)));
        x.setOnMouseExited (e -> x.setStyle(x.getStyle().replace(BRIGHT, DIM)));
        x.setOnMouseClicked(e -> { attachments.remove(f); refreshAttachBar(); });
        HBox chip = new HBox(2, name, x);
        chip.setAlignment(Pos.CENTER_LEFT);
        chip.setPadding(new Insets(4, 8, 4, 10));
        javafx.scene.control.Tooltip.install(chip, new javafx.scene.control.Tooltip(f.getAbsolutePath()));
        chip.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(130,90,50,0.30) 0%, rgba(90,58,30,0.34) 100%);"
            + "-fx-background-radius:14;-fx-border-color: rgba(240,144,46,0.40);-fx-border-radius:14;-fx-border-width:1;");
        return chip;
    }

    /** A tiny type glyph for a chip, by extension. */
    private String fileGlyph(File f) {
        String n = f.getName().toLowerCase();
        int dot = n.lastIndexOf('.');
        String ext = dot >= 0 ? n.substring(dot + 1) : "";
        switch (ext) {
            case "png": case "jpg": case "jpeg": case "gif": case "webp": case "bmp": case "heic": case "svg": return "🖼";
            case "pdf": return "📕";
            case "doc": case "docx": case "rtf": case "odt": return "📄";
            case "xls": case "xlsx": case "csv": return "📊";
            case "ppt": case "pptx": return "📑";
            case "mp4": case "mov": case "mkv": case "webm": case "avi": return "🎞";
            case "mp3": case "wav": case "m4a": case "aac": case "flac": return "🎵";
            case "zip": case "tar": case "gz": return "🗜";
            default: return "📎";
        }
    }

    /**
     * Fold any staged attachments into the goal handed to the engine and a clean line shown in
     * the transcript, then clear the tray. Returns {goalForEngine, displayForChat}. When nothing
     * is staged both are just the typed text. The engine's planner routes each path itself
     * (fs.read for documents, image.look for pictures).
     */
    private String[] withAttachments(String text) {
        String t = text == null ? "" : text.strip();
        if (attachments.isEmpty()) return new String[]{ t, t };
        java.util.List<File> files = new java.util.ArrayList<>(attachments);
        clearAttachments();
        if (t.isEmpty())
            t = files.size() == 1 ? "Open the attached file and tell me what's in it."
                                  : "Open the attached files and tell me what's in them.";
        StringBuilder goal = new StringBuilder(t);
        goal.append("\n\nAttached file").append(files.size() > 1 ? "s" : "").append(":");
        for (File f : files) goal.append("\n- ").append(f.getAbsolutePath());
        StringBuilder disp = new StringBuilder(t).append("   ");
        for (int i = 0; i < files.size(); i++) disp.append(i == 0 ? "📎 " : ", ").append(files.get(i).getName());
        return new String[]{ goal.toString(), disp.toString() };
    }

    private void submit(String goal){ submit(goal, goal); }

    private void submit(String goal, String display){
        if (vyom == null){ addMsg("VYOM","(engine still starting…)"); return; }
        // "help" / "commands" / "what can you do" -> open the HELP overlay locally (no engine call)
        if (goal != null) {
            String h = goal.strip().toLowerCase().replaceAll("[?.!]+$", "");
            if (h.equals("help") || h.equals("commands") || h.equals("command list")
                || h.equals("what can you do") || h.equals("show help") || h.equals("menu")) {
                addMsg("YASH", display == null || display.isBlank() ? goal : display);
                Platform.runLater(() -> { if (helpPanel == null) showHelp(); });
                return;
            }
        }
        // record for ↑/↓ history (skip a pure repeat of the last one), and reset the cursor to the fresh line
        if (goal != null && !goal.isBlank()
            && (cmdHistory.isEmpty() || !cmdHistory.get(cmdHistory.size() - 1).equals(goal))) cmdHistory.add(goal);
        histIdx = cmdHistory.size(); histDraft = "";
        dismissDetail();   // close any transient detail/picker panel; open MEDIA frames persist across commands
        addMsg("YASH", display == null || display.isBlank() ? goal : display);
        // New-command-interrupt: if a task is already running, SUPERSEDE it - ask it to stop now (its next
        // checkpoint bails and releases the engine lock) and cut any speech, so this command interrupts
        // instead of silently queueing behind the old one. run() clears the latch once it starts, under
        // the lock, so this new run begins clean. Without this, run()'s `synchronized` made you wait.
        if (running.get() > 0) {
            Cancel.request("superseded");
            try { if (voiceOut != null) voiceOut.stop(); } catch (Exception ignore) {}
            if (work != null) { try { work.finish(); } catch (Exception ignore) {} work = null; }   // close the superseded turn's block
        }
        running.incrementAndGet();
        work = new WorkBlock();   // live progress, inline in the transcript, until this turn finishes
        if (wake != null) wake.setBusy(true);
        long t0 = System.nanoTime();
        new Thread(() -> {
            long gen = SpeakStream.begin();
            SpeakStream.set(acc -> {
                Platform.runLater(this::cancelFiller);
                voiceOut.feedLive(acc);
            });
            voiceOut.beginLive();
            String reply;
            try {
                reply = vyom.run(goal);
            } finally {
                SpeakStream.clear();
                voiceOut.endLive();
                if (wake != null) wake.setBusy(false);
                running.decrementAndGet();
            }
            long ms = (System.nanoTime()-t0)/1_000_000;
            boolean cloud = vyom.lastUsedCloud();
            String winner = vyom.lastCloudWinner();
            Platform.runLater(() -> {
                if (gen != SpeakStream.epoch()) return;
                routeLabel.setText(cloud ? (winner.isBlank() ? "CLOUD" : winner.toUpperCase()) : "LOCAL");
                routeLabel.setTextFill(Color.web(cloud ? BRIGHT : DIM));
                log("done in " + fmt(ms) + " · " + (cloud ? ("cloud:"+winner) : "local"));
                if (work != null) { work.finish(); work = null; }
                Matcher cm = CONSOLE_MARK.matcher(reply);
                Matcher rm = REPORT_MARK.matcher(reply);
                Matcher wm = WEB_MARK.matcher(reply);
                if (cm.find()) {
                    runInConsole(cm.group(1), cm.group(2));
                    cue("Opening console", "Opening a console for: " + cm.group(1));
                } else if (wm.find()) {
                    java.util.List<String> urls = new java.util.ArrayList<>();
                    wm.reset();
                    while (wm.find()) urls.add(wm.group(1));
                    // Open STAGGERED, not all at once: creating several Chromium browsers in the same instant races
                    // CEF's main-thread visibility/font path and crashes it. ~700ms apart lets each window fully
                    // settle before the next starts (same as opening them one command at a time, which is safe).
                    revealWeb(urls.get(0));
                    for (int k = 1; k < urls.size(); k++) {
                        final String u = urls.get(k);
                        javafx.animation.PauseTransition pt = new javafx.animation.PauseTransition(Duration.millis(700 * k));
                        pt.setOnFinished(ev -> revealWeb(u));
                        pt.play();
                    }
                    final int nOpened = urls.size();
                    cue("Opening the web engine", nOpened > 1 ? "Opening " + nOpened + " pages in Chromium." : "Opening it in the Chromium engine.");
                } else if (rm.find()) {
                    String verdict = reply.contains(" - verdict: ")
                        ? reply.substring(reply.indexOf("verdict:")).split("\\R")[0].trim() : "";
                    revealReport(rm.group(1), rm.group(2), rm.group(3));
                    String say = verdict.isBlank() ? "Here's the link safety report" : ("Link report ready. " + verdict);
                    cue(say, "Here's the link safety report" + (verdict.isBlank() ? "." : " — " + verdict + "."));
                } else if (reply.contains("VYOM_YT_PICK")) {
                    showYouTubePicker(reply);
                    cue("Here's what I found", "Here's what I found on YouTube.");
                } else if (looksLikeYouTubePlay(reply)) {
                    maybePlayYouTube(reply);
                    cue("Playing from YouTube", "Playing from YouTube.");
                } else if (reply.contains("VYOM_YT_BROWSER")) {
                    openYouTubeInBrowser(reply);
                    cue("That one won't embed, opening it in your browser", "That one won't embed — opened it in your browser.");
                } else if (looksLikeVideo(reply)) {
                    // play the located video in the HUD frame; speak a clean line (not the marker/path)
                    maybePlayVideo(reply);
                    cue("Here is your video", "Here's your video.");
                } else if (looksLikeImage(reply)) {
                    // don't echo the raw "image saved (...): /path"; show a clean line + animation
                    maybeShowImage(reply);
                    cue("Here is your image", "Here's your image.");
                } else if (looksRawWebDump(reply)) {
                    /* don't paste TABLE DATA / SEARCH RESULTS into the transcript */
                    } else if (worthSpeaking(reply)) {
                    if (voiceOut.aborted()) {
                        String heard = voiceOut.heardText();
                        addMsg("VYOM", (heard == null || heard.isBlank()) ? reply : heard);
                    } else if (voiceOut.liveSpoke() || voiceOut.isBusy()) {
                        typeMsg("VYOM", reply, speechDurationMs(reply));
                    } else {
                        voiceOut.speak(reply, d -> Platform.runLater(() -> typeMsg("VYOM", reply, d > 0 ? d : speechDurationMs(reply))));
                    }
                } else {
                    addMsg("VYOM", reply);    // not spoken -> show immediately
                }
                // contact disambiguation: render the numbered options as tappable chips under the message
                if (reply != null && reply.contains("tap one below")) showContactChoices();
            });
        }, "vyom-run").start();
    }

    /** Render the pending contact-pick options (from a Sampark disambiguation) as tappable chips in the
     *  transcript; a tap picks that option and sends — the same as typing its number. */
    private void showContactChoices(){
        if (vyom == null) return;
        java.util.List<String> opts = vyom.pendingContactChoices();
        if (opts.isEmpty()) return;
        javafx.scene.layout.FlowPane chips = new javafx.scene.layout.FlowPane(8, 8);
        chips.setPadding(new Insets(2, 0, 2, 0));
        HBox rowc = new HBox(chips); rowc.setAlignment(Pos.CENTER_LEFT);
        for (int i = 0; i < opts.size(); i++){
            final int n = i + 1;
            Button b = pillButton(n + "  " + opts.get(i));
            b.setOnAction(e -> { chat.getChildren().remove(rowc); submit(String.valueOf(n)); });
            chips.getChildren().add(b);
        }
        chat.getChildren().add(rowc); fadeIn(rowc);
        if (chatScroll != null) Platform.runLater(() -> chatScroll.setVvalue(1.0));
    }

    // ---------- chat + activity ----------
    private void addMsg(String who, String text){ addBubble(who, text); }

    /** A proactive scheduled task finished on its own: show it in the transcript AND fire a macOS notification
     *  so the user sees it even if the window isn't focused. */
    private void deliverProactive(String goal, String result){
        log("⏰ scheduled task ran: " + goal);
        addMsg("VYOM", "⏰ " + goal + "\n\n" + result);
        String snippet = result.replace("\n", " ").strip();
        if (snippet.length() > 200) snippet = snippet.substring(0, 198) + "…";
        macNotify("Vyom · " + goal, snippet);
    }

    /** Fire a native macOS notification (off-thread; content is AppleScript-quoted, never interpolated raw). */
    private void macNotify(String title, String body){
        final String t = title.length() > 60 ? title.substring(0, 58) + "…" : title;
        new Thread(() -> {
            try { new ProcessBuilder("osascript", "-e",
                    "display notification " + Osa.quote(body) + " with title " + Osa.quote(t)).start();
            } catch (Exception ignored) {}
        }, "mac-notify").start();
    }

    /** A tiny hover-highlight text link used for the per-message copy/reuse actions. */
    private Label actionLink(String txt){
        Label l = new Label(txt);
        String s = "-fx-font-size:9px;-fx-font-family:"+MONO+";-fx-cursor:hand;-fx-padding:1 5;-fx-background-radius:6;";
        l.setStyle(s + "-fx-text-fill:"+DIM+";");
        l.setOnMouseEntered(e -> l.setStyle(s + "-fx-text-fill:"+BRIGHT+";-fx-background-color:rgba(240,144,46,0.12);"));
        l.setOnMouseExited(e  -> l.setStyle(s + "-fx-text-fill:"+DIM+";"));
        return l;
    }

    /** build a chat bubble with the given (possibly empty) text; return its body label. */
    private Label addBubble(String who, String text){
        boolean me = who.equals("YASH");
        Label body = new Label(text);
        body.setWrapText(true);
        body.setMaxWidth(280);
        body.setStyle("-fx-font-size:12px;-fx-font-family:"+SANS+";-fx-text-fill:"+(me?INK:BRIGHT)+";"
            +"-fx-background-color:"+(me?"rgba(140,170,210,0.10)":"rgba(240,144,46,0.10)")+";"
            +"-fx-background-radius:12;-fx-padding:8 12;"
            +"-fx-border-color:"+(me?"rgba(140,170,210,0.25)":"rgba(240,144,46,0.30)")+";-fx-border-radius:12;");
        Label meta = new Label((me?"YASH":"VYOM") + " · " + LocalTime.now().format(CLOCK));
        meta.setStyle("-fx-font-size:8px;-fx-font-family:"+MONO+";-fx-text-fill:"+DIM+";-fx-padding:0 4;");

        // hover actions: copy any message; on YOUR commands also "reuse" (drop it back in the input to re-run/edit).
        Label copy = actionLink("⧉ copy");
        copy.setOnMouseClicked(ev -> {
            javafx.scene.input.ClipboardContent cc = new javafx.scene.input.ClipboardContent();
            cc.putString(body.getText());
            javafx.scene.input.Clipboard.getSystemClipboard().setContent(cc);
            copy.setText("✓ copied");
            javafx.animation.PauseTransition pt = new javafx.animation.PauseTransition(Duration.millis(1100));
            pt.setOnFinished(x -> copy.setText("⧉ copy")); pt.play();
        });
        final Node[] rowHolder = new Node[1];   // reuse handler needs the row, which is built just below
        HBox actions = new HBox(6, copy);
        if (me) {
            Label reuse = actionLink("↺ reuse");
            reuse.setOnMouseClicked(ev -> {
                // "rewind" only when THIS is the most recent command: drop its block + answer (everything below)
                // and forget that turn, so re-submitting replaces it in place. Older commands just refill the input.
                Node lastUserRow = null;
                for (Node n : chat.getChildren()) if ("YASH".equals(n.getProperties().get("who"))) lastUserRow = n;
                if (rowHolder[0] != null && rowHolder[0] == lastUserRow) {
                    int idx = chat.getChildren().indexOf(rowHolder[0]);
                    if (idx >= 0) chat.getChildren().remove(idx, chat.getChildren().size());
                    if (vyom != null) vyom.undoLastTurn();
                }
                if (cmdBox != null) { cmdBox.setText(text); cmdBox.requestFocus(); cmdBox.positionCaret(text.length()); }
            });
            actions.getChildren().add(reuse);
        }
        actions.setAlignment(me ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        actions.setVisible(false); actions.setManaged(false);   // revealed on hover only

        VBox bubble = new VBox(2, body, meta, actions);
        bubble.setAlignment(me ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        HBox row = new HBox(bubble);
        row.getProperties().put("who", who);   // tag so "rewind" can find the last user command
        rowHolder[0] = row;
        row.setAlignment(me ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        row.setOnMouseEntered(ev -> { actions.setVisible(true);  actions.setManaged(true); });
        row.setOnMouseExited(ev  -> { actions.setVisible(false); actions.setManaged(false); });
        chat.getChildren().add(row);
        sessionMsgs.add(new Object[]{ who, body });   // remember for "new session" save (Label grows if streamed)
        fadeIn(row);
        if (chatScroll!=null) Platform.runLater(() -> chatScroll.setVvalue(1.0));
        return body;
    }

    /** type text into a fresh bubble letter-by-letter, paced to finish with the voice. */
    private void typeMsg(String who, String full, double durationMs){
        Label body = addBubble(who, "");
        int len = full.length();
        double per = Math.max(14, durationMs / Math.max(1, len));   // ms per character
        final int[] i = {0};
        Timeline tl = new Timeline(new KeyFrame(Duration.millis(per), e -> {
            i[0]++;
            body.setText(full.substring(0, Math.min(i[0], len)));
            if (chatScroll != null) chatScroll.setVvalue(1.0);
        }));
        tl.setCycleCount(len);
        if (currentType != null) currentType.stop();
        currentType = tl;
        tl.play();
    }

    /** barge-in: stop Vyom talking (and freeze the typing) when the user says "stop"/"vyom". */
    private void stopSpeaking(){
        String heard = voiceOut.heardText();
        String script = voiceOut.fullScript();
        voiceOut.stop();
        if (vyom != null && script != null && !script.isBlank())
            vyom.truncateLastSpoken(heard, script);
        if (currentType != null) currentType.stop();
        orb.setIdle();
        setVoiceGlow(false);
        log("stopped by voice");
    }

    /** rough spoken duration so typing keeps pace with the voice. Uses ~165 wpm
     *  (a touch under say's 180) to account for its punctuation pauses, so the text
     *  tracks the voice instead of racing ahead of it. */
    private double speechDurationMs(String t){
        int words = (t == null || t.isBlank()) ? 1 : t.trim().split("\\s+").length;
        return words * (60000.0 / 165);
    }

    /** live engine feed: wired from onStatus() (previously a no-op). */
    private void log(String s){
        maybeShowImage(s);   // catch an image saved in an intermediate step
        if (activity == null) return;
        Label l = new Label(LocalTime.now().format(CLOCK) + "  " + s);
        l.setWrapText(true);
        l.setMaxWidth(320);
        l.setStyle("-fx-font-size:9.5px;-fx-font-family:"+MONO+";-fx-text-fill:"+DIM+";");
        activity.getChildren().add(l);
        while (activity.getChildren().size() > 200) activity.getChildren().remove(0);
        fadeIn(l);
        if (activityScroll!=null) Platform.runLater(() -> activityScroll.setVvalue(1.0));
    }

    /**
     * WorkBlock - the live progress strip that sits in the TRANSCRIPT directly under your command,
     * so a long turn never looks stuck. While the turn runs it shows a spinner, the step Vyom is on
     * right now, and the elapsed time; when the turn ends it collapses to ONE summary line
     * ("Ran 4 steps · 3.2s ›") which expands on click to show every step, ticked ✓ or ✗.
     *
     * A trivial turn (one step, no failure, under 3s - i.e. a plain answer) removes its own block, so
     * ordinary conversation stays clean and only real work leaves a trace.
     */
    private final class WorkBlock {
        private static final String[] SPIN = {"⠋","⠙","⠹","⠸","⠼","⠴","⠦","⠧","⠇","⠏"};

        private final VBox row, details = new VBox(2);
        private final Label head = new Label();
        private final Timeline tick;
        private final long t0 = System.nanoTime();

        private Label running;              // the step line in flight, ticked ✓/✗ when it ends
        private String now = "Thinking…";   // what the headline says while working
        private int steps;
        private boolean failed, open, done;

        WorkBlock(){
            head.setStyle(style(DIM));
            head.setCursor(Cursor.HAND);
            head.setOnMouseClicked(e -> toggle());
            head.setText(SPIN[0] + "  " + now);

            details.setPadding(new Insets(3,0,2,14));
            details.setVisible(false); details.setManaged(false);

            row = new VBox(1, head, details);
            row.setPadding(new Insets(1,0,1,8));
            row.setStyle("-fx-border-color:transparent transparent transparent rgba(240,144,46,0.28);"
                       + "-fx-border-width:0 0 0 2;");
            chat.getChildren().add(row);
            fadeIn(row);

            final int[] f = {0};
            tick = new Timeline(new KeyFrame(Duration.millis(90), e -> {
                f[0]++;
                head.setText(SPIN[f[0] % SPIN.length] + "  " + now + "   " + fmt(elapsedMs()));
            }));
            tick.setCycleCount(Timeline.INDEFINITE);
            tick.play();
        }

        private String style(String colour){
            return "-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-text-fill:"+colour+";-fx-padding:1 4;";
        }
        private long elapsedMs(){ return (System.nanoTime()-t0)/1_000_000; }

        /** a step is starting: it becomes the headline and joins the (collapsed) step list. */
        void step(String label){
            if (done) return;
            steps++;
            now = label;
            running = line("·  " + label, DIM);
            details.getChildren().add(running);
            while (details.getChildren().size() > 60) details.getChildren().remove(0);
            if (open && chatScroll != null) chatScroll.setVvalue(1.0);
        }

        /** the announced step finished: tick it ✓ or ✗ in the step list. */
        void stepEnd(boolean ok){
            if (done || running == null) return;
            if (!ok) failed = true;
            running.setText((ok ? "✓  " : "✗  ") + running.getText().substring(3));
            running.setStyle(lineStyle(ok ? DIM : OFFRED));
            running = null;
        }

        /** a non-step beat worth showing in place (e.g. waiting on your approval). */
        void note(String s){
            if (done) return;
            now = s;
            details.getChildren().add(line("·  " + s, DIM));
        }

        private Label line(String text, String colour){
            Label l = new Label(text);
            l.setWrapText(true); l.setMaxWidth(290);
            l.setStyle(lineStyle(colour));
            return l;
        }
        private String lineStyle(String colour){
            return "-fx-font-size:9.5px;-fx-font-family:"+MONO+";-fx-text-fill:"+colour+";";
        }

        private void toggle(){
            open = !open;
            details.setVisible(open); details.setManaged(open);
            if (done) head.setText(summary());
            if (chatScroll != null) Platform.runLater(() -> chatScroll.setVvalue(1.0));
        }

        private String summary(){
            return (failed ? "✗  " : "✓  ") + "Ran " + steps + (steps == 1 ? " step" : " steps")
                 + " · " + fmt(elapsedMs()) + "   " + (open ? "⌄" : "›");
        }

        /** the turn is over: collapse to the summary line, or drop the block if nothing worth keeping. */
        void finish(){
            if (done) return;
            stepEnd(true);                      // tick anything still in flight before we close
            done = true;
            tick.stop();
            if (steps <= 1 && !failed && elapsedMs() < 3000) { chat.getChildren().remove(row); return; }
            head.setText(summary());
            head.setStyle(style(failed ? OFFRED : DIM));
        }
    }

    /** Raw fetch/search blobs must not land in the transcript as the "answer". */
    private static boolean looksRawWebDump(String r){
        if (r == null) return false;
        return r.contains("TABLE DATA FROM PAGE") || r.contains("SEARCH RESULTS:")
                || r.contains("LIST ITEMS FROM PAGE") || r.contains("DIRECT ANSWER:");
    }

    /**
     * Only speak conversational answers, not mechanical output. Vyom stays quiet on
     * file paths, listings, tables, code, and status noise (the chat still shows them).
     */
    private boolean worthSpeaking(String r){
        if (r == null) return false;
        String s = r.strip();
        if (s.isEmpty()) return false;
        String low = s.toLowerCase();
        if (low.equals("plan complete") || low.equals("plan stopped")
            || low.equals("no steps produced") || low.equals("no answer")) return false;
        if (s.startsWith("(") && s.endsWith(")")) return false;          // status like "(engine still starting…)"
        if (s.contains("```")) return false;                             // code block
        if (s.contains("/Users/") || IMG_PATH.matcher(s).find()) return false;  // file path / dump
        if (s.contains(" | ")) return false;                            // tabular data (e.g. a spreadsheet)
        if (s.length() > 1200) return false;                            // a long dump, not conversation
        return true;
    }

    // ---------- generated-image display ----------
    /** true if the reply carries a real image file path (a generated image result). */
    private boolean looksLikeImage(String text){
        if (text == null) return false;
        Matcher v = VIEW_PATH.matcher(text);                 // photo.show marker (preview)
        while (v.find()) if (new File(v.group(1)).isFile()) return true;
        Matcher m = IMG_PATH.matcher(text);                  // any saved image path
        while (m.find()) if (new File(m.group(1)).isFile()) return true;
        return false;
    }

    /** true if the reply carries a video.show marker pointing at a real file. */
    private boolean looksLikeVideo(String text){
        if (text == null) return false;
        Matcher m = PLAY_PATH.matcher(text);
        while (m.find()) if (new File(m.group(1)).isFile()) return true;
        return false;
    }

    /** Play the video.show-marked file in the HUD frame (first marker in the reply). */
    private void maybePlayVideo(String text){
        if (text == null) return;
        Matcher m = PLAY_PATH.matcher(text);
        if (m.find()){
            File f = new File(m.group(1));
            if (f.isFile()) revealVideo(f);
        }
    }

    /** Find any saved image path in engine text and show it inline (once each). */
    private void maybeShowImage(String text){
        if (text == null || chat == null) return;
        // PHOTO PREVIEW (photo.show): display the marked file in the SAME frame, but NO save/discard prompt.
        // Marking it shown also makes the generated-image loop below skip it, so askSaveImage never fires.
        Matcher pv = VIEW_PATH.matcher(text);
        while (pv.find()){
            String path = pv.group(1);
            if (shownImages.contains(path)) continue;
            File f = new File(path);
            if (!f.isFile()) continue;
            shownImages.add(path);
            revealImage(f);                       // reuse the existing image frame (Quick-Look style)
        }
        Matcher m = IMG_PATH.matcher(text);
        while (m.find()){
            String path = m.group(1);
            if (shownImages.contains(path)) continue;
            File f = new File(path);
            if (!f.isFile()) continue;
            shownImages.add(path);
            revealImage(f);                       // orb-emitted image animation
            PauseTransition ask = new PauseTransition(Duration.millis(1200));
            // runLater: showAndWait() is illegal *inside* an animation pulse, so hop
            // out of the transition's callback to a normal FX tick before prompting
            ask.setOnFinished(e -> Platform.runLater(() -> askSaveImage(f)));
            ask.play();
        }
    }

    // ---------- orb-emitted image animation ----------
    /**
     * Reveal an image: the orb slides left and shrinks, a particle flies from its
     * rim to the frame spot, a hollow frame opens there and the image fades in.
     * If a frame is already showing (a new image), the old one bursts first.
     * Falls back to a plain chat thumbnail if anything goes wrong.
     */
    private void revealImage(File f){
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        if (W <= 0 || H <= 0) { showThumbnail(f); return; }
        // We need the image's real dimensions to stage the frame, but decoding a large image on the FX
        // thread would freeze the whole UI (orb, input, animations) for the whole decode — right when
        // we're showing media. A JavaFX Image is safe to build off-thread and then use in an ImageView
        // on FX, so decode on a worker and hop back to stage it.
        new Thread(() -> {
            Image img;
            try { img = new Image(f.toURI().toString()); }
            catch (Throwable t) { Platform.runLater(() -> showThumbnail(f)); return; }
            if (img.isError() || img.getWidth() <= 0 || img.getHeight() <= 0) {
                Platform.runLater(() -> showThumbnail(f)); return;
            }
            Platform.runLater(() -> revealImageStaged(f, img));
        }, "vyom-image-decode").start();
    }

    /** Stage a fully-decoded image into an orb-emitted frame. Runs on the FX thread; {@code img} is loaded. */
    private void revealImageStaged(File f, Image img){
        try {
            double W = fxLayer.getWidth(), H = fxLayer.getHeight();
            if (W <= 0 || H <= 0) { showThumbnail(f); return; }
            enforceCaps(false);
            boolean first = frames.isEmpty();

            double ar = (img.getWidth() > 0 && img.getHeight() > 0) ? img.getWidth() / img.getHeight() : 1.0;
            double[] g = imageStage(ar);
            double cw = g[0], ch = g[1], frameCX = g[2], frameCY = g[3], pad = g[4];
            double fw = cw + 2 * pad, fh = ch + 2 * pad;
            if (fw < 220 || ch < 120) { showThumbnail(f); return; }   // window too small to stage it big

            double cascade = cascadeFor();
            double scale = 0.60, tx = -W * 0.30;
            double orbR  = Math.min(W, H) * 0.34 * scale;
            double[] ec = orbCoreFx(); double emitX = ec[0], emitY = ec[1];
            if (first) animateOrb(tx, scale);            // shift the orb aside only for the first frame

            ImageView iv = new ImageView(img);
            iv.setPreserveRatio(true); iv.setSmooth(true);
            iv.setFitWidth(cw); iv.setFitHeight(ch);
            StackPane frame = new StackPane(iv);
            frame.setPadding(new Insets(pad));
            frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
            frame.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(30,18,10,0.82) 0%, rgba(10,6,3,0.78) 55%, rgba(4,2,1,0.85) 100%);"
                         + "-fx-background-radius:14;"
                         + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
            frame.setEffect(glow(34, 0.5));
            double lx = frameCX - fw / 2 - cascade, ly = frameCY - fh / 2 + cascade;
            frame.setLayoutX(lx); frame.setLayoutY(ly);
            frame.setOpacity(0); frame.setScaleX(0.02); frame.setScaleY(0.02);
            frame.setTranslateX(emitX - (lx + fw / 2)); frame.setTranslateY(emitY - (ly + fh / 2));
            frame.setCursor(Cursor.HAND);

            MediaFrame mf = new MediaFrame(frame, "photo"); mf.ar = ar; mf.cascade = cascade;
            frame.setOnMouseClicked(e -> { if (!mf.dragging) closeFrame(mf); });   // a drag must not dismiss
            frame.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> frame.toFront());   // click -> raise
            fxLayer.getChildren().add(frame);
            frames.add(mf);
            addFrameChrome(mf, true);   // drag-move (anywhere) + resize grip + a ✕ (photos have none otherwise)

            Circle p = new Circle(5, Color.web(BRIGHT));
            p.setEffect(glow(14, 0.9));
            p.setLayoutX(emitX); p.setLayoutY(emitY);
            fxLayer.getChildren().add(p);

            Timeline travel = new Timeline(new KeyFrame(Duration.millis(480),
                new KeyValue(p.layoutXProperty(), lx + fw / 2, Interpolator.EASE_BOTH),
                new KeyValue(p.layoutYProperty(), ly + fh / 2, Interpolator.EASE_BOTH)));
            travel.setOnFinished(ev -> {
                fxLayer.getChildren().remove(p);
                Timeline expand = new Timeline(new KeyFrame(Duration.millis(440),
                    new KeyValue(frame.translateXProperty(), 0, Interpolator.EASE_BOTH),
                    new KeyValue(frame.translateYProperty(), 0, Interpolator.EASE_BOTH),
                    new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                    new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                    new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
                expand.play();
            });
            travel.play();
        } catch (Exception e) { showThumbnail(f); }
    }

    /** cascade offset for a newly-opened frame so multiple frames don't stack exactly on top of each other. */
    private double cascadeFor(){ return Math.min(frames.size(), 5) * 26; }

    /** enforce the frame caps before opening a new one: total MAX_FRAMES, and MAX_WEBVIEWS simultaneous YouTube. */
    private void enforceCaps(boolean isWeb){
        if (isWeb){
            int web = 0; MediaFrame oldestWeb = null;
            for (MediaFrame m : frames) if (m.web != null) { web++; if (oldestWeb == null) oldestWeb = m; }
            if (web >= MAX_WEBVIEWS && oldestWeb != null) closeFrame(oldestWeb);
        }
        while (frames.size() >= MAX_FRAMES) closeFrame(frames.get(0));
    }

    /** install the single stage.fullScreenProperty listener that drives enter/exit for whichever frame is fullscreen. */
    private void installFrameGlobalFs(){
        if (videoFsListener != null || stage == null) return;
        stage.setFullScreenExitHint("");   // suppress the default "Press Esc" hint; Esc still exits
        videoFsListener = (o, was, isFs) -> {
            if (isFs) { if (pendingFsFrame != null) { enterFsLayout(pendingFsFrame); pendingFsFrame = null; } }
            else { MediaFrame fr = fullscreenFrame; fullscreenFrame = null; if (fr != null) exitFsLayout(fr); }
        };
        stage.fullScreenProperty().addListener(videoFsListener);
    }

    // ---------- orb-emitted video playback (stage 2) ----------
    /**
     * Play a local video in the SAME frame photos use: the orb slides left + shrinks, a particle flies
     * over, a framed MediaView opens and starts playing. Reuses imageStage() geometry and dismissImage().
     * The MediaPlayer is tracked in activeVideo and ALWAYS released (stop+dispose) on dismiss/replace, so
     * no player leaks and audio never continues after the frame closes. Load/decode failures are caught
     * (MediaException + setOnError) and reported cleanly - the app never hangs or crashes.
     */
    private void revealVideo(File f){
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        if (W <= 0 || H <= 0) { addMsg("VYOM", "Can't open the video frame right now."); return; }
        enforceCaps(false);
        boolean first = frames.isEmpty();

        MediaPlayer mp;
        try {
            Media media = new Media(f.toURI().toString());
            mp = new MediaPlayer(media);
        } catch (Exception ex) {
            addMsg("VYOM", "Couldn't play that video (unsupported or unreadable file).");
            return;
        }
        MediaFrame mf = new MediaFrame("video"); mf.player = mp;
        mp.setCycleCount(1);
        mp.setOnError(() -> Platform.runLater(() -> videoError(mf)));

        MediaView mv = new MediaView(mp);
        mv.setPreserveRatio(true); mv.setSmooth(true);

        // open at 16:9 (the real dimensions arrive async on READY), staged clear of the HUD panels
        mf.ar = 16.0 / 9.0;
        double[] g = imageStage(mf.ar);
        double cw = g[0], ch = g[1], frameCX = g[2], frameCY = g[3], pad = g[4];
        double fw = cw + 2 * pad, fh = ch + 2 * pad;
        if (fw < 220 || ch < 120) { mp.dispose(); addMsg("VYOM", "Window's too small to play the video."); return; }
        mv.setFitWidth(cw); mv.setFitHeight(ch);

        double cascade = cascadeFor();
        double scale = 0.60, tx = -W * 0.30;
        double orbR = Math.min(W, H) * 0.34 * scale;
        double[] ec = orbCoreFx(); double emitX = ec[0], emitY = ec[1];
        if (first) animateOrb(tx, scale);

        // ---- playback controls (burnt-orange). Each consumes its own clicks; the VIDEO frame itself has
        //      NO click-to-dismiss (unlike photos) - a video is dismissed via the ✕ button or next command. ----
        String btn = glassBtn(AMBER);
        Button back = new Button("⏪ 10");  back.setStyle(btn);
        Button pp   = new Button("⏸");      pp.setStyle(btn);
        Button fwd  = new Button("10 ⏩");  fwd.setStyle(btn);
        Button full = new Button("⛶");      full.setStyle(btn);
        pp.setOnAction(e -> {
            if (mp.getStatus() == MediaPlayer.Status.PLAYING) { mp.pause(); pp.setText("▶"); }
            else { mp.play(); pp.setText("⏸"); }
        });
        back.setOnAction(e -> seekRelative(mp, -10));
        fwd.setOnAction(e -> seekRelative(mp, +10));
        full.setOnAction(e -> toggleFullscreen(mf));

        Label time = new Label("0:00 / 0:00");
        time.setStyle("-fx-text-fill:"+INK+";-fx-font-family:"+MONO+";-fx-font-size:11px;");

        Slider seek = new Slider(0, 1, 0);
        seek.setMaxWidth(Double.MAX_VALUE);
        seek.setStyle("-fx-base:#2a160b;-fx-control-inner-background:#3a1e0e;");
        // live position -> slider + time (fires ~4x/sec; skip while the user is dragging so it isn't fought)
        mp.currentTimeProperty().addListener((o, ov, nv) -> {
            if (!seek.isValueChanging()) seek.setValue(nv.toSeconds());
            time.setText(fmtTime(nv) + " / " + fmtTime(mp.getTotalDuration()));
        });
        seek.valueChangingProperty().addListener((o, was, changing) -> {   // drag release -> seek
            if (!changing) mp.seek(Duration.seconds(seek.getValue()));
        });
        seek.setOnMouseClicked(e -> { mp.seek(Duration.seconds(seek.getValue())); e.consume(); });   // click track -> seek

        Region spacer = new Region(); HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox row = new HBox(8, back, pp, fwd, spacer, time, full);
        row.setAlignment(Pos.CENTER_LEFT);
        VBox bar = new VBox(4, seek, row);
        bar.setMaxWidth(Double.MAX_VALUE);
        bar.setPadding(new Insets(6, 30, 8, 12));   // extra right pad so ⛶ clears the bottom-right resize grip
        bar.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(20,12,6,0.55) 0%, rgba(4,2,1,0.75) 100%);"
                   + "-fx-background-radius:0 0 12 12;");
        bar.setOnMousePressed(e -> e.consume());   // consume so bar clicks never reach the frame's double-click
        bar.setOnMouseClicked(e -> e.consume());

        // Pin ALL controls to the BOTTOM via a mouse-transparent overlay: its empty center lets a
        // double-click reach the video (fullscreen), and only the bottom bar intercepts clicks.
        BorderPane overlay = new BorderPane();
        overlay.setPickOnBounds(false);
        overlay.setBottom(bar);

        // TOP-RIGHT: minimize (—) beside close (✕). Minimize collapses to the media chip.
        Button minb = new Button("—"); minb.setStyle(btn);
        minb.setOnAction(e -> toggleMinimize(mf)); minb.setOnMouseClicked(e -> e.consume());
        Button close = new Button("✕");
        close.setStyle(btn);
        close.setOnAction(e -> closeFrame(mf));
        close.setOnMouseClicked(e -> e.consume());
        HBox topRight = new HBox(6, minb, close); topRight.setPickOnBounds(false);

        StackPane frame = new StackPane(mv, overlay, topRight);   // MediaView is child(0) so reposition/fill refits it
        StackPane.setAlignment(topRight, Pos.TOP_RIGHT);
        StackPane.setMargin(topRight, new Insets(6, 6, 0, 0));
        frame.setPadding(new Insets(pad));
        frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
        frame.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(30,18,10,0.88) 0%, rgba(10,6,3,0.85) 55%, rgba(4,2,1,0.92) 100%);"
                     + "-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        // NO blur Effect on a media/WebView frame: a DropShadow re-rasterises the whole live
        // content every repaint (major lag). The amber border gives definition instead.
        double lx = frameCX - fw / 2 - cascade, ly = frameCY - fh / 2 + cascade;
        frame.setLayoutX(lx); frame.setLayoutY(ly);
        frame.setOpacity(0); frame.setScaleX(0.02); frame.setScaleY(0.02);
        frame.setTranslateX(emitX - (lx + fw / 2)); frame.setTranslateY(emitY - (ly + fh / 2));
        // single click reaches the controls; a DOUBLE click toggles fullscreen; a drag must not count as a click.
        frame.setOnMouseClicked(e -> { if (e.getClickCount() == 2 && !mf.dragging) toggleFullscreen(mf); });
        frame.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> frame.toFront());   // click -> raise
        fxLayer.getChildren().add(frame);
        mf.node = frame; mf.cascade = cascade; mf.controls = bar; mf.close = close;
        frames.add(mf); openAudio();
        addFrameChrome(mf, false);   // drag-move (anywhere) + resize grip (✕ already present)
        frame.hoverProperty().addListener((o, was, hov) -> { if (fullscreenFrame != mf) setControlsVisible(mf, hov); });
        installFrameGlobalFs();

        // once ready: snap the frame to the video's REAL aspect ratio, size the seek bar, then play
        mp.setOnReady(() -> {
            int vw = mp.getMedia().getWidth(), vh = mp.getMedia().getHeight();
            if (vw > 0 && vh > 0) { mf.ar = (double) vw / vh; if (!mf.userPlaced) positionFrame(mf); }
            Duration total = mp.getTotalDuration();
            if (total != null && !total.isUnknown() && total.toSeconds() > 0) seek.setMax(total.toSeconds());
            time.setText("0:00 / " + fmtTime(total));
            mp.play();
        });

        Circle p = new Circle(5, Color.web(BRIGHT));
        p.setEffect(glow(14, 0.9));
        p.setLayoutX(emitX); p.setLayoutY(emitY);
        fxLayer.getChildren().add(p);
        Timeline travel = new Timeline(new KeyFrame(Duration.millis(480),
            new KeyValue(p.layoutXProperty(), frameCX, Interpolator.EASE_BOTH),
            new KeyValue(p.layoutYProperty(), frameCY, Interpolator.EASE_BOTH)));
        travel.setOnFinished(ev -> {
            fxLayer.getChildren().remove(p);
            Timeline expand = new Timeline(new KeyFrame(Duration.millis(440),
                new KeyValue(frame.translateXProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.translateYProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            expand.play();
        });
        travel.play();
    }

    /** m:ss (or h:mm:ss when long) for the time display; unknown/indefinite -> 0:00. */
    private static String fmtTime(Duration d){
        if (d == null || d.isUnknown() || d.isIndefinite()) return "0:00";
        long s = (long) Math.max(0, d.toSeconds());
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, sec) : String.format("%d:%02d", m, sec);
    }

    /** seek by delta seconds, clamped to [0, total]. */
    private void seekRelative(MediaPlayer mp, double delta){
        if (mp == null) return;
        Duration total = mp.getTotalDuration();
        double max = (total != null && !total.isUnknown()) ? total.toSeconds() : Double.MAX_VALUE;
        double target = mp.getCurrentTime().toSeconds() + delta;
        if (target < 0) target = 0;
        if (target > max) target = max;
        mp.seek(Duration.seconds(target));
    }

    // ---------- YouTube (stage 3): play in a WebView, or a results picker ----------

    private boolean looksLikeYouTubePlay(String text){ return text != null && YT_PLAY.matcher(text).find(); }

    /** play the youtube.play-marked id in the WebView frame. */
    private void maybePlayYouTube(String text){
        if (text == null) return;
        Matcher m = YT_PLAY.matcher(text);
        if (m.find()) revealYouTube(m.group(1));
    }

    /** open a non-embeddable video's watch URL in the system browser (the fallback, never a black frame). */
    private void openYouTubeInBrowser(String text){
        if (text == null) return;
        Matcher m = YT_BROWSER.matcher(text);
        if (m.find()) openBrowser(m.group(1));
    }

    private void openBrowser(String url){
        if (url == null || url.isBlank()) return;
        // macOS `open <url>` is the ONE reliable path and never double-launches. The old code tried
        // Desktop.browse() first, but from a JavaFX process that routinely opens a stray blank browser
        // window AND then throws an internal AWT/Cocoa exception - so the catch ran `open` a second time,
        // producing two windows (one empty, one working). Go straight to `open`; only fall back to
        // Desktop.browse() if `open` itself can't be launched (never happens on macOS).
        try {
            new ProcessBuilder("open", url).start();
            return;
        } catch (Exception ignored) {}
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE))
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
        } catch (Exception ignored) {}
    }

    /** Play a YouTube video in a WebView, framed in fxLayer like local video (same staging, fullscreen,
     *  auto-hide, ✕/next-command dismiss). Controls are minimal (⛶ fullscreen, ⧉ open-in-browser) since the
     *  embed has its own play/seek. If the embed fails to load, fall back to the browser (never a black frame).
     *  The WebView is tracked in activeWeb and released (about:blank -> audio stops) by releaseVideo(). */
    private void revealYouTube(String id){
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        if (W <= 0 || H <= 0) { addMsg("VYOM", "Can't open the video frame right now."); return; }
        enforceCaps(true);   // total cap + limit simultaneous WebViews (memory-heavy)
        boolean first = frames.isEmpty();

        WebView web = new WebView();
        MediaFrame mf = new MediaFrame("youtube"); mf.web = web;
        WebEngine eng = web.getEngine();
        String watchUrl = "https://www.youtube.com/watch?v=" + id;
        eng.getLoadWorker().stateProperty().addListener((o, os, ns) -> {
            if (ns == Worker.State.FAILED) {   // embed couldn't load -> browser fallback, no black frame
                openBrowser(watchUrl);
                addMsg("VYOM", "Couldn't embed that video - opened it in your browser.");
                closeFrame(mf);
            }
        });
        // a modern UA + loading the embed inside an iframe on a real (loopback) origin sends a valid
        // Referer, which avoids YouTube's "error 153" that a top-level /embed/ load triggers.
        eng.setUserAgent("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 "
                       + "(KHTML, like Gecko) Version/17.0 Safari/605.1.15");
        eng.load(EmbedServer.urlFor(id));

        mf.ar = 16.0 / 9.0;
        double[] g = imageStage(mf.ar);
        double cw = g[0], ch = g[1], frameCX = g[2], frameCY = g[3], pad = g[4];
        double fw = cw + 2 * pad, fh = ch + 2 * pad;
        if (fw < 220 || ch < 120) { try { eng.load("about:blank"); } catch (Exception e){} addMsg("VYOM", "Window's too small to play the video."); return; }
        web.setPrefSize(cw, ch); web.setMaxSize(cw, ch); web.setMinSize(cw, ch);

        double cascade = cascadeFor();
        double scale = 0.60, tx = -W * 0.30;
        double orbR = Math.min(W, H) * 0.34 * scale;
        double[] ec = orbCoreFx(); double emitX = ec[0], emitY = ec[1];
        if (first) animateOrb(tx, scale);

        String btn = glassBtn(AMBER);
        Button full  = new Button("⛶");         full.setStyle(btn);  full.setOnAction(e -> toggleFullscreen(mf));
        Button openb = new Button("⧉ browser"); openb.setStyle(btn); openb.setOnAction(e -> openBrowser(watchUrl));
        HBox row = new HBox(8, full, openb); row.setAlignment(Pos.CENTER_LEFT);
        VBox bar = new VBox(row);
        bar.setPadding(new Insets(6, 30, 8, 12));   // extra right pad so buttons clear the resize grip
        bar.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(20,12,6,0.55) 0%, rgba(4,2,1,0.75) 100%);"
                   + "-fx-background-radius:0 0 12 12;");
        bar.setOnMousePressed(e -> e.consume()); bar.setOnMouseClicked(e -> e.consume());
        BorderPane overlay = new BorderPane(); overlay.setPickOnBounds(false); overlay.setBottom(bar);

        // TOP-RIGHT: minimize (—) beside close (✕). Minimize collapses to the media chip.
        Button minb = new Button("—"); minb.setStyle(btn);
        minb.setOnAction(e -> toggleMinimize(mf)); minb.setOnMouseClicked(e -> e.consume());
        Button close = new Button("✕"); close.setStyle(btn);
        close.setOnAction(e -> closeFrame(mf)); close.setOnMouseClicked(e -> e.consume());
        HBox topRight = new HBox(6, minb, close); topRight.setPickOnBounds(false);

        StackPane frame = new StackPane(web, overlay, topRight);   // WebView is child(0) so reposition/fill refits it
        StackPane.setAlignment(topRight, Pos.TOP_RIGHT);
        StackPane.setMargin(topRight, new Insets(6, 6, 0, 0));
        frame.setPadding(new Insets(pad));
        frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
        frame.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(30,18,10,0.88) 0%, rgba(10,6,3,0.85) 55%, rgba(4,2,1,0.92) 100%);"
                     + "-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        // NO blur Effect on a media/WebView frame: a DropShadow re-rasterises the whole live
        // content every repaint (major lag). The amber border gives definition instead.
        double lx = frameCX - fw / 2 - cascade, ly = frameCY - fh / 2 + cascade;
        frame.setLayoutX(lx); frame.setLayoutY(ly);
        frame.setOpacity(0); frame.setScaleX(0.02); frame.setScaleY(0.02);
        frame.setTranslateX(emitX - (lx + fw / 2)); frame.setTranslateY(emitY - (ly + fh / 2));
        frame.setOnMouseClicked(e -> { if (e.getClickCount() == 2 && !mf.dragging) toggleFullscreen(mf); });
        frame.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> frame.toFront());   // click -> raise
        fxLayer.getChildren().add(frame);
        mf.node = frame; mf.cascade = cascade; mf.controls = bar; mf.close = close;
        frames.add(mf); openAudio();
        addFrameChrome(mf, false);   // drag-move (anywhere) + resize grip (✕ already present)
        frame.hoverProperty().addListener((o, was, hov) -> { if (fullscreenFrame != mf) setControlsVisible(mf, hov); });
        installFrameGlobalFs();

        Circle p = new Circle(5, Color.web(BRIGHT)); p.setEffect(glow(14, 0.9));
        p.setLayoutX(emitX); p.setLayoutY(emitY); fxLayer.getChildren().add(p);
        Timeline travel = new Timeline(new KeyFrame(Duration.millis(480),
            new KeyValue(p.layoutXProperty(), frameCX, Interpolator.EASE_BOTH),
            new KeyValue(p.layoutYProperty(), frameCY, Interpolator.EASE_BOTH)));
        travel.setOnFinished(ev -> {
            fxLayer.getChildren().remove(p);
            Timeline expand = new Timeline(new KeyFrame(Duration.millis(440),
                new KeyValue(frame.translateXProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.translateYProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            expand.play();
        });
        travel.play();
    }

    /** Open a generated HTML link-safety report in a WebView frame (portrait, scrollable). Like the YouTube
     *  frame but SILENT (no audio -> never touches the mic ref-count) and loaded from a local file. */
    private void revealReport(String path){ revealReport(path, null, null); }
    private void revealReport(String path, String url){ revealReport(path, url, null); }
    private void revealReport(String path, String url, String bundleDir){
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        if (W <= 0 || H <= 0) { addMsg("VYOM", "Can't open the report frame right now."); return; }
        enforceCaps(true);   // total cap + limit simultaneous WebViews (memory-heavy)
        boolean first = frames.isEmpty();

        WebView web = new WebView();
        MediaFrame mf = new MediaFrame("report"); mf.web = web; mf.silent = true;
        WebEngine eng = web.getEngine();
        String fileUrl = path.startsWith("file:") ? path : ("file://" + path);
        eng.load(fileUrl);

        mf.ar = 0.95;   // near-square: wide enough for the 3-column dashboard, tall enough to fit it
        double[] g = imageStage(mf.ar);
        double cw = g[0], ch = g[1], frameCX = g[2], frameCY = g[3], pad = g[4];
        double fw = cw + 2 * pad, fh = ch + 2 * pad;
        if (fw < 220 || ch < 120) { try { eng.load("about:blank"); } catch (Exception e){} addMsg("VYOM", "Window's too small to show the report."); return; }
        web.setPrefSize(cw, ch); web.setMaxSize(cw, ch); web.setMinSize(cw, ch);

        double cascade = cascadeFor();
        double scale = 0.60, tx = -W * 0.30;
        double orbR = Math.min(W, H) * 0.34 * scale;
        double[] ec = orbCoreFx(); double emitX = ec[0], emitY = ec[1];
        if (first) animateOrb(tx, scale);

        String btn = glassBtn(AMBER);
        Button full  = new Button("⛶");         full.setStyle(btn);  full.setOnAction(e -> toggleFullscreen(mf));
        Button openb = new Button("⧉ browser"); openb.setStyle(btn); openb.setOnAction(e -> openBrowser(fileUrl));
        HBox row = new HBox(8, full, openb); row.setAlignment(Pos.CENTER_LEFT);
        if (url != null && !url.isBlank()) {   // sandbox: view the LIVE page safely (scripts off, forms inert, isolated)
            Button sbx = new Button("🛡 sandbox"); sbx.setStyle(btn);
            sbx.setOnAction(e -> revealSandbox(url));
            row.getChildren().add(sbx);
        }
        if (bundleDir != null && !bundleDir.isBlank()) {   // open the filing-ready evidence folder in Finder
            Button rep = new Button("📋 evidence"); rep.setStyle(btn);
            rep.setOnAction(e -> {
                try { new ProcessBuilder("open", bundleDir).start(); } catch (Exception ex) {}
                java.io.File parent = new java.io.File(bundleDir).getParentFile();
                String log = parent != null ? new java.io.File(parent, "index.txt").getPath() : "";
                addMsg("VYOM", "Evidence saved (re-checking the same link updates this folder):\n" + bundleDir
                    + "\n• complaint.txt — pre-filled for cybercrime.gov.in / 1930"
                    + (log.isEmpty() ? "" : "\n• full link log (table): " + log));
            });
            row.getChildren().add(rep);
        }
        VBox bar = new VBox(row);
        bar.setPadding(new Insets(6, 30, 8, 12));
        bar.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(20,12,6,0.55) 0%, rgba(4,2,1,0.75) 100%);"
                   + "-fx-background-radius:0 0 12 12;");
        bar.setOnMousePressed(e -> e.consume()); bar.setOnMouseClicked(e -> e.consume());
        BorderPane overlay = new BorderPane(); overlay.setPickOnBounds(false); overlay.setBottom(bar);

        Button close = new Button("✕"); close.setStyle(btn);
        close.setOnAction(e -> closeFrame(mf)); close.setOnMouseClicked(e -> e.consume());

        StackPane frame = new StackPane(web, overlay, close);
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(6, 6, 0, 0));
        frame.setPadding(new Insets(pad));
        frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
        frame.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(30,18,10,0.88) 0%, rgba(10,6,3,0.85) 55%, rgba(4,2,1,0.92) 100%);"
                     + "-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        // NO blur Effect on a media/WebView frame: a DropShadow re-rasterises the whole live
        // content every repaint (major lag). The amber border gives definition instead.
        double lx = frameCX - fw / 2 - cascade, ly = frameCY - fh / 2 + cascade;
        frame.setLayoutX(lx); frame.setLayoutY(ly);
        frame.setOpacity(0); frame.setScaleX(0.02); frame.setScaleY(0.02);
        frame.setTranslateX(emitX - (lx + fw / 2)); frame.setTranslateY(emitY - (ly + fh / 2));
        frame.setOnMouseClicked(e -> { if (e.getClickCount() == 2 && !mf.dragging) toggleFullscreen(mf); });
        frame.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> frame.toFront());
        fxLayer.getChildren().add(frame);
        mf.node = frame; mf.cascade = cascade; mf.controls = bar; mf.close = close;
        frames.add(mf);   // NOTE: no openAudio() - a report is silent, must not pause the mic
        addFrameChrome(mf, false);
        frame.hoverProperty().addListener((o, was, hov) -> { if (fullscreenFrame != mf) setControlsVisible(mf, hov); });
        installFrameGlobalFs();

        Circle p = new Circle(5, Color.web(BRIGHT)); p.setEffect(glow(14, 0.9));
        p.setLayoutX(emitX); p.setLayoutY(emitY); fxLayer.getChildren().add(p);
        Timeline travel = new Timeline(new KeyFrame(Duration.millis(480),
            new KeyValue(p.layoutXProperty(), frameCX, Interpolator.EASE_BOTH),
            new KeyValue(p.layoutYProperty(), frameCY, Interpolator.EASE_BOTH)));
        travel.setOnFinished(ev -> {
            fxLayer.getChildren().remove(p);
            Timeline expand = new Timeline(new KeyFrame(Duration.millis(440),
                new KeyValue(frame.translateXProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.translateYProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            expand.play();
        });
        travel.play();
    }

    /** SANDBOX: view a suspicious LIVE page safely in an isolated WebView frame. JavaScript is DISABLED
     *  (no scripts, no redirects, no exploits, no credential-harvesting behaviour), navigation away from the
     *  analysed page is blocked, the context menu is off, and a red warning banner sits on top. It still makes
     *  ONE network request to the site (to fetch the page), which is expected for viewing it. Never a browser. */
    private void revealSandbox(String url){
        if (url == null || url.isBlank()) return;
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        if (W <= 0 || H <= 0) { addMsg("VYOM", "Can't open the sandbox right now."); return; }
        final String RED = "#ff5a52";
        enforceCaps(true);
        boolean first = frames.isEmpty();

        WebView web = new WebView();
        MediaFrame mf = new MediaFrame("sandbox"); mf.web = web; mf.silent = true;
        WebEngine eng = web.getEngine();
        eng.setJavaScriptEnabled(false);           // vault lock #1: scripts can NEVER run
        web.setContextMenuEnabled(false);          // vault lock #2: no right-click "open in..."
        eng.setCreatePopupHandler(pf -> null);     // vault lock #3: block ALL popups / new windows
        eng.setUserAgent("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 "
                       + "(KHTML, like Gecko) Version/17.0 Safari/605.1.15");
        final String startUrl = url;
        final String[] safeHtml = { null };        // the sanitised, rendered-only copy
        final boolean[] reverting = { false };     // re-entrancy guard so a revert can't loop
        final long[] lastNote = { 0 };             // rate-limit the chat note (never flood the FX thread)
        // vault lock #4 (backstop): the page is already made inert (forms->divs, no link targets), so it
        // should never navigate. If somehow a real location does appear, cancel it and re-render the safe copy.
        eng.locationProperty().addListener((o, oldL, newL) -> {
            if (reverting[0]) return;
            if (newL != null && !newL.isBlank() && !newL.startsWith("about:")) {
                reverting[0] = true;
                Platform.runLater(() -> {
                    try { eng.getLoadWorker().cancel(); } catch (Exception ex) {}
                    if (safeHtml[0] != null) eng.loadContent(safeHtml[0]);
                    reverting[0] = false;
                    long now = System.currentTimeMillis();
                    if (now - lastNote[0] > 3000) { lastNote[0] = now; addMsg("VYOM", "Vault is view-only — navigation blocked."); }
                });
            }
        });
        eng.loadContent("<html><body style='background:#0c0404;color:#ff9a92;margin:0;height:100vh;"
            + "display:flex;align-items:center;justify-content:center;font:14px -apple-system,monospace'>"
            + "🛡 fetching the page into the vault…</body></html>");
        // build a fully self-contained snapshot OFF the FX thread (all assets inlined -> zero live network),
        // then run it through the sanitiser (belt) and render. The viewer never touches the network.
        new Thread(() -> {
            String rendered = renderSandboxHtml(startUrl);          // self-contained, script-free HTML
            String safe = SandboxSanitizer.sanitize(rendered, startUrl);
            Platform.runLater(() -> { safeHtml[0] = safe; eng.loadContent(safe); });
        }, "vyom-sandbox-fetch").start();

        mf.ar = 0.9;
        double[] g = imageStage(mf.ar);
        double cw = g[0], ch = g[1], frameCX = g[2], frameCY = g[3], pad = g[4];
        double fw = cw + 2 * pad, fh = ch + 2 * pad;
        if (fw < 220 || ch < 120) { try { eng.load("about:blank"); } catch (Exception e){} addMsg("VYOM", "Window's too small for the sandbox."); return; }
        web.setPrefSize(cw, ch); web.setMaxSize(cw, ch); web.setMinSize(cw, ch);

        double cascade = cascadeFor();
        double scale = 0.60, tx = -W * 0.30;
        double orbR = Math.min(W, H) * 0.34 * scale;
        double[] ec = orbCoreFx(); double emitX = ec[0], emitY = ec[1];
        if (first) animateOrb(tx, scale);

        // top warning banner
        Label warn = new Label("⚠  SANDBOX  ·  JavaScript disabled  ·  DO NOT enter any data");
        warn.setStyle("-fx-font-family:"+MONO+";-fx-font-size:11px;-fx-font-weight:bold;-fx-text-fill:#fff;"
                    + "-fx-background-color:"+RED+";-fx-padding:5 10;-fx-background-radius:12 12 0 0;");
        warn.setMaxWidth(Double.MAX_VALUE); warn.setAlignment(Pos.CENTER);
        warn.setOnMousePressed(e -> e.consume());

        String btn = glassBtn(RED);
        Button full  = new Button("⛶");        full.setStyle(btn); full.setOnAction(e -> toggleFullscreen(mf));
        Button reload= new Button("↻");        reload.setStyle(btn); reload.setOnAction(e -> { if (safeHtml[0] != null) eng.loadContent(safeHtml[0]); });
        HBox brow = new HBox(8, full, reload); brow.setAlignment(Pos.CENTER_LEFT);
        VBox bar = new VBox(brow);
        bar.setPadding(new Insets(6, 30, 8, 12));
        bar.setStyle("-fx-background-color: linear-gradient(to bottom, rgba(20,12,6,0.55) 0%, rgba(4,2,1,0.75) 100%);"
                   + "-fx-background-radius:0 0 12 12;");
        bar.setOnMousePressed(e -> e.consume()); bar.setOnMouseClicked(e -> e.consume());
        BorderPane overlay = new BorderPane(); overlay.setPickOnBounds(false);
        overlay.setTop(warn); overlay.setBottom(bar);

        Button close = new Button("✕"); close.setStyle(btn);
        close.setOnAction(e -> closeFrame(mf)); close.setOnMouseClicked(e -> e.consume());

        StackPane frame = new StackPane(web, overlay, close);
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(6, 6, 0, 0));
        frame.setPadding(new Insets(pad));
        frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
        frame.setStyle("-fx-background-color:rgba(12,4,4,0.9);-fx-background-radius:14;"
                     + "-fx-border-color:"+RED+";-fx-border-width:1.5;-fx-border-radius:14;");
        // NO blur Effect on the WebView frame (perf): the red border defines it instead.
        double lx = frameCX - fw / 2 - cascade, ly = frameCY - fh / 2 + cascade;
        frame.setLayoutX(lx); frame.setLayoutY(ly);
        frame.setOpacity(0); frame.setScaleX(0.02); frame.setScaleY(0.02);
        frame.setTranslateX(emitX - (lx + fw / 2)); frame.setTranslateY(emitY - (ly + fh / 2));
        frame.setOnMouseClicked(e -> { if (e.getClickCount() == 2 && !mf.dragging) toggleFullscreen(mf); });
        frame.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> frame.toFront());
        fxLayer.getChildren().add(frame);
        mf.node = frame; mf.cascade = cascade; mf.controls = bar; mf.close = close;
        frames.add(mf);
        addFrameChrome(mf, false);
        frame.hoverProperty().addListener((o, was, hov) -> { if (fullscreenFrame != mf) setControlsVisible(mf, hov); });
        installFrameGlobalFs();
        addMsg("VYOM", "Opening the page in a sandbox (scripts off). Look only — don't type anything into it.");

        Circle p = new Circle(5, Color.web(RED)); p.setEffect(glow(14, 0.9));
        p.setLayoutX(emitX); p.setLayoutY(emitY); fxLayer.getChildren().add(p);
        Timeline travel = new Timeline(new KeyFrame(Duration.millis(480),
            new KeyValue(p.layoutXProperty(), frameCX, Interpolator.EASE_BOTH),
            new KeyValue(p.layoutYProperty(), frameCY, Interpolator.EASE_BOTH)));
        travel.setOnFinished(ev -> {
            fxLayer.getChildren().remove(p);
            Timeline expand = new Timeline(new KeyFrame(Duration.millis(440),
                new KeyValue(frame.translateXProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.translateYProperty(), 0, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            expand.play();
        });
        travel.play();
    }

    /** Build a fully self-contained snapshot of a page via scripts/sandbox_render.py: it fetches the page AND
     *  all its assets through curl (http/https only, no cookies, empty referrer, capped) and inlines them as
     *  data: URIs, stripping all active content. The result renders with ZERO further network in the viewer.
     *  Fail-closed: on any error it returns a safe local error page, never the live URL. */
    private String renderSandboxHtml(String url){
        if (!SandboxSanitizer.allowedUrl(url))
            return "<html><body style='color:#ff9a92;font:14px monospace;padding:20px'>"
                 + "Only http/https links can be sandboxed (blocked: " + esc(url) + ").</body></html>";
        String home = System.getProperty("user.home");
        java.io.File script = new java.io.File(home, "ALPHAP/ultron/scripts/sandbox_render.py");
        if (!script.exists())
            return "<html><body style='color:#ff9a92;font:14px monospace;padding:20px'>"
                 + "sandbox_render.py not found.</body></html>";
        String py = "python3";
        for (String cand : new String[]{"/opt/homebrew/bin/python3", "/usr/local/bin/python3", "/usr/bin/python3"})
            if (new java.io.File(cand).canExecute()) { py = cand; break; }
        try {
            Process p = new ProcessBuilder(py, script.getPath(), url).redirectErrorStream(false).start();
            // Drain stdout on a daemon thread and enforce the 45 s bound BEFORE reading it. Reading
            // stdout-to-completion first (as before) would block past the timeout if the render hung, and
            // could deadlock if the child filled its stderr pipe (~64 KB) before closing stdout. stderr is
            // drained-and-discarded so it can't wedge us — we only want the inlined HTML on stdout.
            final StringBuilder outBuf = new StringBuilder();
            final java.io.InputStream stdout = p.getInputStream();
            Thread drain = new Thread(() -> {
                try { outBuf.append(new String(stdout.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)); }
                catch (Exception ignored) {}
            }, "vyom-sandbox-stdout");
            drain.setDaemon(true); drain.start();
            Thread errDrain = new Thread(() -> {
                try (java.io.InputStream es = p.getErrorStream()) { es.readAllBytes(); } catch (Exception ignored) {}
            }, "vyom-sandbox-stderr");
            errDrain.setDaemon(true); errDrain.start();
            if (!p.waitFor(45, java.util.concurrent.TimeUnit.SECONDS)) { p.destroyForcibly();
                return "<html><body style='color:#ff9a92;font:14px monospace;padding:20px'>"
                     + "Sandbox render timed out.</body></html>"; }
            drain.join(1000);
            String out = outBuf.toString();
            if (out.isBlank())
                return "<html><body style='color:#ff9a92;font:14px monospace;padding:20px'>"
                     + "Could not build a safe snapshot of the page.</body></html>";
            return out;
        } catch (Exception e) {
            return "<html><body style='color:#ff9a92;font:14px monospace;padding:20px'>"
                 + "Sandbox error: " + esc(e.getMessage()) + "</body></html>";
        }
    }

    private static String esc(String s){ return s==null?"":s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;"); }

    /** Open a URL in the Chromium subsystem. On macOS a heavyweight CEF browser renders BLANK inside JavaFX's
     *  SwingNode, so instead we host it in a real, borderless native window styled like a Vyom frame and pinned
     *  over the orb (see {@link #buildNativeWebWindow}). First ever use triggers the ~150MB engine download,
     *  streamed as a small toast + chat line - the HUD stays responsive throughout. */
    private void revealWeb(String url){
        if (url == null || url.isBlank()) return;
        if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("file:")) {
            // Bare name with no dot ("github", "youtube") -> "https://github" never resolves and the window
            // loads blank. Give it a .com so opening a site BY NAME actually loads, matching the case where the
            // model already supplied a full domain. localhost keeps working as-is.
            String bare = url.strip();
            if (!bare.contains(".") && !bare.contains("/") && !bare.contains(":") && !bare.equalsIgnoreCase("localhost"))
                bare = bare + ".com";
            url = "https://" + bare;
        }
        final String target = url;
        String h; try { h = new java.net.URI(target).getHost(); } catch (Exception e) { h = target; }
        if (h == null) h = target;
        final String host = h;

        // Where is the Vyom window on screen? Center the browser over it (fallback if we can't read it).
        final double[] stageBox = { 120, 120, 1440, 900 };   // x, y, w, h
        try {
            javafx.stage.Window w = (fxLayer != null && fxLayer.getScene() != null) ? fxLayer.getScene().getWindow() : null;
            if (w != null && w.getWidth() > 0) { stageBox[0]=w.getX(); stageBox[1]=w.getY(); stageBox[2]=w.getWidth(); stageBox[3]=w.getHeight(); }
        } catch (Exception ignored) {}

        // A small FX toast so the first-run 150MB download isn't silent; removed once the native window opens.
        final Label toast = mono("🌐  launching Chromium…", 12, INK);
        final StackPane toastBox = new StackPane(toast);
        toastBox.setStyle("-fx-background-color:rgba(10,6,3,0.94);-fx-background-radius:12;-fx-border-color:"+AMBER
                        + ";-fx-border-width:1.2;-fx-border-radius:12;-fx-padding:14 20;");
        if (fxLayer != null && fxLayer.getWidth() > 0) {
            toastBox.setLayoutX((fxLayer.getWidth() - 260) / 2);
            toastBox.setLayoutY(fxLayer.getHeight() - 130);
            fxLayer.getChildren().add(toastBox);
        }
        final Runnable dropToast = () -> { if (fxLayer != null) fxLayer.getChildren().remove(toastBox); };

        Chromium.get().onProgress(s -> Platform.runLater(() -> toast.setText("🌐  " + s)));
        addMsg("VYOM", "Opening " + host + " in the Chromium engine"
            + (Chromium.get().ready() ? "…" : " — first run downloads the engine (~150MB, one time)…"));

        Chromium.get().ensure(appReady -> {
            try {
                final org.cef.browser.CefBrowser browser = Chromium.get().newBrowser(target);
                final java.awt.Component ui = browser.getUIComponent();
                final boolean isGoldenEye = GoldenEye.isUrl(target);
                javax.swing.SwingUtilities.invokeLater(() -> buildNativeWebWindow(host, browser, ui, stageBox, isGoldenEye));
                Platform.runLater(dropToast);
            } catch (Throwable t) {
                Platform.runLater(() -> { dropToast.run(); addMsg("VYOM", "Couldn't create the browser: " + t.getMessage()); });
            }
        }, err -> Platform.runLater(() -> {
            dropToast.run();
            addMsg("VYOM", "Chromium engine unavailable: " + err.getMessage()
                         + " (the first run needs internet to download it, once).");
        }));
    }

    /** Build the borderless native Chromium window (Swing/AWT), styled like a Vyom frame, hosting the
     *  heavyweight CEF browser component. Draggable by its bar; back/fwd/reload/close live in the bar.
     *  Must run on the Swing EDT (the CEF UI component is an AWT heavyweight). */
    private void buildNativeWebWindow(String host, org.cef.browser.CefBrowser browser, java.awt.Component ui, double[] stageBox, boolean isGoldenEye){
        final java.awt.Color BG     = new java.awt.Color(10, 6, 3);
        final java.awt.Color BARBG  = new java.awt.Color(14, 9, 5);
        final java.awt.Color AMBERC = new java.awt.Color(224, 138, 42);
        final java.awt.Color TXT    = new java.awt.Color(255, 196, 120);
        final java.awt.Color DIMC   = new java.awt.Color(150, 120, 90);

        final int ARC = 26;   // corner radius, to match Vyom's rounded frames
        final javax.swing.JFrame win = new javax.swing.JFrame();
        win.setUndecorated(true);
        win.setTitle("Vyom · " + host);
        win.setBackground(BG);
        // allow real macOS fullscreen (its own Space/desktop) even though the window is undecorated
        try { com.apple.eawt.FullScreenUtilities.setWindowCanFullScreen(win, true); } catch (Throwable ignored) {}

        javax.swing.JPanel content = new javax.swing.JPanel(new java.awt.BorderLayout());
        content.setBackground(BG);
        // Inset everything a few px from the left/right window edges so the heavyweight browser (which setShape
        // can NOT clip) stays strictly INSIDE the amber outline instead of spilling past the rounded corners.
        content.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 5, 0, 5));
        // the amber outline is drawn on a glass pane below (paints on TOP of all chrome, so it's crisp and
        // continuous around every rounded corner - a plain Border sits under the children and gets buried).

        // --- top bar:  🌐 host ............... ● live  ‹  ›  ↻  ✕ ---
        javax.swing.JPanel bar = new javax.swing.JPanel(new java.awt.BorderLayout());
        bar.setBackground(BARBG);
        bar.setBorder(javax.swing.BorderFactory.createEmptyBorder(6, 14, 6, 14));   // right pad keeps ✕ off the rounded corner

        javax.swing.JLabel title = new javax.swing.JLabel("🌐  " + host);
        title.setForeground(TXT);
        title.setFont(new java.awt.Font("Menlo", java.awt.Font.PLAIN, 12));

        javax.swing.JLabel status = new javax.swing.JLabel("● live   ");
        status.setForeground(DIMC);
        status.setFont(new java.awt.Font("Menlo", java.awt.Font.PLAIN, 10));

        javax.swing.JButton back   = barButton("‹", TXT, AMBERC);
        javax.swing.JButton fwd    = barButton("›", TXT, AMBERC);
        javax.swing.JButton reload = barButton("↻", TXT, AMBERC);
        javax.swing.JButton minb   = barButton("—", TXT, AMBERC);   // minimize to its floating chip
        final javax.swing.JButton maxb = barButton("⤢", TXT, AMBERC);   // maximize / restore
        javax.swing.JButton close  = barButton("✕", TXT, AMBERC);
        minb.addActionListener(e -> win.setVisible(false));   // hidden window -> Chromium throttles it; chip restores it

        javax.swing.JPanel right = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 6, 0));
        right.setOpaque(false);
        right.add(status); right.add(back); right.add(fwd); right.add(reload); right.add(minb); right.add(maxb); right.add(close);
        bar.add(title, java.awt.BorderLayout.CENTER);
        bar.add(right, java.awt.BorderLayout.EAST);

        // Footer strip: taller than the corner radius so the two rounded BOTTOM corners fall on this dark chrome,
        // not on the heavyweight browser (a native NSView that setShape can't clip). With the top bar covering the
        // top corners, all four window corners are lightweight chrome -> they round cleanly, and the map sits as a
        // straight-edged rectangle bracketed between them.
        javax.swing.JPanel footer = new javax.swing.JPanel(new java.awt.BorderLayout());
        footer.setBackground(BARBG);
        footer.setPreferredSize(new java.awt.Dimension(10, ARC + 6));
        footer.setBorder(javax.swing.BorderFactory.createEmptyBorder(4, 14, 6, 14));
        javax.swing.JLabel foot = new javax.swing.JLabel(host);
        foot.setForeground(DIMC);
        foot.setFont(new java.awt.Font("Menlo", java.awt.Font.PLAIN, 10));
        javax.swing.JLabel eng = new javax.swing.JLabel("chromium 146 · webgl2");
        eng.setForeground(DIMC);
        eng.setFont(new java.awt.Font("Menlo", java.awt.Font.PLAIN, 10));
        javax.swing.JLabel grip = new javax.swing.JLabel("◢");   // drag to resize the window
        grip.setForeground(AMBERC);
        grip.setFont(new java.awt.Font("Menlo", java.awt.Font.PLAIN, 13));
        grip.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.SE_RESIZE_CURSOR));
        grip.setToolTipText("drag to resize");
        javax.swing.JPanel fe = new javax.swing.JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.RIGHT, 10, 0));
        fe.setOpaque(false); fe.add(eng); fe.add(grip);
        footer.add(foot, java.awt.BorderLayout.WEST);
        footer.add(fe,   java.awt.BorderLayout.EAST);

        content.add(bar,    java.awt.BorderLayout.NORTH);
        content.add(ui,     java.awt.BorderLayout.CENTER);
        content.add(footer, java.awt.BorderLayout.SOUTH);
        win.setContentPane(content);

        // size ~ 74% x 84% of the Vyom window (clamped), centered over it
        int fw = (int) Math.min(1200, Math.max(720, stageBox[2] * 0.74));
        int fh = (int) Math.min(840,  Math.max(520, stageBox[3] * 0.84));
        win.setSize(fw, fh);
        int cx = (int) (stageBox[0] + (stageBox[2] - fw) / 2);
        int cy = (int) (stageBox[1] + (stageBox[3] - fh) / 2);
        win.setLocation(Math.max(0, cx), Math.max(0, cy));

        // drag the whole window by its bar (undecorated -> no OS titlebar to grab)
        final java.awt.Point[] off = { null };
        java.awt.event.MouseAdapter drag = new java.awt.event.MouseAdapter() {
            public void mousePressed(java.awt.event.MouseEvent e){ off[0] = e.getPoint(); }
            public void mouseReleased(java.awt.event.MouseEvent e){ off[0] = null; }
            public void mouseDragged(java.awt.event.MouseEvent e){
                if (off[0] == null) return;
                java.awt.Point p = e.getLocationOnScreen();
                win.setLocation(p.x - off[0].x, p.y - off[0].y);
            }
        };
        bar.addMouseListener(drag);   bar.addMouseMotionListener(drag);
        title.addMouseListener(drag); title.addMouseMotionListener(drag);

        final boolean[] maxed = { false };
        final boolean[] resizing = { false };   // true while the grip is being dragged -> skip the per-tick mask rebuild
        final boolean[] fullscreen = { false };  // true while in a native macOS fullscreen Space
        final java.awt.Rectangle[] normal = { null };

        // Same-desktop maximize (fallback if native fullscreen isn't available).
        final Runnable toggleMax = () -> {
            if (!maxed[0]) {
                normal[0] = win.getBounds();
                java.awt.GraphicsConfiguration gc = win.getGraphicsConfiguration();
                java.awt.Rectangle sb = gc.getBounds();
                java.awt.Insets si = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(gc);
                win.setBounds(sb.x + si.left, sb.y + si.top, sb.width - si.left - si.right, sb.height - si.top - si.bottom);
                maxed[0] = true; maxb.setText("⤡");
            } else {
                if (normal[0] != null) win.setBounds(normal[0]);
                maxed[0] = false; maxb.setText("⤢");
            }
        };

        // Primary: real macOS fullscreen — animates the window into its OWN Space/desktop (green-button behavior).
        // The rounded mask must be dropped while fullscreen (a Space is a full rectangle) and restored on exit;
        // a FullScreenListener handles that + the glyph. Falls back to same-desktop maximize if eawt is unavailable.
        final Runnable toggleFull = () -> {
            try { com.apple.eawt.Application.getApplication().requestToggleFullScreen(win); }
            catch (Throwable t) { toggleMax.run(); }
        };
        final java.awt.Rectangle[] fsPrev = { null };   // windowed bounds to restore when leaving fullscreen
        try {
            com.apple.eawt.FullScreenUtilities.addFullScreenListenerTo(win, new com.apple.eawt.FullScreenAdapter(){
                public void windowEnteredFullScreen(com.apple.eawt.event.FullScreenEvent e){
                    fullscreen[0] = true; maxb.setText("⤡");
                    if (fsPrev[0] == null) fsPrev[0] = win.getBounds();        // remember windowed size/pos
                    try { win.setShape(null); } catch (Throwable ignored) {}   // Space = full rectangle, no rounded corners
                    // AWT does NOT auto-resize an undecorated window into the Space -> stretch it to the whole display
                    // ourselves (deferred so it runs after the fullscreen transition settles).
                    javax.swing.SwingUtilities.invokeLater(() -> {
                        try {
                            java.awt.Rectangle full = win.getGraphicsConfiguration().getBounds();
                            win.setBounds(0, 0, full.width, full.height);
                            win.validate();
                        } catch (Throwable ignored) {}
                    });
                }
                public void windowExitedFullScreen(com.apple.eawt.event.FullScreenEvent e){
                    fullscreen[0] = false; maxb.setText("⤢");
                    if (fsPrev[0] != null) { win.setBounds(fsPrev[0]); fsPrev[0] = null; }   // back to windowed size
                    try { win.setShape(new java.awt.geom.RoundRectangle2D.Double(0, 0, win.getWidth(), win.getHeight(), ARC, ARC)); } catch (Throwable ignored) {}
                }
            });
        } catch (Throwable ignored) {}

        maxb.addActionListener(e -> toggleFull.run());
        bar.addMouseListener(new java.awt.event.MouseAdapter(){
            public void mouseClicked(java.awt.event.MouseEvent e){ if (e.getClickCount() == 2) toggleFull.run(); }
        });

        // resize grip (bottom-right): live-resize the real window, but while dragging we set resizing=true so the
        // rootPane listener SKIPS re-clipping the rounded mask every pixel (that Quartz mask rebuild was the jank).
        // The mask is re-applied once on release. Staying in the SAME window keeps the drag's mouse capture intact.
        final java.awt.Point[] rp = { null };
        final java.awt.Dimension[] rs = { null };
        grip.addMouseListener(new java.awt.event.MouseAdapter(){
            public void mousePressed(java.awt.event.MouseEvent e){
                rp[0] = e.getLocationOnScreen(); rs[0] = win.getSize(); resizing[0] = true;
                try { win.setShape(null); } catch (Throwable ignored) {}   // drop the mask -> rectangular during drag (no per-tick clip, no stale clip)
            }
            public void mouseReleased(java.awt.event.MouseEvent e){
                rp[0] = null; resizing[0] = false;
                try { win.setShape(new java.awt.geom.RoundRectangle2D.Double(0, 0, win.getWidth(), win.getHeight(), ARC, ARC)); } catch (Throwable ignored) {}
            }
        });
        grip.addMouseMotionListener(new java.awt.event.MouseMotionAdapter(){
            public void mouseDragged(java.awt.event.MouseEvent e){
                if (rp[0] == null) return;
                java.awt.Point p = e.getLocationOnScreen();
                int nw = Math.max(460, rs[0].width  + (p.x - rp[0].x));
                int nh = Math.max(340, rs[0].height + (p.y - rp[0].y));
                win.setSize(nw, nh);
                if (maxed[0]) { maxed[0] = false; maxb.setText("⤢"); }
            }
        });

        back.addActionListener(e   -> { try { browser.goBack(); }    catch (Exception ex){} });
        fwd.addActionListener(e    -> { try { browser.goForward(); } catch (Exception ex){} });
        reload.addActionListener(e -> { try { browser.reload(); }    catch (Exception ex){} });
        close.addActionListener(e  -> closeWebWindow(browser, win));
        win.addWindowListener(new java.awt.event.WindowAdapter(){
            public void windowClosing(java.awt.event.WindowEvent e){ try { browser.close(true); } catch (Exception ex){} }
        });

        // Amber rounded outline on a click-through glass pane: it paints AFTER (on top of) the bar/footer, so the
        // outline stays crisp and continuous around all four rounded corners. contains()=false lets clicks pass through.
        final int ARC_F = ARC;
        javax.swing.JComponent glass = new javax.swing.JComponent(){
            protected void paintComponent(java.awt.Graphics g){
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(AMBERC);
                g2.setStroke(new java.awt.BasicStroke(1.6f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, ARC_F, ARC_F);
                g2.dispose();
            }
            public boolean contains(int x, int y){ return false; }   // click-through: never intercept mouse
        };
        glass.setOpaque(false);
        win.setGlassPane(glass);
        glass.setVisible(true);

        win.setVisible(true);
        // clip the whole window (incl. the heavyweight browser surface) to rounded corners. Must be done once
        // the native peer exists; re-applied on resize below so the mask always matches the current size.
        java.awt.geom.RoundRectangle2D shape = new java.awt.geom.RoundRectangle2D.Double(0, 0, win.getWidth(), win.getHeight(), ARC, ARC);
        try { win.setShape(shape); } catch (Throwable ignored) {}
        win.getRootPane().addComponentListener(new java.awt.event.ComponentAdapter(){
            public void componentResized(java.awt.event.ComponentEvent e){
                if (resizing[0] || fullscreen[0]) return;   // mid grip-drag OR fullscreen Space: no rounded mask
                try { win.setShape(new java.awt.geom.RoundRectangle2D.Double(0, 0, win.getWidth(), win.getHeight(), ARC, ARC)); } catch (Throwable ignored) {}
            }
        });
        win.toFront();
        ui.requestFocusInWindow();

        // add a switcher chip in the HUD for this window (name + ✕); remove it when the window closes.
        Platform.runLater(() -> addWebChip(host, win, browser));
        if (isGoldenEye) goldenEyeWindows.add(win);
        win.addWindowListener(new java.awt.event.WindowAdapter(){
            public void windowClosed(java.awt.event.WindowEvent e){
                Platform.runLater(() -> removeWebChip(win));
                if (isGoldenEye) {
                    goldenEyeWindows.remove(win);
                    // last Golden Eye window closed -> stop the npm dev server we started.
                    // Run off the AWT event thread so a slow SIGTERM never freezes the UI.
                    if (goldenEyeWindows.isEmpty())
                        new Thread(GoldenEye::shutdown, "GoldenEye-stop").start();
                }
            }
        });
    }

    /** Close a Chromium window gracefully: close the browser now, but dispose the JFrame only after a short delay.
     *  Disposing immediately frees the CefHandler while CEF may still have a queued main-thread callback (setVisibility:),
     *  which then fires on the freed object and SIGABRTs. The delay lets CEF drain first; the dissolve anim hides it. */
    private void closeWebWindow(org.cef.browser.CefBrowser browser, javax.swing.JFrame win){
        javax.swing.SwingUtilities.invokeLater(() -> {
            try { browser.close(true); } catch (Exception ex) {}
            javax.swing.Timer t = new javax.swing.Timer(450, e -> { try { win.dispose(); } catch (Exception ex) {} });
            t.setRepeats(false); t.start();
        });
    }

    /** Hide the whole HUD chrome (status bar, right panels, input, agents) while a browser is focused - only the
     *  orb (a collapsed star) and the window chips remain. This is the biggest GPU release: none of it renders. */
    private void hideHud(){
        if (hudHidden) return; hudHidden = true;
        AGENTS_ACTIVE = false;   // stop the 4 agent render loops outright
        for (Node nd : new Node[]{ hudTop, hudRail, hudBottom, orbColumn, leftTopBlock }){
            if (nd == null) continue;
            javafx.animation.FadeTransition ft = new javafx.animation.FadeTransition(Duration.millis(170), nd);
            ft.setToValue(0);
            ft.setOnFinished(e -> nd.setVisible(false));
            ft.play();
        }
    }

    /** Reveal the HUD when focus returns: pieces fade in top -> bottom, and the AGENTS come LAST as a burst of
     *  particles out of the core (see {@link #agentParticleBirth}). No-op if the HUD isn't hidden. */
    private void revealHud(){
        if (!hudHidden) return; hudHidden = false;
        // SEQUENCE: 1) HUD chrome, then 2) the orb blooms, then 3) the agents.
        // 1) HUD chrome takes EXACTLY 4.0s: three overlapping 1.6s fades staggered 1.2s apart, last done at 4.0s.
        revealNode(hudTop,    0,    1600);   // top first
        revealNode(hudRail,   1200, 1600);   // then the right panels
        revealNode(leftTopBlock, 1200, 1600); // and the left IDLE + backends in phase with the rail
        revealNode(hudBottom, 2400, 1600);   // then the input row -> done at 4.0s
        // 2) then the ORB blooms back from the star over 3.0s (4.0s -> 7.0s)
        javafx.animation.PauseTransition orbP = new javafx.animation.PauseTransition(Duration.millis(4000));
        orbP.setOnFinished(e -> { if (orb != null) orb.setCollapsed(false); });
        orbP.play();
        // 3) then the AGENTS are born from the core (2.7s) - starts once the orb has finished blooming (~7.0s)
        javafx.animation.PauseTransition agP = new javafx.animation.PauseTransition(Duration.millis(7000));
        agP.setOnFinished(e -> agentParticleBirth());
        agP.play();
    }

    private void revealNode(Node n, double delayMs, double durMs){
        if (n == null) return;
        n.setOpacity(0); n.setVisible(true);
        javafx.animation.FadeTransition ft = new javafx.animation.FadeTransition(Duration.millis(durMs), n);
        ft.setDelay(Duration.millis(delayMs)); ft.setFromValue(0); ft.setToValue(1);
        ft.setInterpolator(javafx.animation.Interpolator.EASE_BOTH); ft.play();
    }

    /** Agent birth (Ra.One style): a STREAM of many TINY particles (orb-shell sized) pours out of the core in a
     *  staggered flow, arcing along curved paths, and fills each agent's disc - all four assembling at once. As the
     *  discs fill, the emblems resolve in behind the sparks and the particles fade, so each agent "materialises". */
    private void agentParticleBirth(){
        if (fxLayer == null || orbColumn == null || agentOrbs == null) return;
        double[] core0 = orbCoreFx();
        double coreX = core0[0], coreY = core0[1];
        int G = agentOrbs.length;
        // each agent's centre + the radius of the disc its particles fill (in fxLayer coordinates)
        double[][] tgt = new double[G][2]; double[] arad = new double[G];
        for (int i = 0; i < G; i++){
            javafx.geometry.Bounds b = agentOrbs[i].localToScene(agentOrbs[i].getBoundsInLocal());
            javafx.geometry.Point2D c = fxLayer.sceneToLocal((b.getMinX()+b.getMaxX())/2, (b.getMinY()+b.getMaxY())/2);
            tgt[i][0] = c.getX(); tgt[i][1] = c.getY();
            arad[i] = Math.max(14, b.getWidth() / 2 * 0.42);
        }
        // emblems resolve IN behind the particle cloud as it fills (within the 2.7s birth)
        AGENTS_ACTIVE = true;
        orbColumn.setOpacity(0); orbColumn.setVisible(true);
        javafx.animation.FadeTransition af = new javafx.animation.FadeTransition(Duration.millis(950), orbColumn);
        af.setDelay(Duration.millis(1500)); af.setFromValue(0); af.setToValue(1);
        af.setInterpolator(javafx.animation.Interpolator.EASE_BOTH); af.play();

        double orbR = Math.min(fxLayer.getWidth(), fxLayer.getHeight()) * 0.306;   // the orb's outer shell radius
        final int PER = 52, TOTAL = G * PER;   // ~208 tiny particles, 4 equal sections
        final javafx.scene.shape.Circle[] ps = new javafx.scene.shape.Circle[TOTAL];
        final double[] sx = new double[TOTAL], sy = new double[TOTAL];    // START points: on the orb's outer shell
        final double[] tx = new double[TOTAL], ty = new double[TOTAL], delay = new double[TOTAL], arc = new double[TOTAL];
        for (int i = 0; i < TOTAL; i++){
            int grp = i / PER;
            // orb-shell sized: diameter ~0.6-2.4px -> radius ~0.3-1.2px
            javafx.scene.shape.Circle c = new javafx.scene.shape.Circle(0.3 + Math.random() * 0.9,
                Color.web(i % 3 == 0 ? BRIGHT : AMBER, 0.9));
            c.setMouseTransparent(true); c.setManaged(false);
            // emerge from a point on the orb's outermost particle layer (left-facing hemisphere, toward the agents)
            double sang = Math.PI / 2 + Math.random() * Math.PI, srad = orbR * (0.90 + Math.random() * 0.16);
            sx[i] = coreX + Math.cos(sang) * srad;
            sy[i] = coreY + Math.sin(sang) * srad;
            c.setLayoutX(sx[i]); c.setLayoutY(sy[i]); c.setOpacity(0);
            // uniform target inside the agent's disc (sqrt for even fill)
            double rr = arad[grp] * Math.sqrt(Math.random()), a = Math.random() * Math.PI * 2;
            tx[i] = tgt[grp][0] + Math.cos(a) * rr;
            ty[i] = tgt[grp][1] + Math.sin(a) * rr;
            delay[i] = Math.random() * 1.0;                                  // staggered emission -> a flowing stream
            arc[i]   = (Math.random() - 0.5) * 2 * (55 + Math.random() * 85); // curved path, random side/magnitude
            fxLayer.getChildren().add(c); ps[i] = c;
        }
        final long t0 = System.nanoTime(); final double DUR = 2.7, ARRIVE = 2.1;   // stream in by 2.1s, gone by 2.7s
        new javafx.animation.AnimationTimer(){
            public void handle(long now){
                double t = (now - t0) / 1e9;
                for (int i = 0; i < TOTAL; i++){
                    javafx.scene.shape.Circle c = ps[i];
                    double q = Math.max(0, Math.min(1, (t - delay[i]) / (ARRIVE - delay[i])));
                    double e = q * q * (3 - 2 * q);                          // smooth flight
                    double dx = tx[i] - sx[i], dy = ty[i] - sy[i], len = Math.hypot(dx, dy);
                    double px = len < 1 ? 0 : -dy / len, py = len < 1 ? 0 : dx / len;
                    double off = arc[i] * Math.sin(Math.PI * e);            // arc peaks mid-flight -> flowing curve
                    c.setLayoutX(sx[i] + dx * e + px * off);
                    c.setLayoutY(sy[i] + dy * e + py * off);
                    double op = Math.min(1, (t - delay[i]) / 0.25);         // fade in after its own delay
                    if (t > DUR - 0.6) op *= Math.max(0, (DUR - t) / 0.6);  // fade out as the emblem takes over
                    c.setOpacity(Math.max(0, op) * 0.9);
                }
                if (t >= DUR){ stop(); for (javafx.scene.shape.Circle c : ps) fxLayer.getChildren().remove(c); }
            }
        }.start();
    }

    /** Add a floating switcher chip for an open Chromium window: host label + ✕. The chip ORBITS and bobs around
     *  the orb (see {@link #startWebChipAnimator}). Click the chip to raise that window; click ✕ to close it.
     *  Runs on the FX thread; native-window ops are marshalled back to the Swing EDT. */
    private void addWebChip(String host, javax.swing.JFrame win, org.cef.browser.CefBrowser browser){
        if (fxLayer == null || webChips.containsKey(win)) return;
        String shortHost = host.length() > 22 ? host.substring(0, 21) + "…" : host;
        Label name = mono("🌐 " + shortHost, 13, INK);
        Label x = mono("✕", 13, DIM);
        x.setStyle(x.getStyle() + "-fx-cursor:hand;-fx-padding:0 2 0 6;");
        HBox chip = new HBox(4, name, x);
        chip.setAlignment(Pos.CENTER_LEFT);
        chip.setPadding(new Insets(6, 12, 6, 14));
        // NO Effect here: these chips are animated every frame, and a DropShadow/glow forces JavaFX to
        // re-rasterise the node to an offscreen texture per frame -> hammers Metal alongside Chromium and
        // crashes QuantumRenderer. The amber border + dark fill below already read as floating motes.
        String base = "-fx-background-color:rgba(14,9,5,0.94);-fx-background-radius:14;-fx-border-width:1.2;-fx-border-radius:14;-fx-cursor:hand;";
        chip.setStyle(base + "-fx-border-color:" + DIM + ";");
        chip.setOnMouseEntered(e -> chip.setStyle(base + "-fx-border-color:" + BRIGHT + ";"));
        chip.setOnMouseExited(e  -> chip.setStyle(base + "-fx-border-color:" + DIM + ";"));
        // DRAG to reposition (drops stay put); a plain CLICK (no drag) raises the native window to the front.
        final double[] dOff = new double[2];
        final boolean[] moved = { false };
        chip.setOnMousePressed(e -> {
            javafx.geometry.Point2D p = fxLayer.sceneToLocal(e.getSceneX(), e.getSceneY());
            dOff[0] = p.getX() - chip.getLayoutX(); dOff[1] = p.getY() - chip.getLayoutY();
            moved[0] = false; e.consume();
        });
        chip.setOnMouseDragged(e -> {
            moved[0] = true;
            chip.getProperties().put("dragging", Boolean.TRUE);   // animator leaves it alone while dragging
            javafx.geometry.Point2D p = fxLayer.sceneToLocal(e.getSceneX(), e.getSceneY());
            chip.setLayoutX(p.getX() - dOff[0]); chip.setLayoutY(p.getY() - dOff[1]);
            e.consume();
        });
        chip.setOnMouseReleased(e -> {
            chip.getProperties().put("dragging", Boolean.FALSE);
            double centerX = chip.getLayoutX() + chip.getLayoutBounds().getWidth() / 2;
            double coreX = orbCoreFx()[0];
            double orbR  = Math.min(fxLayer.getWidth(), fxLayer.getHeight()) * 0.306;
            if (moved[0] && centerX > coreX + orbR * 0.55) {
                // DROPPED ON THE ORB'S RIGHT -> close this window: string snaps back to the core, icon bursts into
                // particles and vanishes (removeWebChip -> dissolveWebChip does exactly that), and the browser closes.
                closeWebWindow(browser, win);
                removeWebChip(win);
            } else if (moved[0]) {   // a drag elsewhere -> remember where you dropped it (the animator floats it there)
                chip.getProperties().put("placed", Boolean.TRUE);
                chip.getProperties().put("px", centerX);
                chip.getProperties().put("py", chip.getLayoutY() + chip.getLayoutBounds().getHeight() / 2);
            } else {                 // a plain click -> raise the window
                javax.swing.SwingUtilities.invokeLater(() -> {
                    win.setVisible(true); win.setExtendedState(javax.swing.JFrame.NORMAL); win.toFront(); win.requestFocus();
                });
            }
            e.consume();
        });
        // ✕ -> close that window (consume press+click so it doesn't drag or raise the chip)
        x.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_PRESSED, javafx.scene.input.MouseEvent::consume);
        x.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED, e -> {
            e.consume();
            javax.swing.SwingUtilities.invokeLater(() -> { try { browser.close(true); } catch (Exception ex){} win.dispose(); });
            removeWebChip(win);
        });
        chip.setLayoutX(fxLayer.getWidth() / 2);   // seed at the core; the animator flies it out from here
        chip.setLayoutY(fxLayer.getHeight() / 2);
        chip.getProperties().put("born", System.nanoTime());   // birth clock -> the open animation reads this
        chip.setOpacity(0); chip.setScaleX(0.25); chip.setScaleY(0.25);
        // electric tether from the orb core to this chip (plain jittering stroke - NO glow effect, that crashes Metal)
        javafx.scene.shape.Polyline tether = new javafx.scene.shape.Polyline();
        tether.setStroke(Color.web(AMBER, 0.32));   // faint - a whisper of a thread, not a bright cable
        tether.setStrokeWidth(1.1);
        tether.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        tether.setMouseTransparent(true);
        tether.setManaged(false);
        webTethers.put(win, tether);
        fxLayer.getChildren().add(0, tether);   // index 0 -> behind all chips
        // close-zone lightning: fractal bolts branching off the string. Two layers for the real "hot" look -
        // a wide faint fire-coloured GLOW under a thin white-hot CORE (exactly how the orb draws its bolts).
        javafx.scene.shape.Path boltGlow = new javafx.scene.shape.Path();
        boltGlow.setStroke(Color.color(1.0, 0.52, 0.14, 0.30)); boltGlow.setStrokeWidth(5.5);
        boltGlow.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        boltGlow.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        boltGlow.setMouseTransparent(true); boltGlow.setManaged(false);
        javafx.scene.shape.Path boltCore = new javafx.scene.shape.Path();
        boltCore.setStroke(Color.color(1, 1, 0.95, 0.95)); boltCore.setStrokeWidth(1.5);
        boltCore.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        boltCore.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        boltCore.setMouseTransparent(true); boltCore.setManaged(false);
        webBoltGlow.put(win, boltGlow); webBoltCore.put(win, boltCore);
        fxLayer.getChildren().add(0, boltCore);   // core just above glow
        fxLayer.getChildren().add(0, boltGlow);   // glow furthest back
        webChips.put(win, chip);
        fxLayer.getChildren().add(chip);
        WEB_ACTIVE = true;   // browsing -> orb/agents drop to a calmer framerate to free the GPU
        startWebChipAnimator();

        // Soft cap for smoothness: keep at most WEB_VISIBLE_CAP windows on screen at once. Opening more MINIMIZES
        // the oldest still-visible ones (not closed) - they stay alive, Chromium throttles their hidden rendering,
        // and their chip restores them on click. Order preserved by the LinkedHashMap (open order).
        final int WEB_VISIBLE_CAP = 3;
        java.util.List<javax.swing.JFrame> order = new java.util.ArrayList<>(webChips.keySet());
        javax.swing.SwingUtilities.invokeLater(() -> {
            java.util.List<javax.swing.JFrame> visible = new java.util.ArrayList<>();
            for (javax.swing.JFrame f : order) if (f.isDisplayable() && f.isVisible()) visible.add(f);
            for (int k = 0; k < visible.size() - WEB_VISIBLE_CAP; k++) visible.get(k).setVisible(false);   // hide oldest
        });
    }

    /** Remove a window's floating chip (idempotent; stops the orbit animator when the last window closes). FX thread. */
    private void removeWebChip(javax.swing.JFrame win){
        Node chip = webChips.remove(win);
        javafx.scene.shape.Path bg = webBoltGlow.remove(win), bcp = webBoltCore.remove(win);
        if (fxLayer != null) { if (bg != null) fxLayer.getChildren().remove(bg); if (bcp != null) fxLayer.getChildren().remove(bcp); }
        javafx.scene.shape.Polyline tether = webTethers.remove(win);   // pull both out of the maps so the main
        WEB_ACTIVE = !webChips.isEmpty();   // last window gone -> orb/agents back to full framerate
        if (webChips.isEmpty()) {
            boolean wasHidden = hudHidden;
            revealHud();   // if the HUD was hidden, this blooms the orb after the HUD (delayed)
            if (orb != null && !wasHidden) orb.setCollapsed(false);   // not hidden -> orb wasn't collapsed anyway
            if (webChipAnimator != null) { webChipAnimator.stop(); webChipAnimator = null; }
        }
        if (chip != null) dissolveWebChip(chip, tether);               // play the detach-and-scatter close animation
        else if (tether != null && fxLayer != null) fxLayer.getChildren().remove(tether);
    }

    /** Close animation: the electric string DETACHES from the chip and retracts into the orb core, while the chip
     *  itself bursts into a puff of particles that fly out and fade. Self-contained: removes every node when done. */
    private void dissolveWebChip(Node chip, javafx.scene.shape.Polyline tether){
        if (fxLayer == null) return;
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        double[] core = orbCoreFx();
        final double coreX = core[0], coreY = core[1];
        final double cxC = chip.getLayoutX() + chip.getLayoutBounds().getWidth() / 2;
        final double cyC = chip.getLayoutY() + chip.getLayoutBounds().getHeight() / 2;
        chip.setVisible(false);   // the chip "becomes" the particles below

        final int P = 34;
        final javafx.scene.shape.Circle[] parts = new javafx.scene.shape.Circle[P];
        final double[] vx = new double[P], vy = new double[P];
        for (int i = 0; i < P; i++){
            javafx.scene.shape.Circle c = new javafx.scene.shape.Circle(0.5 + Math.random() * 1.4,   // small, shell-sized
                Color.web(i % 3 == 0 ? BRIGHT : AMBER, 0.9));
            c.setMouseTransparent(true); c.setManaged(false);
            c.setLayoutX(cxC); c.setLayoutY(cyC);
            double ang = Math.random() * 2 * Math.PI, sp = 45 + Math.random() * 135;
            vx[i] = Math.cos(ang) * sp; vy[i] = Math.sin(ang) * sp;
            fxLayer.getChildren().add(c); parts[i] = c;
        }

        final long t0 = System.nanoTime();
        final double DUR = 0.55;   // seconds
        javafx.animation.AnimationTimer anim = new javafx.animation.AnimationTimer(){
            long last = t0;
            public void handle(long now){
                double t = (now - t0) / 1e9, dt = (now - last) / 1e9; last = now;
                double k = Math.max(0, 1 - t / DUR);   // 1 -> 0: how much of the string is left
                // retract the tether: its far (chip) end pulls back toward the core as k shrinks
                if (tether != null){
                    double dx = cxC - coreX, dy = cyC - coreY, len = Math.hypot(dx, dy);
                    double px = len < 1 ? 0 : -dy / len, py = len < 1 ? 0 : dx / len;
                    int SEG = 7; Double[] pts = new Double[(SEG + 1) * 2];
                    for (int j = 0; j <= SEG; j++){
                        double f = (double) j / SEG * k;
                        double env = Math.sin(Math.PI * ((double) j / SEG));
                        double off = 9 * env * Math.sin(t * 10 + j) * k;
                        pts[j * 2] = coreX + dx * f + px * off; pts[j * 2 + 1] = coreY + dy * f + py * off;
                    }
                    tether.getPoints().setAll(pts);
                }
                // fly + fade the particles
                for (int i = 0; i < P; i++){
                    javafx.scene.shape.Circle c = parts[i];
                    c.setLayoutX(c.getLayoutX() + vx[i] * dt);
                    c.setLayoutY(c.getLayoutY() + vy[i] * dt + 55 * dt * t);   // a little gravity
                    vx[i] *= 0.95; vy[i] *= 0.95;
                    c.setOpacity(k);
                    c.setRadius(Math.max(0.2, c.getRadius() * 0.98));
                }
                if (t >= DUR){
                    stop();
                    for (javafx.scene.shape.Circle c : parts) fxLayer.getChildren().remove(c);
                    fxLayer.getChildren().remove(chip);
                    if (tether != null) fxLayer.getChildren().remove(tether);
                }
            }
        };
        anim.start();
    }

    /** Drive the floating chips: each holds a FIXED anchor on the orb's LEFT arc (95°-265°, measured with 90°=top)
     *  and just bobs/sways gently in place - like a moored boat rocking in wavy water. Confined to the left because
     *  top/bottom/right are cramped, and hard-clamped so a chip may float over the orb but never covers the agent
     *  rail. No orbiting. Runs only while chips exist. */
    private void startWebChipAnimator(){
        if (webChipAnimator != null) return;
        webChipT0 = System.nanoTime();
        webChipAnimator = new javafx.animation.AnimationTimer(){
            long lastFrame = 0;
            public void handle(long now){
                if (RENDER_PAUSED) return;                    // window not visible -> don't animate the chips
                if (now - lastFrame < 33_000_000L) return;   // ~30fps is plenty for the chips (halves the tether work)
                lastFrame = now;
                double t = (now - webChipT0) / 1e9;
                double W = fxLayer.getWidth(), H = fxLayer.getHeight();
                if (W <= 0 || H <= 0) return;
                double cx = W / 2;
                double orbR = Math.min(W, H) * 0.306;
                // INVISIBLE BORDERS so chips never overlap other UI:
                //  - left: right edge of the agent rail (chips never sit on the agents)
                //  - top: below the status bar;  bottom: above the input/backends cluster
                double leftBound = 14;
                // leftRail contains the IDLE + backends block AND the agent-orb column,
                // so its right edge is the true "no-overlap" line for staging chips.
                // Convert via scene coords - leftRail is nested inside the BorderPane so
                // getBoundsInParent() would be relative to leftRail's parent, not scene.
                if (leftRail != null && leftRail.isVisible() && leftRail.isManaged()) {
                    javafx.geometry.Bounds sb = leftRail.localToScene(leftRail.getBoundsInLocal());
                    javafx.geometry.Point2D p = fxLayer.sceneToLocal(sb.getMaxX(), 0);
                    leftBound = p.getX() + 16;
                }
                double yTop = 84, yBot = H - 120;
                try { if (hudTop    != null) yTop = hudTop.getBoundsInParent().getMaxY() + 20; } catch (Exception ignore) {}
                try { if (hudBottom != null) yBot = hudBottom.getBoundsInParent().getMinY() - 20; } catch (Exception ignore) {}
                double[] core = orbCoreFx();
                double coreX = core[0], coreY = core[1];                     // the orb's REAL bright core = tether anchor
                int n = webChips.size(), i = 0;
                for (java.util.Map.Entry<javax.swing.JFrame, Node> en : webChips.entrySet()){
                    Node chip = en.getValue();
                    boolean dragging = Boolean.TRUE.equals(chip.getProperties().get("dragging"));
                    double w = chip.getLayoutBounds().getWidth(), h = chip.getLayoutBounds().getHeight();
                    double bobY  = 6 * Math.sin(t * 1.1 + i * 1.7);           // small bob
                    double swayX = 4 * Math.sin(t * 0.7 + i * 2.3);
                    double ccx, ccy, tetherP, jit;
                    if (dragging){
                        // hand tracks the chip: don't move it, but keep the string glued to its live position
                        ccx = chip.getLayoutX() + w / 2; ccy = chip.getLayoutY() + h / 2;
                        tetherP = 1; jit = 1;
                    } else {
                        double tcx, tcy;                                     // TARGET chip centre
                        if (Boolean.TRUE.equals(chip.getProperties().get("placed"))){
                            // dropped by the user -> float gently around exactly where they left it (no clamp)
                            Object pxO = chip.getProperties().get("px"), pyO = chip.getProperties().get("py");
                            double px = (pxO instanceof Number) ? ((Number) pxO).doubleValue() : cx;
                            double py = (pyO instanceof Number) ? ((Number) pyO).doubleValue() : H / 2;
                            tcx = px + swayX; tcy = py + bobY;
                        } else {
                            // auto-arranged: even vertical spacing on the left arc, clamped off the agent rail
                            double y0 = yTop + h / 2, y1 = Math.max(yTop + h / 2, yBot - h / 2);
                            double frac = (n == 1) ? 0.5 : (double) i / (n - 1);      // 0 (top) .. 1 (bottom)
                            double ay = y0 + (y1 - y0) * frac;
                            double bulge = Math.sin(Math.PI * frac);                  // 0 at ends, 1 in the middle
                            double ax = cx - (orbR * 0.60 + bulge * orbR * 0.40);
                            double lx = ax + swayX - w / 2;
                            if (lx < leftBound) lx = leftBound;                       // never cover the agent rail
                            tcx = lx + w / 2; tcy = ay + bobY;
                        }
                        // OPEN animation (birth clock): icon flies OUT of the core, then the string extends, then the current ramps in
                        Object bornO = chip.getProperties().get("born");
                        long born = (bornO instanceof Long) ? (Long) bornO : now;
                        double p = Math.min(1, Math.max(0, (now - born) / 1e9 / 0.55));
                        double ease = p * p * (3 - 2 * p);
                        ccx = coreX + (tcx - coreX) * ease;
                        ccy = coreY + (tcy - coreY) * ease;
                        chip.setLayoutX(ccx - w / 2);
                        chip.setLayoutY(ccy - h / 2);
                        chip.setScaleX(0.25 + 0.75 * ease); chip.setScaleY(0.25 + 0.75 * ease);
                        chip.setOpacity(Math.min(1, ease * 1.3));
                        chip.setRotate(2 * Math.sin(t * 0.9 + i) * ease);
                        tetherP = Math.min(1, Math.max(0, (p - 0.45) / 0.40));
                        jit     = Math.min(1, Math.max(0, (p - 0.80) / 0.20));
                    }

                    // electric tether: a jagged polyline from the core to the chip, jittering perpendicular to itself
                    javafx.scene.shape.Polyline tether = webTethers.get(en.getKey());
                    if (tether != null){
                        // in the CLOSE ZONE (right of the orb) the string crackles: bigger, faster jitter + hot glow,
                        // as a warning that releasing here will close the window.
                        boolean closeZone = ccx > coreX + orbR * 0.55;
                        double amp  = closeZone ? 22 : 9;
                        double freq = closeZone ? 17 : 7;
                        double dx = ccx - coreX, dy = ccy - coreY, len = Math.hypot(dx, dy);
                        double px = len < 1 ? 0 : -dy / len, py = len < 1 ? 0 : dx / len;   // unit perpendicular
                        final int SEG = 7;
                        Double[] pts = new Double[(SEG + 1) * 2];
                        for (int j = 0; j <= SEG; j++){
                            double f = (double) j / SEG * tetherP;           // only extend to tetherP (0 -> not yet formed)
                            double env = Math.sin(Math.PI * ((double) j / SEG));
                            double off = amp * env * Math.sin(t * freq + j * 0.9 + i * 1.3) * jit;
                            pts[j * 2]     = coreX + dx * f + px * off;
                            pts[j * 2 + 1] = coreY + dy * f + py * off;
                        }
                        tether.getPoints().setAll(pts);
                        tether.setStrokeWidth(closeZone ? 1.9 : 1.1);
                        // gradient: fades into the core's glow, bright near the icon; goes hot-white in the close zone
                        double farX = coreX + dx * tetherP, farY = coreY + dy * tetherP;
                        if (Math.hypot(farX - coreX, farY - coreY) > 2)
                            tether.setStroke(new LinearGradient(coreX, coreY, farX, farY, false, CycleMethod.NO_CYCLE,
                                new Stop(0.0, Color.web(AMBER, 0.0)),
                                new Stop(closeZone ? 0.35 : 0.45, closeZone ? Color.web(BRIGHT, 0.45) : Color.web(AMBER, 0.10)),
                                new Stop(1.0, closeZone ? Color.color(1, 1, 1, 1.0) : Color.web(BRIGHT, 0.9))));
                        else tether.setStroke(Color.TRANSPARENT);
                        // fractal lightning branching off the string, only in the close zone (flickers each frame)
                        javafx.scene.shape.Path bGlow = webBoltGlow.get(en.getKey()), bCore = webBoltCore.get(en.getKey());
                        if (bGlow != null && bCore != null){
                            if (closeZone && tetherP > 0.5) buildStringBolts(bGlow, bCore, coreX, coreY, ccx, ccy);
                            else if (!bCore.getElements().isEmpty()){ bGlow.getElements().clear(); bCore.getElements().clear(); }
                        }
                    }
                    i++;
                }
            }
        };
        webChipAnimator.start();
    }

    /** Build fractal lightning off the string (core->chip): generate a set of jagged, forked bolts ONCE, then
     *  stroke them into BOTH the glow layer and the core layer so each bolt has a hot white core in a fire halo -
     *  the same two-pass look as the orb's bolts. Rebuilt every frame so it flickers like live current. */
    private void buildStringBolts(javafx.scene.shape.Path glow, javafx.scene.shape.Path core, double coreX, double coreY, double chipX, double chipY){
        double dx = chipX - coreX, dy = chipY - coreY, len = Math.hypot(dx, dy);
        java.util.List<java.util.List<double[]>> strokes = new java.util.ArrayList<>();
        if (len >= 3){
            double px = -dy / len, py = dx / len;               // perpendicular to the string
            double ux = dx / len, uy = dy / len;                // along the string
            int NB = 4 + (int) (Math.random() * 3);             // 4-6 main bolts
            for (int b = 0; b < NB; b++){
                double fp = 0.25 + Math.random() * 0.68;        // where along the string it erupts
                double bx = coreX + dx * fp, by = coreY + dy * fp;
                double side = Math.random() < 0.5 ? -1 : 1;
                double outLen = 26 + Math.random() * 55;        // longer, more energetic
                double ex = bx + (px * side + ux * (Math.random() - 0.4) * 0.6) * outLen;
                double ey = by + (py * side + uy * (Math.random() - 0.4) * 0.6) * outLen;
                java.util.List<double[]> main = boltPoints(bx, by, ex, ey, outLen * 0.55, 5);
                strokes.add(main);
                // forks off the main bolt (1-2), themselves jagged
                int forks = 1 + (int) (Math.random() * 2);
                for (int f = 0; f < forks; f++){
                    if (main.size() < 4) break;
                    double[] fp0 = main.get(2 + (int) (Math.random() * (main.size() - 3)));
                    double fex = fp0[0] + (px * side + (Math.random() - 0.5) * 1.4) * outLen * 0.5;
                    double fey = fp0[1] + (py * side + (Math.random() - 0.5) * 1.4) * outLen * 0.5;
                    strokes.add(boltPoints(fp0[0], fp0[1], fex, fey, outLen * 0.3, 4));
                }
            }
        }
        applyStrokes(glow.getElements(), strokes);
        applyStrokes(core.getElements(), strokes);
        double fl = 0.75 + 0.25 * Math.random();   // per-frame flicker in intensity
        glow.setOpacity(fl); core.setOpacity(fl);
    }

    /** Clear a path's elements and re-emit the given jagged strokes as MoveTo/LineTo runs. */
    private void applyStrokes(java.util.List<javafx.scene.shape.PathElement> els, java.util.List<java.util.List<double[]>> strokes){
        els.clear();
        for (java.util.List<double[]> s : strokes){
            if (s.isEmpty()) continue;
            els.add(new javafx.scene.shape.MoveTo(s.get(0)[0], s.get(0)[1]));
            for (int k = 1; k < s.size(); k++) els.add(new javafx.scene.shape.LineTo(s.get(k)[0], s.get(k)[1]));
        }
    }

    /** One fractal bolt from (x1,y1) to (x2,y2) as a jagged point list (recursive midpoint displacement). */
    private java.util.List<double[]> boltPoints(double x1, double y1, double x2, double y2, double offset, int depth){
        java.util.List<double[]> pts = new java.util.ArrayList<>();
        pts.add(new double[]{ x1, y1 });
        subdivideBolt(pts, x1, y1, x2, y2, offset, depth);
        return pts;
    }

    private void subdivideBolt(java.util.List<double[]> pts, double x1, double y1, double x2, double y2, double offset, int depth){
        if (depth <= 0){ pts.add(new double[]{ x2, y2 }); return; }
        double mx = (x1 + x2) / 2, my = (y1 + y2) / 2;
        double dx = x2 - x1, dy = y2 - y1, len = Math.hypot(dx, dy);
        double nx = len < 1 ? 0 : -dy / len, ny = len < 1 ? 0 : dx / len;
        double o = (Math.random() - 0.5) * offset;
        mx += nx * o; my += ny * o;
        subdivideBolt(pts, x1, y1, mx, my, offset * 0.5, depth - 1);
        subdivideBolt(pts, mx, my, x2, y2, offset * 0.5, depth - 1);
    }

    /** A flat, borderless HUD glyph button for the native web window's bar (amber glyph, brightens on hover). */
    private javax.swing.JButton barButton(String glyph, java.awt.Color fg, java.awt.Color line){
        final javax.swing.JButton b = new javax.swing.JButton(glyph);
        final java.awt.Color base = fg, hot = java.awt.Color.WHITE;
        b.setForeground(base);
        b.setFont(new java.awt.Font("Menlo", java.awt.Font.PLAIN, 16));
        b.setFocusPainted(false);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 8, 0, 8));   // just spacing, no box
        b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        b.addMouseListener(new java.awt.event.MouseAdapter(){
            public void mouseEntered(java.awt.event.MouseEvent e){ b.setForeground(hot); }
            public void mouseExited(java.awt.event.MouseEvent e){ b.setForeground(base); }
        });
        return b;
    }

    /** Show a YouTube results picker (modes 2/3): 3-5 clickable rows (title + channel); picking one plays it.
     *  A content panel in fxLayer in the same burnt-orange style as the agent detail panel. */
    private void showYouTubePicker(String text){
        if (fxLayer == null || fxLayer.getWidth() <= 0) return;
        dismissDetail();

        java.util.List<String[]> rows = new java.util.ArrayList<>();
        boolean started = false;
        for (String line : text.split("\n")){
            if (line.strip().equals("VYOM_YT_PICK")) { started = true; continue; }
            if (!started) continue;
            String[] parts = line.split("\\|", 3);
            if (parts.length >= 1 && parts[0].strip().matches("[A-Za-z0-9_-]{11}"))
                rows.add(new String[]{ parts[0].strip(), parts.length > 1 ? parts[1].strip() : "", parts.length > 2 ? parts[2].strip() : "" });
        }
        if (rows.isEmpty()) return;

        double pad = 14, textW = 360;
        Label title = new Label("YOUTUBE");
        title.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
        VBox list = new VBox(6);
        for (String[] r : rows){
            Label t = new Label(r[1]); t.setWrapText(true); t.setMaxWidth(textW - 16);
            t.setStyle("-fx-font-size:11px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";");
            Label c = new Label(r[2]); c.setStyle("-fx-font-size:9px;-fx-font-family:"+MONO+";-fx-text-fill:"+DIM+";");
            VBox cell = new VBox(1, t, c);
            cell.setPadding(new Insets(6, 8, 6, 8));
            cell.setStyle("-fx-background-color:rgba(20,10,4,0.6);-fx-background-radius:8;"
                        + "-fx-border-color:"+AMBER+";-fx-border-width:1;-fx-border-radius:8;");
            cell.setCursor(Cursor.HAND);
            final String vid = r[0];
            cell.setOnMouseClicked(e -> { e.consume(); dismissDetail(); revealYouTube(vid); });   // pick -> play
            list.getChildren().add(cell);
        }
        VBox content = new VBox(8, title, list);
        content.setAlignment(Pos.TOP_LEFT);

        StackPane frame = new StackPane(content);
        StackPane.setAlignment(content, Pos.TOP_LEFT);
        frame.setPadding(new Insets(pad));
        frame.setMaxWidth(textW + 2 * pad);
        frame.setStyle("-fx-background-color:rgba(10,6,3,0.92);-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        frame.setEffect(glow(30, 0.5));
        frame.setOpacity(0); frame.setScaleX(0.06); frame.setScaleY(0.06);
        frame.setCursor(Cursor.HAND);
        frame.setOnMouseClicked(e -> dismissDetail());   // click outside a row dismisses the picker
        frame.setLayoutX(stageBounds()[0]); frame.setLayoutY(stageBounds()[2]);
        fxLayer.getChildren().add(frame);
        detailPanel = frame;

        Platform.runLater(() -> {
            if (detailPanel != frame) return;
            double[] st = stageBounds();
            double stageR = st[1], stageT = st[2], stageB = st[3];
            double ffw = frame.getWidth(), ffh = frame.getHeight();
            frame.setLayoutX(stageR - pad - ffw);
            frame.setLayoutY(Math.max(stageT, (stageT + stageB) / 2 - ffh / 2));
            Timeline expand = new Timeline(new KeyFrame(Duration.millis(220),
                new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            expand.play();
        });
    }

    // ---------- video fullscreen + auto-hiding controls (video only; photos never touch this) ----------

    /** toggle the primary Stage's fullscreen; the fullScreenProperty listener runs the enter/exit layout. */
    private void toggleFullscreen(MediaFrame mf){
        if (stage == null || mf == null) return;
        if (stage.isFullScreen()) stage.setFullScreen(false);      // exit whatever is fullscreen
        else { pendingFsFrame = mf; stage.setFullScreen(true); }    // -> global listener runs enterFsLayout(mf)
    }

    /* Minimize a media frame to a small player parked in the bottom-left (keeps playing);
       click the frame or the minimize button again to restore. No-op in fullscreen. */
    /** Minimize the media frame to a compact control chip (bottom-left) that keeps the
     *  audio playing and drives play/pause, +-5s, seek and volume. Toggling restores the
     *  full frame. Works for local video (MediaPlayer) and YouTube (YT IFrame API). */
    private void toggleMinimize(MediaFrame mf){
        if (mf == null || mf.node == null) return;
        if (stage != null && stage.isFullScreen()) { stage.setFullScreen(false); }
        mf.minimized = !mf.minimized;
        if (mf.minimized) {
            mf.node.setVisible(false); mf.node.setManaged(false);   // hide the big frame; media keeps playing
            if (mf.chip == null) mf.chip = buildMediaChip(mf);
            if (!fxLayer.getChildren().contains(mf.chip)) fxLayer.getChildren().add(mf.chip);
            mf.chip.setVisible(true); mf.chip.setManaged(true); mf.chip.toFront();
            Platform.runLater(() -> {                               // place bottom-left after it sizes
                double[] s = stageBounds();
                double cw = mf.chip.prefWidth(-1), chh = mf.chip.prefHeight(-1);
                mf.chip.setLayoutX(Math.max(8, s[0] + 6));
                mf.chip.setLayoutY(Math.max(8, s[3] - chh - 6));
            });
            startChipPoll(mf);
            if (frames.size() == 1) { orb.setTranslateX(0); animateOrb(0, 1); }   // give the orb its space back
        } else {
            stopChipPoll(mf);
            if (mf.chip != null) { mf.chip.setVisible(false); mf.chip.setManaged(false); }
            mf.node.setVisible(true); mf.node.setManaged(true); mf.node.toFront();
            mf.userPlaced = false;
            positionFrame(mf);
        }
    }

    /** Absolute seek (seconds) for either backend. */
    private void seekAbsolute(MediaFrame mf, double sec){
        if (mf.player != null) { try { mf.player.seek(Duration.seconds(sec)); } catch (Exception ignore) {} }
        else if (mf.web != null) { try { mf.web.getEngine().executeScript("try{window.__vyomYT.seekTo(" + sec + ",true)}catch(_){}"); } catch (Exception ignore) {} }
    }
    /** Relative seek (seconds) for either backend. */
    private void mediaSeek(MediaFrame mf, double delta){
        if (mf.player != null) seekRelative(mf.player, delta);
        else if (mf.web != null) { try { mf.web.getEngine().executeScript("window.vyomSeek&&window.vyomSeek(" + delta + ")"); } catch (Exception ignore) {} }
    }
    /** Toggle play/pause for either backend. */
    private void mediaPlayPause(MediaFrame mf){
        if (mf.player != null) {
            if (mf.player.getStatus() == MediaPlayer.Status.PLAYING) mf.player.pause(); else mf.player.play();
        } else if (mf.web != null) {
            try {
                Object st = mf.web.getEngine().executeScript("window.vyomState?window.vyomState():''");
                boolean playing = st != null && st.toString().startsWith("1");
                mf.web.getEngine().executeScript(playing ? "window.vyomPause&&window.vyomPause()"
                                                         : "window.vyomPlay&&window.vyomPlay()");
            } catch (Exception ignore) {}
        }
    }
    /** Set volume 0..1 for either backend. */
    private void mediaVol(MediaFrame mf, double v){
        if (mf.player != null) { try { mf.player.setVolume(v); } catch (Exception ignore) {} }
        else if (mf.web != null) { try { mf.web.getEngine().executeScript("window.vyomVol&&window.vyomVol(" + (int)(v * 100) + ")"); } catch (Exception ignore) {} }
    }

    /** Build the minimized media-control chip (glass pill): -5s / play-pause / +5s,
     *  seek bar + time, volume slider, restore (up-arrow) and close. */
    private StackPane buildMediaChip(MediaFrame mf){
        String bs = glassBtn(AMBER);
        Button back = new Button("⏪ 5"); back.setStyle(bs); back.setOnAction(e -> mediaSeek(mf, -5));
        Button pp   = new Button("▶");    pp.setStyle(bs);   pp.setOnAction(e -> mediaPlayPause(mf));
        Button fwd  = new Button("5 ⏩"); fwd.setStyle(bs); fwd.setOnAction(e -> mediaSeek(mf, +5));
        mf.chipPP = pp;

        Slider seek = new Slider(0, 1, 0); seek.setPrefWidth(150); mf.chipSeek = seek;
        seek.setStyle("-fx-base:#2a160b;-fx-control-inner-background:#3a1e0e;");
        seek.valueChangingProperty().addListener((o, was, now) -> { if (was && !now) seekAbsolute(mf, seek.getValue()); });
        seek.setOnMouseReleased(e -> seekAbsolute(mf, seek.getValue()));

        Label time = mono("0:00 / 0:00", 10, INK); mf.chipTime = time;

        Label volLbl = mono("VOL", 8, DIM);
        Slider vol = new Slider(0, 1, mf.player != null ? mf.player.getVolume() : 1); vol.setPrefWidth(64);
        vol.setStyle("-fx-base:#2a160b;-fx-control-inner-background:#3a1e0e;");
        vol.valueProperty().addListener((o, a, b) -> mediaVol(mf, b.doubleValue()));

        Button expand = new Button("⤢"); expand.setStyle(bs); expand.setOnAction(e -> toggleMinimize(mf));
        Button close  = new Button("✕"); close.setStyle(bs);  close.setOnAction(e -> closeFrame(mf));

        HBox row = new HBox(7, back, pp, fwd, seek, time, volLbl, vol, expand, close);
        row.setAlignment(Pos.CENTER_LEFT); row.setPadding(new Insets(8, 12, 8, 12));
        StackPane chip = new StackPane(row);
        chip.setStyle(cardStyle());
        chip.setEffect(bubbleFloat());
        chip.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        // drag anywhere on the chip to move it
        final double[] d = new double[4];
        chip.setOnMousePressed(e -> { d[0]=e.getSceneX(); d[1]=e.getSceneY(); d[2]=chip.getLayoutX(); d[3]=chip.getLayoutY(); });
        chip.setOnMouseDragged(e -> { chip.setLayoutX(d[2]+(e.getSceneX()-d[0])); chip.setLayoutY(d[3]+(e.getSceneY()-d[1])); });
        return chip;
    }

    private void startChipPoll(MediaFrame mf){
        stopChipPoll(mf);
        mf.chipPoll = new Timeline(new KeyFrame(Duration.millis(500), e -> updateChip(mf)));
        mf.chipPoll.setCycleCount(javafx.animation.Animation.INDEFINITE);
        mf.chipPoll.play();
        updateChip(mf);
    }
    private void stopChipPoll(MediaFrame mf){ if (mf.chipPoll != null) { mf.chipPoll.stop(); mf.chipPoll = null; } }

    private void updateChip(MediaFrame mf){
        double cur = 0, dur = 0; boolean playing = false;
        if (mf.player != null) {
            try {
                cur = mf.player.getCurrentTime().toSeconds();
                dur = mf.player.getTotalDuration() != null ? mf.player.getTotalDuration().toSeconds() : 0;
                playing = mf.player.getStatus() == MediaPlayer.Status.PLAYING;
            } catch (Exception ignore) {}
        } else if (mf.web != null) {
            try {
                Object st = mf.web.getEngine().executeScript("window.vyomState?window.vyomState():''");
                String[] p = (st == null ? "" : st.toString()).split(",");
                if (p.length >= 3) { playing = "1".equals(p[0].trim()); cur = parseSec(p[1]); dur = parseSec(p[2]); }
            } catch (Exception ignore) {}
        }
        if (mf.chipPP != null) mf.chipPP.setText(playing ? "⏸" : "▶");
        if (mf.chipSeek != null && !mf.chipSeek.isValueChanging() && dur > 0) { mf.chipSeek.setMax(dur); mf.chipSeek.setValue(cur); }
        if (mf.chipTime != null) mf.chipTime.setText(fmtClock(cur) + " / " + fmtClock(dur));
    }
    private static double parseSec(String s){ try { return Double.parseDouble(s.trim()); } catch (Exception e){ return 0; } }
    private static String fmtClock(double sec){ int s=(int)Math.max(0,sec); return (s/60) + ":" + String.format("%02d", s%60); }

    private void enterFsLayout(MediaFrame mf){
        if (mf == null || mf.node == null) return;
        fullscreenFrame = mf;
        mf.node.toFront();
        mf.node.setStyle("-fx-background-color:#000;");   // edge-to-edge black, no border
        fill(mf);
        startIdle(mf);                                     // idle-timer + cursor-hide replaces hover-fade
        setControlsVisible(mf, true);
    }

    private void exitFsLayout(MediaFrame mf){
        stopIdle(mf);
        if (rootStack != null) rootStack.setCursor(Cursor.DEFAULT);
        if (mf != null && mf.node != null && frames.contains(mf)) {
            mf.node.setPadding(new Insets(FRAME_PAD));
            mf.node.setStyle("-fx-background-color:rgba(10,6,3,0.85);-fx-background-radius:14;"
                           + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
            if (mf.userPlaced) clampFrame(mf); else positionFrame(mf);
            setControlsVisible(mf, true);
        }
    }

    /** fill the whole window with a frame (fxLayer covers rootStack, which fills the fullscreen window). */
    private void fill(MediaFrame mf){
        if (mf == null || mf.node == null) return;
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        if (W <= 0 || H <= 0) return;
        mf.node.setPadding(Insets.EMPTY);
        mf.node.setPrefSize(W, H); mf.node.setMaxSize(W, H); mf.node.setMinSize(W, H);
        mf.node.setTranslateX(0); mf.node.setTranslateY(0);
        mf.node.setLayoutX(0); mf.node.setLayoutY(0);
        fitMediaTo(mf, W, H);
    }

    /** fade one frame's controls in/out together; hidden controls stop intercepting clicks. */
    private void setControlsVisible(MediaFrame mf, boolean show){
        if (mf == null) return;
        fade(mf.controls, show); fade(mf.close, show); fade(mf.strip, show); fade(mf.grip, show);
    }
    private void fade(javafx.scene.Node n, boolean show){
        if (n == null) return;
        FadeTransition ft = new FadeTransition(Duration.millis(220), n);
        ft.setToValue(show ? 1 : 0); ft.play();
        n.setMouseTransparent(!show);
    }

    /** fullscreen idle-hide (for the one fullscreen frame): hide controls + cursor after ~2.5s of stillness. */
    private void startIdle(MediaFrame mf){
        stopIdle(mf);
        mf.idle = new PauseTransition(Duration.seconds(2.5));
        mf.idle.setOnFinished(e -> {
            if (mf.controls != null && (mf.controls.isHover() || (mf.close != null && mf.close.isHover()))) {
                mf.idle.playFromStart(); return;   // don't hide while the mouse is on the controls
            }
            setControlsVisible(mf, false);
            if (rootStack != null) rootStack.setCursor(Cursor.NONE);
        });
        mf.fsMove = ev -> {
            setControlsVisible(mf, true);
            if (rootStack != null) rootStack.setCursor(Cursor.DEFAULT);
            mf.idle.playFromStart();
        };
        if (stage != null && stage.getScene() != null)
            stage.getScene().addEventFilter(javafx.scene.input.MouseEvent.MOUSE_MOVED, mf.fsMove);
        mf.idle.playFromStart();
    }
    private void stopIdle(MediaFrame mf){
        if (mf == null) return;
        if (mf.idle != null) { mf.idle.stop(); mf.idle = null; }
        if (mf.fsMove != null && stage != null && stage.getScene() != null)
            stage.getScene().removeEventFilter(javafx.scene.input.MouseEvent.MOUSE_MOVED, mf.fsMove);
        mf.fsMove = null;
    }

    // ---------- mic vs. media audio: an open mic drops AirPods to low-quality (HFP), muffling playback ----------

    /** Video is starting: RELEASE the mic (pause the wake listener + stop any command capture) so macOS
     *  returns to high-quality audio and the mic can't hear the video. Remember it ONLY if the mic was
     *  actually listening, so we never turn it back on if it was off. */
    private void pauseMicForMedia(){
        boolean listening = wake != null && wake.isRunning() && !wake.isPaused();
        if (!listening) { mediaHoldsMic = false; return; }
        mediaHoldsMic = true;
        if (wake != null) { wake.setPaused(true); wake.disarm(); }
    }

    /** Video closed (any teardown path): resume the mic to its PRIOR state - only if media paused it and the
     *  user isn't currently typing (the typing handler owns the mic while the command box is focused). */
    private void resumeMicAfterMedia(){
        if (!mediaHoldsMic) return;
        mediaHoldsMic = false;
        if (wake != null && wake.isRunning() && !cmdFocused && !micMuted) wake.setPaused(false);
    }

    // mic ref-count: pause the mic when the FIRST audio frame opens, resume only when the LAST one closes.
    private void openAudio(){ micAudioCount++; if (micAudioCount == 1) pauseMicForMedia(); }
    private void closeAudio(){ micAudioCount--; if (micAudioCount <= 0) { micAudioCount = 0; resumeMicAfterMedia(); } }

    /** Close ONE frame (✕, error, cap-eviction): exit fullscreen if it's the fullscreen one, stop its idle,
     *  release its player/web (stop audio + dispose), burst its node, drop the mic ref-count, and re-center the
     *  orb when it was the last frame. Idempotent (a frame not in the list is ignored). */
    private void closeFrame(MediaFrame mf){
        if (mf == null || !frames.remove(mf)) return;
        boolean wasAudio = mf.hasAudio() && !mf.silent;
        if (fullscreenFrame == mf) {
            fullscreenFrame = null; stopIdle(mf);
            if (rootStack != null) rootStack.setCursor(Cursor.DEFAULT);
            if (stage != null && stage.isFullScreen()) stage.setFullScreen(false);   // listener sees fullscreenFrame==null -> no-op
        }
        stopIdle(mf);
        stopChipPoll(mf);                   // stop the minimized-chip poller
        if (mf.chip != null && fxLayer != null) fxLayer.getChildren().remove(mf.chip);
        mf.release();                       // stop audio + dispose player / about:blank the WebView
        if (mf.node != null) burst(mf.node);
        if (wasAudio) closeAudio();
        if (frames.isEmpty()) animateOrb(0, 1);   // re-center the orb when the last frame closes
    }

    /** close EVERY open frame (used on teardown). */
    private void closeAllFrames(){ for (MediaFrame mf : new java.util.ArrayList<>(frames)) closeFrame(mf); }

    /** dismiss the transient agent-detail / YouTube-picker panel (open media frames are unaffected). */
    private void dismissDetail(){
        if (detailPanel == null) return;
        StackPane p = detailPanel; detailPanel = null; burst(p);
    }

    // ============================ HELP overlay (commands + server controls) ============================

    /** Native macOS menu bar: a Help menu + a Servers menu, projected into the system bar. */
    private javafx.scene.control.MenuBar buildMenuBar(){
        javafx.scene.control.MenuBar bar = new javafx.scene.control.MenuBar();
        bar.setUseSystemMenuBar(true);   // macOS: render up in the system menu bar, not in the window

        // ----- Help menu -----
        javafx.scene.control.Menu help = new javafx.scene.control.Menu("Help");
        javafx.scene.control.MenuItem commands = new javafx.scene.control.MenuItem("Vyom Commands & Help");
        commands.setAccelerator(javafx.scene.input.KeyCombination.keyCombination("Shortcut+/"));
        commands.setOnAction(e -> Platform.runLater(() -> { if (helpPanel == null) showHelp(); }));
        javafx.scene.control.MenuItem closeHelp = new javafx.scene.control.MenuItem("Close Help Panel");
        closeHelp.setOnAction(e -> Platform.runLater(this::dismissHelp));
        javafx.scene.control.MenuItem muteWake = new javafx.scene.control.MenuItem("Toggle Wake Word (Hey Vyom)");
        muteWake.setAccelerator(javafx.scene.input.KeyCombination.keyCombination("Shortcut+M"));
        muteWake.setOnAction(e -> Platform.runLater(() -> setMicMuted(!micMuted)));
        help.getItems().addAll(commands, muteWake, new javafx.scene.control.SeparatorMenuItem(), closeHelp);

        // ----- Servers menu (start/stop, off-thread so the UI never blocks) -----
        javafx.scene.control.Menu servers = new javafx.scene.control.Menu("Servers");
        servers.getItems().addAll(
            serverMenuItem("Start Ollama",       () -> Lifecycle.start("ollama")),
            serverMenuItem("Stop Ollama",        () -> Lifecycle.stop("ollama")),
            new javafx.scene.control.SeparatorMenuItem(),
            serverMenuItem("Start Golden Eye",   () -> Lifecycle.start("golden-eye")),
            serverMenuItem("Stop Golden Eye",    () -> Lifecycle.stop("golden-eye")),
            new javafx.scene.control.SeparatorMenuItem(),
            serverMenuItem("Restart Ollama",     () -> Lifecycle.restart("ollama")),
            serverMenuItem("Restart Golden Eye", () -> Lifecycle.restart("golden-eye")),
            new javafx.scene.control.SeparatorMenuItem(),
            serverMenuItem("Restart Engines",    () -> Lifecycle.restart("engines")),
            serverMenuItem("Engine Doctor",      () -> powertrain.doctor()));

        // ----- Tools menu: EVERY capability, straight from the live registry, grouped into submenus. -----
        // Selecting a tool drops a ready-to-run template into the input box (and, for a no-arg tool, it runs
        // as-is on Enter via the engine's direct-syntax path). Rebuilt on open so plugins / self-authored
        // tools added at runtime always appear.
        javafx.scene.control.Menu tools = new javafx.scene.control.Menu("Tools");
        tools.setOnShowing(e -> rebuildToolsMenu(tools));
        rebuildToolsMenu(tools);

        bar.getMenus().addAll(help, tools, servers);
        return bar;
    }

    /** (Re)populate the native Tools menu from the live registry: a "Browse all…" item, then one submenu per
     *  category with every tool in it. Called on each open so runtime-added tools are never missing. */
    private void rebuildToolsMenu(javafx.scene.control.Menu tools){
        tools.getItems().clear();
        javafx.scene.control.MenuItem browse = new javafx.scene.control.MenuItem("Browse All Tools…");
        browse.setOnAction(e -> Platform.runLater(() -> { if (helpPanel == null) showHelp(); }));
        tools.getItems().add(browse);

        var grouped = groupedTools();
        if (grouped.isEmpty()){
            javafx.scene.control.MenuItem loading = new javafx.scene.control.MenuItem("(engine still starting…)");
            loading.setDisable(true);
            tools.getItems().add(loading);
            return;
        }
        int total = grouped.values().stream().mapToInt(java.util.List::size).sum();
        tools.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        for (var entry : grouped.entrySet()){
            javafx.scene.control.Menu sub = new javafx.scene.control.Menu(entry.getKey() + "  (" + entry.getValue().size() + ")");
            for (Tool t : entry.getValue()) sub.getItems().add(toolMenuItem(t));
            tools.getItems().add(sub);
        }
        tools.getItems().add(new javafx.scene.control.SeparatorMenuItem());
        javafx.scene.control.MenuItem count = new javafx.scene.control.MenuItem(total + " tools · pick one to prefill the command box");
        count.setDisable(true);
        tools.getItems().add(count);
    }

    /** A native menu item for one tool: "name — description"; selecting it prefills a runnable template. */
    private javafx.scene.control.MenuItem toolMenuItem(Tool t){
        String desc = t.description() == null ? "" : t.description().replace('\n', ' ').strip();
        if (desc.length() > 60) desc = desc.substring(0, 58) + "…";
        String label = t.name() + (desc.isBlank() ? "" : "  —  " + desc);
        javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem(label);
        mi.setOnAction(e -> Platform.runLater(() -> insertToolTemplate(t)));
        return mi;
    }

    /** Drop a ready-to-edit invocation of {@code t} into the command box: "name" for a no-arg tool, or
     *  "name | arg= | arg=" for one with required args. The user fills the values and presses Enter; the
     *  engine's direct-syntax path then runs exactly that tool (still gated if it's WRITE/DANGEROUS). */
    private void insertToolTemplate(Tool t){
        StringBuilder tpl = new StringBuilder(t.name());
        java.util.List<String> req = t.requiredArgs() == null ? java.util.List.of() : t.requiredArgs();
        for (String a : req) tpl.append(" | ").append(a).append("=");
        String s = tpl.toString();
        if (cmdBox != null){ cmdBox.setText(s); cmdBox.requestFocus(); cmdBox.positionCaret(s.length()); }
        log("tool: " + t.name() + (t.description() == null || t.description().isBlank() ? "" : " — " + t.description()));
    }

    /** A menu item whose action runs on a background thread (start/stop can block for seconds). */
    private javafx.scene.control.MenuItem serverMenuItem(String label, Runnable action){
        javafx.scene.control.MenuItem mi = new javafx.scene.control.MenuItem(label);
        mi.setOnAction(e -> {
            log(label + "…");
            new Thread(() -> { try { action.run(); } catch (Exception ignored) {}
                Platform.runLater(() -> log(label + " done")); }, "srv-menu").start();
        });
        return mi;
    }

    private void toggleHelp(){ if (helpPanel != null) dismissHelp(); else showHelp(); }
    private void dismissHelp(){ if (helpPanel == null) return; StackPane p = helpPanel; helpPanel = null; burst(p); }

    /** The HELP overlay: a scrollable panel listing every key command + Start/Stop controls
     *  for the background servers (Ollama, Golden Eye). Opens centered in the stage. */
    private void showHelp(){
        if (helpPanel != null) { dismissHelp(); return; }   // '?' toggles

        // section name -> a builder for its content. A left nav switches between them.
        java.util.LinkedHashMap<String, java.util.function.Supplier<Node>> sections = new java.util.LinkedHashMap<>();
        sections.put("Commands",  this::helpCommandsSection);
        sections.put("Shortcuts", this::helpShortcutsSection);
        sections.put("Tools",     this::helpAllToolsSection);
        Node auto = helpAutoApprovedSection();
        if (auto != null) sections.put("Auto-approved", () -> auto);
        sections.put("Servers",   this::helpServersSection);

        // the content pane (scrolls); its content is swapped when a nav item is clicked
        ScrollPane sp = new ScrollPane();
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background:transparent;-fx-background-color:transparent;");
        sp.setPannable(true);
        sp.setPrefViewportHeight(440);
        sp.setMaxHeight(480);
        sp.setPrefViewportWidth(520);

        // left nav
        java.util.List<String> names = new java.util.ArrayList<>(sections.keySet());
        java.util.List<Label> navItems = new java.util.ArrayList<>();
        VBox nav = new VBox(4);
        nav.setMinWidth(148); nav.setPrefWidth(148);
        for (int i = 0; i < names.size(); i++) {
            final int idx = i;
            final String nm = names.get(i);
            Label item = new Label(nm);
            item.setMaxWidth(Double.MAX_VALUE);
            item.setStyle(navStyle(i == 0));
            item.setCursor(Cursor.HAND);
            item.setOnMouseClicked(e -> {
                e.consume();
                for (int j = 0; j < navItems.size(); j++) navItems.get(j).setStyle(navStyle(j == idx));
                sp.setContent(sections.get(nm).get());
                sp.setVvalue(0);
            });
            navItems.add(item);
            nav.getChildren().add(item);
        }
        sp.setContent(sections.get(names.get(0)).get());   // initial section

        // head: title + close
        Label title = new Label("VYOM · HELP");
        title.setStyle("-fx-font-size:14px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
        Label sub = mono("pick a section on the left · Esc or ✕ to close", 9, DIM);
        Label close = mono("✕", 14, BRIGHT);
        close.setCursor(Cursor.HAND); close.setOnMouseClicked(e -> { e.consume(); dismissHelp(); });
        HBox head = new HBox(10, new VBox(1, title, sub), spacer(), close);
        head.setAlignment(Pos.CENTER_LEFT);

        // nav | divider | content
        javafx.scene.layout.Region divider = new javafx.scene.layout.Region();
        divider.setPrefWidth(1); divider.setMinWidth(1);
        divider.setStyle("-fx-background-color: rgba(240,144,46,0.22);");
        HBox split = new HBox(14, nav, divider, sp);
        split.setAlignment(Pos.TOP_LEFT);
        HBox.setHgrow(sp, Priority.ALWAYS);

        VBox content = new VBox(12, head, split);
        content.setAlignment(Pos.TOP_LEFT);
        mountPanel(content, 720);
    }

    /** style one left-nav item: filled amber when active, plain when not. */
    private String navStyle(boolean active){
        return "-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-padding:8 12;-fx-background-radius:9;-fx-cursor:hand;"
            + (active ? "-fx-background-color: rgba(240,144,46,0.18);-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;"
                      : "-fx-text-fill:"+INK+";-fx-background-color:transparent;");
    }

    /** The built-in slash SHORTCUTS shown in the "/" dropdown (and typeable). {command, one-line description}.
     *  A leading "/" is compulsory. Most are app-level readouts/actions handled in {@link #runSlashCommand}; any
     *  slash word not listed here falls through to the tool runner (e.g. /clock, /fs.read path=…). */
    private static final String[][] SLASH_SHORTCUTS = {
        { "/system",   "health · mind · brain · faults at a glance" },
        { "/tools",    "every tool Vyom can run" },
        { "/skills",   "approaches Vyom has learned by repetition" },
        { "/memory",   "what Vyom has remembered" },
        { "/autonomy", "what Vyom has done on its own" },
        { "/faults",   "what has silently failed this run" },
        { "/mind",     "Vyom's live focus & drive" },
        { "/clock",    "the current date & time" },
        { "/compact",  "fold the chat context into a summary, free memory" },
        { "/clear",    "wipe the chat context and start fresh" },
        { "/help",     "open the help panel" },
    };

    /** the warm amber-glass pill style for the "/shortcut" button — matches the toggles' collapsed look. */
    private String shortcutPillStyle(){
        return "-fx-font-size:11px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-alignment:center;"
            + "-fx-padding:3 12;-fx-cursor:hand;"
            + "-fx-background-color:"
            + " rgba(20,12,6,0.44),"
            + " linear-gradient(to bottom, rgba(255,196,132,0.12) 0%, rgba(255,180,110,0.02) 100%);"
            + "-fx-background-radius:11,11;-fx-background-insets:0,0;"
            + "-fx-border-color: rgba(240,144,46,0.42);-fx-border-width:1;-fx-border-radius:11;";
    }

    /** one shortcut row in the dropdown: plain, or amber-highlit on hover. */
    private String shortcutRowStyle(boolean hot){
        return "-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+(hot ? BRIGHT : INK)+";-fx-padding:5 10;"
            + "-fx-background-radius:7;-fx-background-color:"+(hot ? "rgba(240,144,46,0.16)" : "transparent")+";";
    }

    /** Open the searchable shortcuts dropdown above the "/shortcut" button: a search box on top, then one row per
     *  shortcut (filtered live as you type). Click a row — or press Enter on the top match — to run it. A custom
     *  popup (not a ContextMenu) so the search field actually takes focus and typing works; auto-hides on click
     *  away or Esc. A re-click while it's open toggles it shut. */
    private void openShortcuts(javafx.scene.Node anchor){
        if (shortcutPopup != null && shortcutPopup.isShowing()) { shortcutPopup.hide(); shortcutPopup = null; return; }
        javafx.stage.Popup pop = new javafx.stage.Popup();
        shortcutPopup = pop;
        pop.setAutoHide(true);
        pop.setOnHidden(e -> { if (shortcutPopup == pop) shortcutPopup = null; });

        javafx.scene.control.TextField search = new javafx.scene.control.TextField();
        search.setPromptText("Search shortcuts");
        search.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";"
            + "-fx-background-color: rgba(255,255,255,0.05);-fx-background-radius:8;-fx-padding:5 9;"
            + "-fx-border-color: rgba(240,144,46,0.38);-fx-border-radius:8;-fx-border-width:1;"
            + "-fx-prompt-text-fill: rgba(200,150,90,0.5);-fx-highlight-fill: rgba(240,144,46,0.35);");

        // one row per shortcut: the COMMAND only (like a proper slash menu); the description rides on a hover
        // tooltip. Click a row — or Enter on the top match — to run it.
        VBox rowsBox = new VBox(2);
        java.util.List<Label> rows = new java.util.ArrayList<>();
        for (String[] sc : SLASH_SHORTCUTS){
            String cmd = sc[0];
            Label row = new Label(cmd);
            row.setMaxWidth(Double.MAX_VALUE);
            row.setStyle(shortcutRowStyle(false));
            row.setCursor(Cursor.HAND);
            javafx.scene.control.Tooltip tip = new javafx.scene.control.Tooltip(sc[1]);
            tip.setShowDelay(javafx.util.Duration.millis(250));
            tip.setStyle("-fx-font-size:11px;-fx-font-family:"+MONO+";");
            javafx.scene.control.Tooltip.install(row, tip);
            row.setOnMouseEntered(e -> row.setStyle(shortcutRowStyle(true)));
            row.setOnMouseExited (e -> row.setStyle(shortcutRowStyle(false)));
            row.setOnMouseClicked(e -> { e.consume(); pop.hide(); runSlashCommand(cmd); });
            rows.add(row); rowsBox.getChildren().add(row);
        }

        // live filter: show only rows whose command or description contains the query
        search.textProperty().addListener((o, ov, nv) -> {
            String q = nv == null ? "" : nv.trim().toLowerCase();
            for (int i = 0; i < SLASH_SHORTCUTS.length; i++){
                String[] sc = SLASH_SHORTCUTS[i];
                boolean m = q.isEmpty() || sc[0].toLowerCase().contains(q) || sc[1].toLowerCase().contains(q);
                rows.get(i).setVisible(m); rows.get(i).setManaged(m);
            }
        });
        search.setOnKeyPressed(ev -> {
            switch (ev.getCode()){
                case ESCAPE -> { pop.hide(); ev.consume(); }
                case ENTER  -> {   // run the first still-visible match
                    for (int i = 0; i < rows.size(); i++)
                        if (rows.get(i).isVisible()){ pop.hide(); runSlashCommand(SLASH_SHORTCUTS[i][0]); break; }
                    ev.consume();
                }
                default -> {}
            }
        });

        // bound the height and add a scroller, so the list never runs off the screen no matter how many shortcuts
        ScrollPane scroll = new ScrollPane(rowsBox);
        scroll.setFitToWidth(true);
        scroll.setPannable(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setMaxHeight(240);
        scroll.setPrefViewportHeight(Math.min(240, SLASH_SHORTCUTS.length * 30));
        scroll.setStyle("-fx-background:transparent;-fx-background-color:transparent;-fx-padding:0;");

        VBox panel = new VBox(8, search, scroll);
        panel.setPadding(new Insets(10));
        panel.setPrefWidth(230); panel.setMaxWidth(230);
        panel.setStyle("-fx-background-color: rgba(18,11,5,0.98);-fx-background-radius:12;"
            + "-fx-border-color:"+AMBER+";-fx-border-width:1;-fx-border-radius:12;");
        panel.setEffect(glow(26, 0.45));
        panel.setOpacity(0);
        pop.getContent().add(panel);

        javafx.geometry.Bounds b = anchor.localToScreen(anchor.getBoundsInLocal());
        javafx.stage.Window win = anchor.getScene().getWindow();
        // defer the show one pulse so the opening click's release doesn't trip autoHide; then lay it out, place it
        // ABOVE the button (the mode bar sits near the window bottom), reveal it, and focus the search box.
        Platform.runLater(() -> {
            if (shortcutPopup != pop) return;
            pop.show(win);
            panel.applyCss(); panel.layout();
            double h = panel.getHeight() > 0 ? panel.getHeight() : panel.prefHeight(300);
            pop.setX(b.getMinX());
            pop.setY(b.getMinY() - h - 6);
            panel.setOpacity(1);
            search.requestFocus();
        });
    }

    /** Run a "/<command>" slash command: echo it, then either handle a built-in shortcut (app-level readouts and
     *  actions) or run it as a direct tool. The leading "/" is what marks the line as a command; plain text stays
     *  a natural-language request. Built-ins and the dropdown share this one path, so typing a shortcut and
     *  picking it from the "/" menu behave identically. */
    private void runSlashCommand(String raw){
        String cmdRaw = raw.strip();
        addMsg("YASH", cmdRaw);                              // keep a record of what was run in the transcript
        cmdHistory.add(cmdRaw); histIdx = cmdHistory.size();
        String line = cmdRaw.substring(1).strip();          // drop the leading "/"
        if (line.isEmpty()) {
            openToolOutput("/", "Type a command after the slash — e.g.  /system  ·  /compact  ·  /clock  ·  /fs.read path=~/notes.txt\n\nTap the “/” button for the shortcut list, or open Help → Tools for every tool.");
            return;
        }
        log("command: " + cmdRaw);
        String word = line.split("\\s+", 2)[0].toLowerCase();   // the command word, before any args
        switch (word) {
            case "help":     dismissHelp(); showHelp(); return;                         // action: just open the panel
            case "compact":  runBuiltin(cmdRaw, () -> engineReady() ? vyom.compactConversation() : STARTING); return;
            case "system":   runBuiltin(cmdRaw, this::systemReport); return;
            case "faults":   runBuiltin(cmdRaw, this::faultReport);  return;
            case "tools":    runBuiltin(cmdRaw, this::toolsReport);  return;
            case "mind":     runBuiltin(cmdRaw, () -> engineReady() ? "Mind: " + vyom.mindSummary() : STARTING); return;
            case "clock":    runBuiltin(cmdRaw, () -> engineReady() ? vyom.runToolCommand("clock.now") : STARTING); return;
            // read-only status words the engine already answers (memory/skills/autonomy) and the context reset
            // (clear) — routed through the engine so the UI never re-implements their logic.
            case "memory":
            case "skills":
            case "autonomy":
            case "clear":    runBuiltin(cmdRaw, () -> engineReady() ? vyom.run(word) : STARTING); return;
            default: /* fall through to the tool runner */ break;
        }
        if (vyom == null) { openToolOutput(cmdRaw, "Engine is still starting — try again in a moment."); return; }
        new Thread(() -> {
            String out;
            try { out = vyom.runToolCommand(line); }
            catch (Throwable t) { out = "command failed: " + t; }
            final String result = out;
            Platform.runLater(() -> openToolOutput(cmdRaw, result));
        }, "slash-cmd").start();
    }

    private static final String STARTING = "Engine is still starting — try again in a moment.";
    private boolean engineReady(){ return vyom != null; }

    /** Run a built-in shortcut's body off the FX thread and show its text in the closable output window. */
    private void runBuiltin(String title, java.util.function.Supplier<String> body){
        new Thread(() -> {
            String out;
            try { out = body.get(); } catch (Throwable t) { out = "failed: " + t; }
            final String result = out;
            Platform.runLater(() -> openToolOutput(title, result));
        }, "slash-builtin").start();
    }

    /** /system — a compact status readout: health, mind, vision, the current brain/effort, and the fault count. */
    private String systemReport(){
        if (vyom == null) return "Engine is still starting…";
        StringBuilder sb = new StringBuilder("VYOM — system status\n\n");
        sb.append("Health  : ").append(vyom.healthSummary()).append("\n");
        sb.append("Mind    : ").append(vyom.mindSummary()).append("\n");
        sb.append("Vision  : ").append(vyom.netraSummary()).append("\n");
        sb.append("Brain   : ").append(vyom.brain()).append("      Effort : ").append(Vivek.effort().label()).append("\n");
        long fc = Fault.count();
        sb.append("Faults  : ").append(fc == 0 ? "none this run" : fc + " this run  (see /faults)");
        return sb.toString();
    }

    /** /faults — the recent diagnostics ring, so nothing fails silently. */
    private String faultReport(){
        java.util.List<String> f = Fault.recent(15);
        if (f.isEmpty()) return "Nothing has failed — no faults recorded this run.\n(Vyom logs real failures here so they never fail silently.)";
        StringBuilder sb = new StringBuilder("Recent faults (" + Fault.count() + " total this run — newest last):\n\n");
        for (String line : f) sb.append("• ").append(line).append("\n");
        return sb.toString().strip();
    }

    /** /tools — the complete live tool registry, grouped, each callable as  /<name> arg=value. */
    private String toolsReport(){
        java.util.LinkedHashMap<String, java.util.List<Tool>> grouped = groupedTools();
        int count = grouped.values().stream().mapToInt(java.util.List::size).sum();
        if (count == 0) return "Engine still starting… reopen in a moment.";
        StringBuilder sb = new StringBuilder("ALL TOOLS (" + count + ") — run any with  /<name> arg=value\n");
        for (var e : grouped.entrySet()){
            sb.append("\n").append(e.getKey()).append(":\n");
            for (Tool t : e.getValue()) sb.append("   ").append(t.name()).append("\n");
        }
        return sb.toString().strip();
    }

    /** A popup window showing a tool command's output, with a ✕ close button (Esc also closes). */
    private void openToolOutput(String cmdTitle, String output){
        if (fxLayer == null || fxLayer.getWidth() <= 0) return;
        dismissDetail();
        if (helpPanel != null) dismissHelp();

        Label title = new Label("⌘  " + cmdTitle);
        title.setStyle("-fx-font-size:13px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
        Label close = mono("✕", 14, BRIGHT);
        close.setCursor(Cursor.HAND); close.setOnMouseClicked(e -> { e.consume(); dismissHelp(); });
        HBox head = new HBox(10, title, spacer(), close);
        head.setAlignment(Pos.CENTER_LEFT);

        Label body = new Label(output == null || output.isBlank() ? "(no output)" : output);
        body.setWrapText(true);
        body.setMaxWidth(600);
        body.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";");
        ScrollPane sp = new ScrollPane(body);
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background:transparent;-fx-background-color:transparent;");
        sp.setPannable(true);
        sp.setPrefViewportHeight(340);
        sp.setMaxHeight(400);

        VBox content = new VBox(12, head, sp);
        content.setAlignment(Pos.TOP_LEFT);
        mountPanel(content, 640);
    }

    /**
     * Generic centered overlay (same amber glass frame as HELP), reused by Help, Sessions and Plugins. Stores
     * into {@code helpPanel} so Esc and dismissHelp() close whichever panel is open (only one at a time).
     */
    private void openPanel(String titleText, String subText, VBox body){
        if (fxLayer == null || fxLayer.getWidth() <= 0) return;
        dismissDetail();
        if (helpPanel != null) dismissHelp();

        Label title = new Label(titleText);
        title.setStyle("-fx-font-size:14px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
        Label sub = mono(subText, 9, DIM);
        Label close = mono("✕", 14, BRIGHT);
        close.setCursor(Cursor.HAND); close.setOnMouseClicked(e -> { e.consume(); dismissHelp(); });
        HBox head = new HBox(10, new VBox(1, title, sub), spacer(), close);
        head.setAlignment(Pos.CENTER_LEFT);

        ScrollPane sp = new ScrollPane(body);
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background:transparent;-fx-background-color:transparent;");
        sp.setPannable(true);
        sp.setPrefViewportHeight(420);
        sp.setMaxHeight(460);

        VBox content = new VBox(12, head, sp);
        content.setAlignment(Pos.TOP_LEFT);
        mountPanel(content, 560);
    }

    /** Frame a piece of content as the amber-glass overlay: centered, glowing, pop-in animation. Stored into
     *  {@code helpPanel} so Esc / dismissHelp / a ✕ close whichever overlay is open. Reused by openPanel and
     *  the nav-based Help panel. */
    private void mountPanel(Node content, double w){
        if (fxLayer == null || fxLayer.getWidth() <= 0) return;
        double pad = 18;
        StackPane frame = new StackPane(content);
        StackPane.setAlignment(content, Pos.TOP_LEFT);
        frame.setPadding(new Insets(pad));
        frame.setMaxWidth(w + 2 * pad); frame.setPrefWidth(w + 2 * pad);
        frame.setStyle("-fx-background-color:rgba(12,7,3,0.96);-fx-background-radius:16;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:16;");
        frame.setEffect(glow(34, 0.5));
        frame.setOpacity(0); frame.setScaleX(0.06); frame.setScaleY(0.06);
        frame.setOnMouseClicked(javafx.scene.input.MouseEvent::consume);   // clicks inside stay open
        double[] st = stageBounds();
        frame.setLayoutX((st[0] + st[1]) / 2); frame.setLayoutY((st[2] + st[3]) / 2);   // temp
        fxLayer.getChildren().add(frame);
        helpPanel = frame;

        Platform.runLater(() -> {
            if (helpPanel != frame) return;
            double[] s = stageBounds();
            double fw = frame.getWidth(), fh = frame.getHeight();
            double lx = Math.max(s[0], (s[0] + s[1]) / 2 - fw / 2);
            double ly = Math.max(s[2], (s[2] + s[3]) / 2 - fh / 2);
            frame.setLayoutX(lx); frame.setLayoutY(ly);
            Timeline expand = new Timeline(new KeyFrame(Duration.millis(220),
                new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            expand.play();
        });
    }

    // ============================ Sessions (multiple, switchable, resumable) ============================
    //
    // Each session is a folder <workspace>/sessions/<id>/ with:
    //   transcript.tsv - one "who \t escaped-text" line per bubble, to rebuild the chat on resume
    //   convo.dat      - the engine's conversation context (Conversation.export()), so resuming CONTINUES it
    // The current session's id is tracked in currentSessionId; switching saves the current one first.

    private static java.nio.file.Path sessionsDir(){ return java.nio.file.Path.of(AppDirs.workspace(), "sessions"); }

    /** Start a brand-new session: save the current one, clear the chat + engine context, begin fresh. */
    private void newSession(){
        saveCurrentSession();
        chat.getChildren().clear();
        sessionMsgs.clear();
        cmdHistory.clear(); histIdx = 0; histDraft = "";
        currentSessionId = newSessionId();
        if (vyom != null) new Thread(() -> { try { vyom.newSession(); } catch (Exception ignored) {} }, "new-session").start();
        log("— new session —");
        addMsg("VYOM", "New session started.");
    }

    private static String newSessionId(){
        return java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
             + "-" + Integer.toHexString((int) (System.nanoTime() & 0xffff));
    }

    /** Persist the current transcript AND the engine's conversation context under the current session id. */
    private void saveCurrentSession(){
        // gather the transcript (skip empty/streaming-blank bubbles)
        StringBuilder tsv = new StringBuilder();
        boolean any = false;
        for (Object[] m : sessionMsgs){
            String who = (String) m[0];
            String text = ((Label) m[1]).getText();
            if (text == null || text.isBlank()) continue;
            tsv.append(who).append('\t').append(escTsv(text)).append('\n');
            any = true;
        }
        if (!any) return;   // nothing worth saving
        if (currentSessionId == null) currentSessionId = newSessionId();
        try {
            java.nio.file.Path dir = sessionsDir().resolve(currentSessionId);
            java.nio.file.Files.createDirectories(dir);
            java.nio.file.Files.writeString(dir.resolve("transcript.tsv"), tsv.toString());
            if (vyom != null)
                java.nio.file.Files.writeString(dir.resolve("convo.dat"), vyom.exportConversation());
        } catch (Exception e){ log("couldn't save session: " + e.getMessage()); }
    }

    /** SESSIONS panel: every saved session, newest first; click one to RESUME it (transcript + context). */
    private void showSessions(){
        saveCurrentSession();   // so the live session shows up and is up to date in the list
        VBox body = new VBox(6);
        
        HBox header = new HBox(8, helpSectionTitle("SESSIONS  (click one to resume)"));
        header.setAlignment(Pos.CENTER_LEFT);
        
        Label clearOthers = miniPill("Clear Others");
        javafx.scene.control.Tooltip.install(clearOthers, new javafx.scene.control.Tooltip("Close all sessions except the current one"));
        HBox confirmBox = new HBox(8);
        confirmBox.setAlignment(Pos.CENTER_RIGHT);
        confirmBox.setVisible(false);
        confirmBox.setManaged(false);
        
        Label msg = mono("Warning: All other sessions will be closed.", 10, OFFRED);
        Label yes = miniPill("Yes, clear");
        yes.setStyle("-fx-font-family:"+MONO+";-fx-font-size:10px;-fx-text-fill:"+OFFRED+";-fx-border-color:"+OFFRED+";-fx-border-width:0.8;-fx-border-radius:4;-fx-padding:1 6 1 6;-fx-cursor:hand;-fx-background-color:transparent;");
        Label no = miniPill("Cancel");
        
        yes.setOnMouseClicked(ev -> {
            ev.consume();
            java.io.File[] toDelete = sessionsDir().toFile().listFiles(java.io.File::isDirectory);
            if (toDelete != null) {
                for (java.io.File f : toDelete) {
                    String id = f.getName();
                    if (!id.equals(currentSessionId)) {
                        try {
                            java.nio.file.Path pdir = f.toPath();
                            try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(pdir)){
                                walk.sorted(java.util.Comparator.reverseOrder())
                                    .forEach(p -> { try { java.nio.file.Files.deleteIfExists(p); } catch (Exception ignore) {} });
                            }
                            log("deleted session: " + id);
                        } catch (Exception ex) { log("couldn't delete session: " + ex.getMessage()); }
                    }
                }
                showSessions();
            }
        });
        
        no.setOnMouseClicked(ev -> {
            ev.consume();
            confirmBox.setVisible(false);
            confirmBox.setManaged(false);
            clearOthers.setVisible(true);
            clearOthers.setManaged(true);
        });
        
        confirmBox.getChildren().addAll(msg, no, yes);
        
        clearOthers.setOnMouseClicked(e -> {
            e.consume();
            clearOthers.setVisible(false);
            clearOthers.setManaged(false);
            confirmBox.setVisible(true);
            confirmBox.setManaged(true);
        });
        
        header.getChildren().addAll(spacer(), clearOthers, confirmBox);
        body.getChildren().add(header);

        java.util.List<java.io.File> dirs = new java.util.ArrayList<>();
        java.io.File[] arr = sessionsDir().toFile().listFiles(java.io.File::isDirectory);
        if (arr != null){
            dirs.addAll(java.util.Arrays.asList(arr));
            dirs.sort((a, b) -> Long.compare(sessionUpdated(b), sessionUpdated(a)));
        }
        if (dirs.isEmpty())
            body.getChildren().add(helpLine("No sessions yet. Chat, then press + above the transcript to start another — each is saved and can be resumed here."));
        for (java.io.File d : dirs){
            String id = d.getName();
            boolean current = id.equals(currentSessionId);
            String[] meta = sessionMeta(d);   // {title, msgCount, preview}
            String when = new java.text.SimpleDateFormat("MMM d · HH:mm").format(new java.util.Date(sessionUpdated(d)));

            Label title = new Label(meta[0]);
            title.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
            title.setMaxWidth(360);
            Label sub = mono(meta[1] + " msg" + (meta[1].equals("1") ? "" : "s") + "  ·  " + when, 9, DIM);
            VBox mid = new VBox(2, title, sub);
            if (!meta[2].isEmpty()){
                Label prev = new Label(meta[2]);
                prev.setWrapText(true); prev.setMaxWidth(360);
                prev.setStyle("-fx-font-size:9.5px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";-fx-opacity:0.8;");
                mid.getChildren().add(prev);
            }
            HBox.setHgrow(mid, Priority.ALWAYS);

            VBox right = new VBox(6);
            right.setAlignment(Pos.CENTER_RIGHT);
            if (current) right.getChildren().add(panelChip("current", OKGRN));
            Label del = mono("✕", 12, DIM);
            del.setCursor(Cursor.HAND);
            javafx.scene.control.Tooltip.install(del, new javafx.scene.control.Tooltip("Delete this session"));
            del.setOnMouseEntered(e -> del.setTextFill(Color.web(OFFRED)));
            del.setOnMouseExited (e -> del.setTextFill(Color.web(DIM)));
            del.setOnMouseClicked(e -> { e.consume(); deleteSession(id, current); });
            right.getChildren().add(del);

            HBox card = glassRow(current);
            card.getChildren().addAll(panelBadge("💬"), mid, spacer(), right);
            card.setCursor(Cursor.HAND);
            javafx.scene.control.Tooltip.install(card, new javafx.scene.control.Tooltip(current ? "Current session" : "Click to resume this session"));
            card.setOnMouseClicked(e -> { e.consume(); if (!current) openSession(id); else dismissHelp(); });
            body.getChildren().add(card);
        }
        openPanel("VYOM · SESSIONS", dirs.size() + " session" + (dirs.size() == 1 ? "" : "s") + " · click to resume · ✕ to delete · Esc to close", body);
    }

    /** {title, message-count, last-message preview} for a session folder, read from its transcript. */
    private static String[] sessionMeta(java.io.File dir){
        String title = dir.getName(), preview = ""; int count = 0;
        try {
            String firstUser = null, last = null;
            for (String line : java.nio.file.Files.readAllLines(dir.toPath().resolve("transcript.tsv"))){
                int t = line.indexOf('\t'); if (t <= 0) continue;
                String who = line.substring(0, t);
                String text = unescTsv(line.substring(t + 1)).replace('\n', ' ').strip();
                if (text.isEmpty()) continue;
                count++;
                if (firstUser == null && "YASH".equals(who)) firstUser = text;
                last = ("YASH".equals(who) ? "You: " : "Vyom: ") + text;
            }
            if (firstUser != null) title = firstUser;
            if (last != null) preview = last;
        } catch (Exception ignored) {}
        if (title.length() > 46) title = title.substring(0, 44) + "…";
        if (preview.length() > 72) preview = preview.substring(0, 70) + "…";
        return new String[]{ title, String.valueOf(count), preview };
    }

    /** Delete a saved session (its folder). If it's the one open now, detach so it isn't re-saved. */
    private void deleteSession(String id, boolean current){
        try {
            java.nio.file.Path dir = sessionsDir().resolve(id);
            if (java.nio.file.Files.exists(dir)){
                try (java.util.stream.Stream<java.nio.file.Path> walk = java.nio.file.Files.walk(dir)){
                    walk.sorted(java.util.Comparator.reverseOrder())
                        .forEach(p -> { try { java.nio.file.Files.deleteIfExists(p); } catch (Exception ignore) {} });
                }
            }
            if (current){
                // deleting the OPEN session = close it: clear the chat + engine context so it isn't re-saved.
                currentSessionId = null;
                chat.getChildren().clear();
                sessionMsgs.clear();
                cmdHistory.clear(); histIdx = 0; histDraft = "";
                if (vyom != null) new Thread(() -> { try { vyom.newSession(); } catch (Exception ignored) {} }, "close-session").start();
            }
            log("deleted session: " + id);
        } catch (Exception e){ log("couldn't delete session: " + e.getMessage()); }
        showSessions();   // refresh the list in place
    }

    /** RESUME a session: save the current one, rebuild its transcript, and load its context into the engine. */
    private void openSession(String id){
        saveCurrentSession();
        try {
            java.nio.file.Path dir = sessionsDir().resolve(id);
            java.util.List<String> lines = java.nio.file.Files.exists(dir.resolve("transcript.tsv"))
                ? java.nio.file.Files.readAllLines(dir.resolve("transcript.tsv")) : java.util.List.of();
            String convo = java.nio.file.Files.exists(dir.resolve("convo.dat"))
                ? java.nio.file.Files.readString(dir.resolve("convo.dat")) : "";

            chat.getChildren().clear();
            sessionMsgs.clear();
            cmdHistory.clear(); histIdx = 0; histDraft = "";
            for (String line : lines){
                int t = line.indexOf('\t');
                if (t <= 0) continue;
                String who = line.substring(0, t);
                String text = unescTsv(line.substring(t + 1));
                addMsg(who, text);
                if ("YASH".equals(who)) cmdHistory.add(text);
            }
            histIdx = cmdHistory.size();
            currentSessionId = id;
            final String cv = convo;
            if (vyom != null) new Thread(() -> { try { vyom.loadConversation(cv); } catch (Exception ignored) {} }, "load-session").start();
            log("resumed session: " + sessionTitle(dir.toFile()));
            dismissHelp();
        } catch (Exception e){ log("couldn't resume session: " + e.getMessage()); }
    }

    /** the first user line of a session, as its display title (falls back to the id). */
    private static String sessionTitle(java.io.File dir){
        try {
            for (String line : java.nio.file.Files.readAllLines(dir.toPath().resolve("transcript.tsv"))){
                int t = line.indexOf('\t');
                if (t > 0 && "YASH".equals(line.substring(0, t))){
                    String s = unescTsv(line.substring(t + 1)).replace('\n', ' ').strip();
                    return s.length() > 48 ? s.substring(0, 46) + "…" : s;
                }
            }
        } catch (Exception ignored) {}
        return dir.getName();
    }

    private static long sessionUpdated(java.io.File dir){
        java.io.File tsv = new java.io.File(dir, "transcript.tsv");
        return tsv.exists() ? tsv.lastModified() : dir.lastModified();
    }

    private static String escTsv(String s){ return s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n"); }
    private static String unescTsv(String s){
        StringBuilder o = new StringBuilder();
        for (int i = 0; i < s.length(); i++){
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()){ char n = s.charAt(++i); o.append(n == 't' ? '\t' : n == 'n' ? '\n' : n); }
            else o.append(c);
        }
        return o.toString();
    }

    /** PLUGINS panel: the no-code manager (add/edit/remove/enable-disable shell + http plugins) plus the
     *  read-only list of native jar and self-authored tools loaded this run. */
    private void showPlugins(){
        VBox body = new VBox(6);
        java.util.List<PluginSpec> specs = (vyom != null) ? vyom.pluginSpecs() : java.util.List.of();
        java.util.List<String> pl = (vyom != null) ? vyom.plugins() : java.util.List.of();
        java.util.List<String> ext = new java.util.ArrayList<>();   // jar + self only (no-code come from specs)
        for (String p : pl) if (p.startsWith("jar:") || p.startsWith("self:")) ext.add(p);

        java.util.Map<String, Tool> byName = new java.util.HashMap<>();
        if (vyom != null) for (Tool t : vyom.tools()) byName.put(t.name(), t);

        int total = specs.size() + ext.size();
        body.getChildren().add(helpSectionTitle("PLUGINS  (" + total + ")"));

        // Action row: author a no-code plugin (shell/http, no rebuild), or drop in a native jar.
        Label newBtn = miniPill("＋  New plugin");
        javafx.scene.control.Tooltip.install(newBtn, new javafx.scene.control.Tooltip(
            "Create a no-code tool — a Shell command or an HTTP request. No Java, no rebuild."));
        newBtn.setOnMouseClicked(ev -> { ev.consume(); pluginForm(null); });
        Label addBtn = miniPill("＋  Add plugin (.jar)");
        javafx.scene.control.Tooltip.install(addBtn, new javafx.scene.control.Tooltip(
            "Load a plugin jar (with its own Tools) into Vyom now — no rebuild.\n"
            + "It runs in-process with Vyom's privileges, so only add jars you trust."));
        addBtn.setOnMouseClicked(ev -> { ev.consume(); addPluginFlow(); });
        HBox addRow = new HBox(8, newBtn, addBtn); addRow.setAlignment(Pos.CENTER_LEFT);
        addRow.setPadding(new Insets(0, 0, 4, 0));
        body.getChildren().add(addRow);

        if (total == 0){
            body.getChildren().add(helpLine("No plugins yet. Make a no-code Shell/HTTP tool with ＋ New plugin, drop a "
                + ".jar, or just ask Vyom to make a tool for itself — e.g. \"make yourself a tool that…\" (tool.create)."));
        }

        // --- no-code plugins: editable cards ---
        if (!specs.isEmpty()) body.getChildren().add(helpSubhead("No-code  ·  shell + http"));
        for (PluginSpec s : specs) body.getChildren().add(pluginCard(s));

        // --- native jar + self-authored: read-only ---
        if (!ext.isEmpty()) body.getChildren().add(helpSubhead("Native & self-authored"));
        for (String p : ext){
            String kind = "PLUGIN", glyph = "🧩", nm = p, chipColor = AMBER;
            if (p.startsWith("self:")) { kind = "SELF"; glyph = "🛠"; nm = p.substring(5); chipColor = OKGRN; }
            else if (p.startsWith("jar:")) { kind = "JAR"; glyph = "📦"; nm = p.substring(4); chipColor = BRIGHT; }

            Tool t = byName.get(nm);
            Label name = new Label(nm);
            name.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
            HBox titleRow = new HBox(8, name, panelChip(kind, chipColor));
            titleRow.setAlignment(Pos.CENTER_LEFT);
            VBox mid = new VBox(2, titleRow);
            String desc = (t != null && t.description() != null) ? t.description() : "a loaded plugin tool";
            Label d = new Label(desc);
            d.setWrapText(true); d.setMaxWidth(370);
            d.setStyle("-fx-font-size:9.5px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";-fx-opacity:0.85;");
            mid.getChildren().add(d);
            HBox.setHgrow(mid, Priority.ALWAYS);

            HBox card = glassRow(false);
            card.getChildren().add(panelBadge(glyph));
            card.getChildren().add(mid);
            if (t != null){
                card.getChildren().add(spacer());
                card.getChildren().add(riskDot(t.risk()));
            }
            body.getChildren().add(card);
        }
        openPanel("VYOM · PLUGINS", total + " plugin" + (total == 1 ? "" : "s") + " · Esc to close", body);
    }

    /** A risk indicator dot (green=safe, amber=write, red=dangerous) with a tooltip. */
    private VBox riskDot(Tool.Risk r){
        String rc = r == Tool.Risk.SAFE ? OKGRN : r == Tool.Risk.WRITE ? AMBER : OFFRED;
        Circle dot = new Circle(4); dot.setFill(Color.web(rc)); dot.setEffect(glow(6, 0.7));
        VBox box = new VBox(dot); box.setAlignment(Pos.CENTER);
        javafx.scene.control.Tooltip.install(box, new javafx.scene.control.Tooltip(r.toString().toLowerCase()));
        return box;
    }

    /** One editable card for a no-code plugin: name + kind + description, a risk dot, and On/Off · Edit · Remove. */
    private HBox pluginCard(PluginSpec s){
        boolean http = s.kind == PluginSpec.Kind.HTTP;
        Label name = new Label(s.name);
        name.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;"
            + (s.enabled ? "" : "-fx-opacity:0.55;"));
        HBox titleRow = new HBox(8, name, panelChip(http ? "HTTP" : "SHELL", http ? BRIGHT : AMBER));
        if (!s.enabled) titleRow.getChildren().add(panelChip("OFF", DIM));
        titleRow.setAlignment(Pos.CENTER_LEFT);

        String desc = !s.description.isBlank() ? s.description : (http ? s.method + " " + s.url : s.cmd);
        Label d = new Label(desc);
        d.setWrapText(true); d.setMaxWidth(250);
        d.setStyle("-fx-font-size:9.5px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";-fx-opacity:0.85;");
        VBox mid = new VBox(2, titleRow, d);
        HBox.setHgrow(mid, Priority.ALWAYS);

        Label toggle = miniPill(s.enabled ? "On" : "Off");
        javafx.scene.control.Tooltip.install(toggle, new javafx.scene.control.Tooltip(s.enabled ? "enabled — click to turn off" : "disabled — click to turn on"));
        toggle.setOnMouseClicked(e -> { e.consume();
            String err = vyom.setPluginEnabled(s.name, !s.enabled);
            if (err != null) log("plugin: " + err);
            showPlugins();
        });
        Label edit = miniPill("Edit");
        edit.setOnMouseClicked(e -> { e.consume(); pluginForm(s); });
        Label del = miniPill("Remove");
        final boolean[] armed = { false };
        del.setOnMouseClicked(e -> { e.consume();
            if (!armed[0]) { armed[0] = true; del.setText("Confirm?"); return; }
            String err = vyom.removePlugin(s.name);
            if (err != null) log("plugin: " + err);
            showPlugins();
        });
        HBox ctl = new HBox(6, toggle, edit, del); ctl.setAlignment(Pos.CENTER_RIGHT);

        HBox card = glassRow(false);
        card.getChildren().addAll(panelBadge(http ? "🌐" : "⚡"), mid, spacer(), riskDot(s.risk), ctl);
        return card;
    }

    /** Add-plugin flow: pick a .jar in a native chooser, install + hot-load it, then refresh the panel so the
     *  newly added tools show up immediately. No rebuild, no restart. */
    private void addPluginFlow(){
        if (vyom == null) { log("plugin: engine not ready yet"); return; }
        javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
        fc.setTitle("Add a Vyom plugin (.jar)");
        fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Vyom plugin jar", "*.jar"));
        java.io.File jar = fc.showOpenDialog(stage);
        if (jar == null) return;   // user cancelled
        String result = vyom.installPlugin(jar);
        log("plugin: " + result);
        showPlugins();   // rebuild + re-mount the panel so an added tool appears at once
    }

    /**
     * The no-code plugin authoring form (New or Edit). A type toggle (SHELL/HTTP) swaps the relevant fields;
     * {@code {arg}} placeholders in the command / url / headers / body are surfaced live as the tool's arguments;
     * risk gates every later use. Saving persists to disk and updates the live registry with no rebuild.
     */
    private void pluginForm(PluginSpec existing){
        if (vyom == null){ log("plugin: engine not ready yet"); return; }
        boolean editing = existing != null;

        final String[] type   = { editing && existing.kind == PluginSpec.Kind.HTTP ? "HTTP" : "SHELL" };
        final String[] method = { editing ? existing.method : "GET" };
        final String[] risk   = { editing ? existing.risk.toString() : "WRITE" };

        TextField nameF = pluginField("weather.now", editing ? existing.name : "");
        if (editing) { nameF.setEditable(false); nameF.setStyle(nameF.getStyle() + "-fx-opacity:0.6;"); }
        TextField descF = pluginField("what it does (shown on hover in the tool list)", editing ? existing.description : "");
        TextField cmdF  = pluginField("shell command with {arg} holes — e.g. ping -c 3 {host}",
                              editing && existing.kind == PluginSpec.Kind.SHELL ? existing.cmd : "");
        TextField urlF  = pluginField("https://api.example.com/{arg}",
                              editing && existing.kind == PluginSpec.Kind.HTTP ? existing.url : "");
        TextField hdrF  = pluginField("headers, optional — 'K: V; K2: V2'",
                              editing && existing.kind == PluginSpec.Kind.HTTP ? existing.headers : "");
        TextArea  bodyF = new TextArea(editing && existing.kind == PluginSpec.Kind.HTTP ? existing.body : "");
        bodyF.setPromptText("request body, optional ({arg} allowed)");
        bodyF.setPrefRowCount(3); bodyF.setWrapText(true);
        bodyF.setStyle("-fx-control-inner-background:#140a04;-fx-background-color:#140a04;-fx-text-fill:"+BRIGHT+";"
                     + "-fx-font-family:"+MONO+";-fx-font-size:11px;-fx-border-color:"+STROKE+";-fx-border-radius:8;-fx-background-radius:8;");

        Label argHint = mono("", 9.5, DIM);
        Label err = mono("", 10, OFFRED); err.setWrapText(true); err.setManaged(false); err.setVisible(false);

        Runnable recompute = () -> {
            PluginSpec draft = buildDraft(type[0], nameF.getText(), risk[0], method[0], descF, cmdF, urlF, hdrF, bodyF);
            var as = draft.args();
            argHint.setText(as.isEmpty() ? "no {arg} placeholders yet — this tool takes no arguments"
                                         : "arguments: " + String.join(", ", as));
        };
        cmdF.textProperty().addListener((o,a,b) -> recompute.run());
        urlF.textProperty().addListener((o,a,b) -> recompute.run());
        hdrF.textProperty().addListener((o,a,b) -> recompute.run());
        bodyF.textProperty().addListener((o,a,b) -> recompute.run());

        VBox shellBox = new VBox(6, fieldLabel("Command"), cmdF);
        HBox methodRow = segSelect(new String[]{"GET","POST","PUT","PATCH","DELETE"}, method, recompute);
        VBox httpBox = new VBox(6, fieldLabel("Method"), methodRow, fieldLabel("URL"), urlF,
                                   fieldLabel("Headers"), hdrF, fieldLabel("Body"), bodyF);
        shellBox.managedProperty().bind(shellBox.visibleProperty());
        httpBox.managedProperty().bind(httpBox.visibleProperty());
        Runnable applyType = () -> {
            boolean http = "HTTP".equals(type[0]);
            shellBox.setVisible(!http); httpBox.setVisible(http);
            recompute.run();
        };

        HBox typeRow = segSelect(new String[]{"SHELL","HTTP"}, type, applyType);
        HBox riskRow = segSelect(new String[]{"SAFE","WRITE","DANGEROUS"}, risk, null);

        Label save = miniPill(editing ? "Save changes" : "Create plugin");
        save.setOnMouseClicked(e -> { e.consume();
            PluginSpec spec = buildDraft(type[0], nameF.getText(), risk[0], method[0], descF, cmdF, urlF, hdrF, bodyF)
                                  .withEnabled(!editing || existing.enabled);
            String problem = vyom.savePlugin(spec);
            if (problem != null){ err.setText("✕ " + problem); err.setManaged(true); err.setVisible(true); return; }
            log("plugin: saved '" + spec.name + "'");
            showPlugins();
        });
        Label cancel = miniPill("Cancel");
        cancel.setOnMouseClicked(e -> { e.consume(); showPlugins(); });
        HBox btns = new HBox(8, save, cancel); btns.setAlignment(Pos.CENTER_LEFT); btns.setPadding(new Insets(8,0,0,0));

        Label title = new Label(editing ? "Edit plugin · " + existing.name : "New plugin");
        title.setStyle("-fx-font-size:14px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
        Label sub = mono("no-code · shell or http · live, no rebuild", 9, DIM);
        Label close = mono("✕", 14, BRIGHT); close.setCursor(Cursor.HAND);
        close.setOnMouseClicked(e -> { e.consume(); showPlugins(); });
        HBox head = new HBox(10, new VBox(1, title, sub), spacer(), close); head.setAlignment(Pos.CENTER_LEFT);

        VBox form = new VBox(7,
            fieldLabel("Type"), typeRow,
            fieldLabel("Name  (lowercase id, e.g. weather.now)"), nameF,
            fieldLabel("Description"), descF,
            fieldLabel("Risk — gates every use"), riskRow,
            shellBox, httpBox,
            argHint, err, btns);

        ScrollPane sp = transparentScroll(form);
        sp.setPrefViewportHeight(440); sp.setMaxHeight(470);
        VBox content = new VBox(12, head, sp);
        applyType.run();     // initial field visibility
        recompute.run();
        mountPanel(content, 540);
    }

    /** Build a spec straight from the form fields (no validation — savePlugin validates). Name is lowercased. */
    private PluginSpec buildDraft(String type, String name, String risk, String method,
                                  TextField descF, TextField cmdF, TextField urlF, TextField hdrF, TextArea bodyF){
        Tool.Risk r; try { r = Tool.Risk.valueOf(risk); } catch (Exception e) { r = Tool.Risk.WRITE; }
        String nm = name == null ? "" : name.strip().toLowerCase();
        if ("HTTP".equals(type))
            return PluginSpec.http(nm, r, true, descF.getText(), method, urlF.getText(), hdrF.getText(), bodyF.getText());
        return PluginSpec.shell(nm, r, true, descF.getText(), cmdF.getText());
    }

    /** A small dim caption above a form field. */
    private Label fieldLabel(String t){
        Label l = new Label(t);
        l.setStyle("-fx-font-size:9px;-fx-font-family:"+MONO+";-fx-text-fill:"+DIM+";-fx-padding:2 0 0 0;");
        return l;
    }

    /** A themed single-line text field for the plugin form. */
    private TextField pluginField(String prompt, String value){
        TextField f = new TextField(value == null ? "" : value);
        f.setPromptText(prompt);
        f.setStyle("-fx-control-inner-background:#140a04;-fx-background-color:#140a04;-fx-text-fill:"+BRIGHT+";"
                 + "-fx-font-family:"+MONO+";-fx-font-size:11px;-fx-border-color:"+STROKE+";-fx-border-radius:8;"
                 + "-fx-background-radius:8;-fx-padding:6 9;");
        return f;
    }

    /** A segmented pill selector. Writes the chosen option into {@code sel[0]} and runs {@code onChange} (if any). */
    private HBox segSelect(String[] opts, String[] sel, Runnable onChange){
        HBox row = new HBox(6); row.setAlignment(Pos.CENTER_LEFT);
        java.util.List<Label> labels = new java.util.ArrayList<>();
        for (String o : opts){
            Label l = new Label(o);
            l.setStyle(segStyle(o.equals(sel[0])));
            l.setOnMouseClicked(e -> { e.consume();
                sel[0] = o;
                for (Label x : labels) x.setStyle(segStyle(x.getText().equals(o)));
                if (onChange != null) onChange.run();
            });
            labels.add(l);
            row.getChildren().add(l);
        }
        return row;
    }
    private String segStyle(boolean on){
        return "-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-padding:4 12;-fx-background-radius:10;-fx-border-radius:10;"
             + "-fx-border-width:1;-fx-cursor:hand;"
             + (on ? "-fx-text-fill:#12100c;-fx-background-color:"+AMBER+";-fx-border-color:"+AMBER+";-fx-font-weight:bold;"
                   : "-fx-text-fill:"+INK+";-fx-background-color:rgba(240,144,46,0.06);-fx-border-color:"+STROKE+";");
    }

    /** COMMANDS section: curated groups of the key voice/text commands Vyom understands. */
    private Node helpCommandsSection(){
        VBox box = new VBox(6);
        box.getChildren().add(helpSectionTitle("COMMANDS  (say “Hey Vyom …” or type)"));
        String[][] groups = {
            { "Web & cockpit",
                "golden eye  /  gods eye  — open the Golden Gods Eye cockpit",
                "web <url>  /  open <url>  — open a page in the Chromium engine",
                "sandbox <url>  — view a suspicious page safely (scripts off)",
                "check this link <url>  — scan a link for phishing/malware" },
            { "Media",
                "play <file/video>  — play a local or YouTube video in a frame",
                "show <image/photo>  — display an image; “wallpaper”, “selfie”…",
                "latest videos of <name>  — pull recent YouTube uploads" },
            { "Info",
                "what time  /  what's the date  — clock & calendar",
                "read my screen  — OCR + describe what's on screen" },
            { "Security (Kali)",
                "crack <target>  — handshake/hash crack (evil-twin, wordlist…)",
                "lab portal  — spin up the captive-portal lab" },
            { "System",
                "/<tool> arg=value  — run a tool directly; its output opens in a window",
                "tools · skills · autonomy · faults · memory  — status readouts",
                "remember <x>  /  forget <x>  /  clear  — memory & reset",
                "help  /  commands  — open this panel",
                "LOCAL · KALI · PHONE chips — open a terminal on that machine" },
        };
        for (String[] g : groups){
            box.getChildren().add(helpSubhead(g[0]));
            for (int i = 1; i < g.length; i++) box.getChildren().add(helpLine(g[i]));
        }
        // Slash shortcuts — the "/" button beside BRAIN opens these; each is also typeable. Generated from the
        // same list the dropdown uses, so the two never drift apart.
        box.getChildren().add(helpSubhead("Slash shortcuts  (the “/” button — “/” required)"));
        for (String[] sc : SLASH_SHORTCUTS) box.getChildren().add(helpLine(sc[0] + "  — " + sc[1]));
        return box;
    }

    /** SHORTCUTS section: keyboard + mouse gestures across the HUD. */
    private Node helpShortcutsSection(){
        VBox box = new VBox(6);
        box.getChildren().add(helpSectionTitle("SHORTCUTS  (keyboard & mouse)"));
        String[][] groups = {
            { "Typing",
                "Enter  — send the command",
                "↑ / ↓  — walk back / forward through command history",
                "Esc  — stop the running task (or close this panel)" },
            { "Voice",
                "“Hey Vyom”  — wake by voice, then speak",
                "SPEAK  — tap to talk once",
                "WAKE ON / OFF  — toggle the “Hey Vyom” listener",
                "VOICE ON / OFF  — mute / unmute Vyom's spoken replies" },
            { "Running a task",
                "⏹ (inside the box)  — stop the current task",
                "STOP  — appears while working; halts immediately" },
            { "The HUD",
                "Click an agent orb  — open its live detail",
                "Tap a quick-action chip  — run it",
                "Right-click a quick-action  — remove it   (＋ adds your own)",
                "Drag files onto the window  — attach to the next command",
                "＋ (left of the box)  — pick files to attach" },
            { "Settings (below the box)",
                "EFFORT  — how hard Vyom thinks: QUICK · AUTO · DEEP · MAX",
                "BRAIN  — AUTO (best cloud brain) vs LOCAL (fully on-device)" },
        };
        for (String[] g : groups){
            box.getChildren().add(helpSubhead(g[0]));
            for (int i = 1; i < g.length; i++) box.getChildren().add(helpLine(g[i]));
        }
        return box;
    }

    /** AUTO-APPROVED section: tools the user chose "always allow" for, each with a ✕ to start asking again.
     *  Returns null when there are none (so the section is hidden). */
    private Node helpAutoApprovedSection(){
        java.util.Set<String> allowed = (vyom != null) ? vyom.alwaysAllowedTools() : java.util.Set.of();
        if (allowed.isEmpty()) return null;
        VBox box = new VBox(6);
        box.getChildren().add(helpSectionTitle("AUTO-APPROVED  (won't ask before running)"));
        java.util.List<String> names = new java.util.ArrayList<>(allowed);
        java.util.Collections.sort(names);
        for (String n : names){
            Label name = mono("  " + n, 11, INK);
            HBox.setHgrow(name, Priority.ALWAYS);
            Label revoke = mono("ask again ✕", 9, DIM);
            revoke.setCursor(Cursor.HAND);
            revoke.setOnMouseEntered(e -> revoke.setTextFill(Color.web(OFFRED)));
            revoke.setOnMouseExited (e -> revoke.setTextFill(Color.web(DIM)));
            revoke.setOnMouseClicked(e -> { e.consume(); if (vyom != null) vyom.revokeAlways(n); log("will ask again for: " + n);
                Platform.runLater(() -> { dismissHelp(); showHelp(); }); });
            HBox row = new HBox(8, name, spacer(), revoke);
            row.setAlignment(Pos.CENTER_LEFT);
            box.getChildren().add(row);
        }
        return box;
    }

    /** ALL TOOLS section: the COMPLETE, auto-generated capability list, straight from the live registry, so
     *  every tool - including plugins and self-authored tools added later - is always shown and nothing is
     *  hidden from the user. Grouped for readability; a colored dot encodes each tool's permission level. */
    private Node helpAllToolsSection(){
        VBox box = new VBox(6);
        java.util.LinkedHashMap<String, java.util.List<Tool>> grouped = groupedTools();
        int count = grouped.values().stream().mapToInt(java.util.List::size).sum();
        box.getChildren().add(helpSectionTitle("ALL TOOLS  (" + count + " — everything Vyom can do)"));
        if (count == 0){
            box.getChildren().add(helpLine("engine still starting… reopen this panel in a moment."));
            return box;
        }
        // legend for the permission dots
        HBox legend = new HBox(14, riskKey(OKGRN, "safe"), riskKey(AMBER, "writes / changes"), riskKey(OFFRED, "powerful · asks first"));
        legend.setAlignment(Pos.CENTER_LEFT); legend.setPadding(new Insets(0,0,2,4));
        box.getChildren().add(legend);
        for (var e : grouped.entrySet()){
            box.getChildren().add(helpSubhead(e.getKey()));
            for (Tool t : e.getValue()) box.getChildren().add(toolLine(t));
        }
        return box;
    }

    /**
     * Group EVERY live tool into ordered, readable categories - the single source of truth shared by the HUD
     * HELP panel and the native macOS Tools menu, so both always show the same complete set. A tool lands in
     * the FIRST category whose prefix ("web.") or exact name ("git") it matches; anything unmatched falls into
     * "More", so a future or plugin tool is always surfaced, never silently dropped. Empty groups are removed.
     */
    private java.util.LinkedHashMap<String, java.util.List<Tool>> groupedTools(){
        String[][] cats = {
            {"Files & data",      "fs.", "doc.create", "download", "backup", "sync", "disk.free", "sys.stat", "checkpoint", "clip"},
            {"Web & network",     "web.", "link.check", "http.request", "ws", "tls", "oauth"},
            {"Media & screen",    "image.", "photo.", "video.", "youtube.", "media.", "screenshot", "screen.read"},
            {"Dev & code",        "code", "git", "docker", "shell.run", "console.run", "gh."},
            {"System & Mac",      "app.", "ui", "mac", "clock.now", "notify.send", "a11y", "input", "schedule", "watch", "calendar", "reminders", "timeline"},
            {"Comms",             "mail.", "people"},
            {"Security & crypto", "crypto."},
            {"AI & extend",       "ask", "agent.run", "mcp.", "skill.", "tool.create", "echo.say"},
        };
        java.util.LinkedHashMap<String, java.util.List<Tool>> byCat = new java.util.LinkedHashMap<>();
        for (String[] c : cats) byCat.put(c[0], new java.util.ArrayList<>());
        byCat.put("More", new java.util.ArrayList<>());
        java.util.List<Tool> tools = (vyom != null) ? vyom.tools() : java.util.List.of();
        java.util.List<Tool> sorted = new java.util.ArrayList<>(tools);
        sorted.sort(java.util.Comparator.comparing(Tool::name));
        for (Tool t : sorted){
            String name = t.name(); String bucket = "More";
            outer:
            for (String[] c : cats)
                for (int i = 1; i < c.length; i++)
                    if (name.equals(c[i]) || (c[i].endsWith(".") && name.startsWith(c[i]))) { bucket = c[0]; break outer; }
            byCat.get(bucket).add(t);
        }
        byCat.values().removeIf(java.util.List::isEmpty);
        return byCat;
    }

    /** one tool row in the ALL TOOLS list: [permission dot] name … plain-English description. */
    private Node toolLine(Tool t){
        String rc = t.risk() == Tool.Risk.SAFE ? OKGRN : t.risk() == Tool.Risk.WRITE ? AMBER : OFFRED;
        Circle dot = new Circle(3.5); dot.setFill(Color.web(rc)); dot.setEffect(glow(6, 0.7));
        Label name = mono(t.name(), 10, BRIGHT);
        HBox namebox = new HBox(6, dot, name);
        namebox.setAlignment(Pos.CENTER_LEFT); namebox.setMinWidth(148); namebox.setPrefWidth(148);
        Label d = new Label(t.description() == null ? "" : t.description());
        d.setWrapText(true); d.setMaxWidth(378);
        d.setStyle("-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";");
        HBox row = new HBox(8, namebox, d);
        row.setAlignment(Pos.CENTER_LEFT); row.setPadding(new Insets(2, 0, 2, 4));
        return row;
    }

    /** a small "[dot] label" chip for the permission-level legend. */
    private HBox riskKey(String color, String label){
        Circle c = new Circle(3.5); c.setFill(Color.web(color)); c.setEffect(glow(6, 0.7));
        HBox h = new HBox(5, c, mono(label, 9, DIM)); h.setAlignment(Pos.CENTER_LEFT);
        return h;
    }

    /** SERVERS section: live status + Start/Stop for each background server. */
    private Node helpServersSection(){
        VBox box = new VBox(8);
        box.getChildren().add(helpSectionTitle("SERVERS  (start / stop)"));
        // Background learning: keep Vyom gathering + consolidating knowledge even with the app closed, until
        // turned off or the Mac shuts down. Start installs a login agent (headless VyomLearn); Stop removes it.
        box.getChildren().add(serverRow("Background learning  (learn 24/7, even app-closed)",
            BackgroundLearning::enabled,
            () -> BackgroundLearning.setEnabled(true),
            () -> BackgroundLearning.setEnabled(false)));
        box.getChildren().add(serverRow("Ollama  (local LLM)",
            () -> ollama.isUp(),
            () -> Lifecycle.start("ollama"),
            () -> Lifecycle.stop("ollama")));
        box.getChildren().add(serverRow("Golden Eye  (npm dev server)",
            GoldenEye::isRunning,
            () -> Lifecycle.start("golden-eye"),
            () -> Lifecycle.stop("golden-eye")));
        box.getChildren().add(helpLine("Chromium engine: " + (Chromium.get().ready() ? "ready" : "loads on first web.open (~150MB)")));
        box.getChildren().add(helpLine("Voice (Whisper · Kokoro · Vaani): tied to the app; quit Vyom to stop."));
        return box;
    }

    /** One server row: [dot] name … status  [▶ start] [■ stop]. Actions run off-thread. */
    private HBox serverRow(String name, java.util.function.BooleanSupplier up,
                           Runnable start, Runnable stop){
        Circle sdot = new Circle(4);
        Label nlbl = mono(name, 11, INK);
        Label status = mono("…", 9, DIM);
        Label startBtn = mono("▶ start", 10, OKGRN);
        Label stopBtn  = mono("■ stop", 10, OFFRED);
        startBtn.setCursor(Cursor.HAND); stopBtn.setCursor(Cursor.HAND);
        String btnBase = "-fx-font-family:"+MONO+";-fx-font-size:10px;-fx-padding:3 9;-fx-background-radius:9;-fx-border-radius:9;-fx-cursor:hand;";
        startBtn.setStyle(btnBase+"-fx-text-fill:"+OKGRN+";-fx-border-color:rgba(87,227,137,0.5);");
        stopBtn.setStyle(btnBase+"-fx-text-fill:"+OFFRED+";-fx-border-color:rgba(224,96,58,0.5);");

        Runnable refresh = () -> new Thread(() -> {
            boolean isUp = false; try { isUp = up.getAsBoolean(); } catch (Exception ignored) {}
            final boolean u = isUp;
            Platform.runLater(() -> {
                sdot.setFill(Color.web(u ? OKGRN : OFFRED)); sdot.setEffect(glow(8, 0.7));
                status.setText(u ? "running" : "stopped");
                status.setTextFill(Color.web(u ? OKGRN : DIM));
            });
        }, "srv-refresh").start();
        refresh.run();

        startBtn.setOnMouseClicked(e -> { e.consume(); status.setText("starting…"); status.setTextFill(Color.web(BRIGHT));
            new Thread(() -> { try { start.run(); } catch (Exception ignored) {} refresh.run(); }, "srv-start").start(); });
        stopBtn.setOnMouseClicked(e -> { e.consume(); status.setText("stopping…"); status.setTextFill(Color.web(BRIGHT));
            new Thread(() -> { try { stop.run(); } catch (Exception ignored) {} refresh.run(); }, "srv-stop").start(); });

        HBox row = new HBox(10, sdot, nlbl, spacer(), status, startBtn, stopBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(6, 10, 6, 10));
        row.setStyle(cardStyle());
        return row;
    }

    private Label helpSectionTitle(String t){
        Label l = new Label(t);
        l.setStyle("-fx-font-size:11px;-fx-font-family:"+MONO+";-fx-text-fill:"+AMBER+";-fx-font-weight:bold;-fx-padding:4 0 2 0;");
        return l;
    }
    private Label helpSubhead(String t){
        Label l = new Label(t);
        l.setStyle("-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-padding:4 0 0 0;");
        return l;
    }
    private Label helpLine(String t){
        Label l = new Label("  " + t);
        l.setWrapText(true); l.setMaxWidth(520);
        l.setStyle("-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";");
        return l;
    }

    // ---------- live console frame: run a shell command inside Vyom (stream output + type input) ----------

    /** Run {@code command} in a console frame: streams stdout/stderr live, a bottom input line writes to the
     *  process stdin (for "press ENTER"/replug prompts), a — minimizes to a chip, ✕ stops+closes, and the
     *  final result is posted to the chat. Self-contained (its own frame in fxLayer; never a MediaFrame). */
    private void runInConsole(String title, String command){
        openConsole(title, new String[]{ "/bin/bash", "-lc", command }, "$ " + command, true);
    }

    private volatile boolean kaliTermBusy;

    /** Click a backend chip -> open an interactive terminal for that machine (local shell / kali / phone).
     *  We force a plain one-line prompt (a TextArea is not a VT100 emulator, so a themed zsh prompt with
     *  right-prompts + cursor moves renders as garbage). Remote shells get PS1 set over the ssh command. */
    private void openTerminal(String where){
        // remote: force a clean `dir $ ` prompt and a plain bash, so nothing emits cursor-positioning escapes
        final String REMOTE_INIT = "PS1='\\w \\$ '; export PS1; exec bash --norc -i 2>/dev/null || exec sh -i";
        String title, banner; String[] argv;
        if ("kali".equals(where)) {
            String host = Env.get("KALI_HOST");
            if (host == null || host.isBlank()) { addMsg("VYOM", "Kali isn't configured (KALI_HOST not set)."); return; }
            host = host.strip();
            if (vyom == null) { addMsg("VYOM", "Engine isn't ready yet — try the KALI chip in a moment."); return; }
            if (kaliTermBusy) { log("Kali: already opening"); return; }
            kaliTermBusy = true;
            title  = "KALI · " + host;
            banner = "• ssh " + host;
            argv   = new String[]{ "ssh", "-tt",
                    "-o", "StrictHostKeyChecking=no",
                    "-o", "ConnectTimeout=4",
                    "-o", "ConnectionAttempts=2",
                    host, REMOTE_INIT };
            new Thread(() -> { try { vyom.wakeKali(); } finally { kaliTermBusy = false; } }, "kali-wake").start();
            openConsole(title, argv, banner, false);
            return;
        } else if ("phone".equals(where)) {
            String host = Env.get("PHONE_HOST");
            if (host == null || host.isBlank()) { addMsg("VYOM", "Phone isn't configured (PHONE_HOST not set)."); return; }
            host = host.strip();
            String port = Env.get("PHONE_PORT"); port = (port == null || port.isBlank()) ? "8022" : port.strip();
            title  = "PHONE · " + host;
            banner = "• ssh -p " + port + " " + host + " …";
            argv   = new String[]{ "ssh", "-tt", "-p", port, "-o", "StrictHostKeyChecking=no", "-o", "ConnectTimeout=12", host, REMOTE_INIT };
        } else {   // local Mac shell: a real PTY (via `script`) running plain bash with a clean prompt
            title  = "LOCAL · bash";
            banner = "• local shell";
            String rc = writeTermRc();
            argv = (rc != null)
                ? new String[]{ "/usr/bin/script", "-q", "/dev/null", "/bin/bash", "--rcfile", rc, "-i" }
                : new String[]{ "/usr/bin/script", "-q", "/dev/null", "/bin/bash", "-i" };
        }
        openConsole(title, argv, banner, false);
    }

    /** write a throwaway bashrc that sets a plain prompt + a couple of niceties, so the local terminal is tidy. */
    private String writeTermRc(){
        try {
            java.io.File f = java.io.File.createTempFile("vyom-term", ".sh");
            f.deleteOnExit();
            java.nio.file.Files.writeString(f.toPath(),
                "[ -f ~/.profile ] && . ~/.profile 2>/dev/null\n" +
                "unset PROMPT_COMMAND\n" +
                "export CLICOLOR=1\n" +
                "PS1='\\w \\$ '\n");
            return f.getAbsolutePath();
        } catch (Exception e) { return null; }
    }

    /**
     * Shared live-console frame: streams a process's PTY/stdout into a draggable Vyom frame with a stdin field.
     * localEcho=true (console.run tasks, no PTY) echoes what you type; false (interactive PTY terminals) lets
     * the shell echo instead. Reads raw chars (not lines) so prompts with no trailing newline still appear.
     */
    private void openConsole(String title, String[] argv, String banner, boolean localEcho){
        if (fxLayer == null || fxLayer.getWidth() <= 0) { addMsg("VYOM", "Can't open a console right now."); return; }
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();

        TextArea out = new TextArea();
        out.setEditable(false); out.setWrapText(false);
        out.setStyle("-fx-control-inner-background:#0b0704;-fx-background-color:#0b0704;-fx-text-fill:"+INK+";"
                   + "-fx-font-family:"+MONO+";-fx-font-size:11px;-fx-highlight-fill:rgba(240,144,46,0.35);");
        VBox.setVgrow(out, Priority.ALWAYS);

        TextField in = new TextField();
        in.setPromptText("type + Enter…");
        in.setStyle("-fx-control-inner-background:#140a04;-fx-background-color:#140a04;-fx-text-fill:"+BRIGHT+";"
                  + "-fx-font-family:"+MONO+";-fx-font-size:11px;-fx-border-color:"+STROKE+";-fx-border-radius:8;-fx-background-radius:8;");

        Label ttl = mono("▶ " + title, 11, BRIGHT);
        Region sp = new Region(); HBox.setHgrow(sp, Priority.ALWAYS);
        Button minB = pillButton("—"); Button clsB = pillButton("✕");
        HBox bar = new HBox(8, ttl, sp, minB, clsB); bar.setAlignment(Pos.CENTER_LEFT);
        bar.setCursor(Cursor.MOVE); bar.setPadding(new Insets(0, 2, 4, 4));

        VBox contentBox = new VBox(6, bar, out, in);
        contentBox.setPadding(new Insets(10));
        double fw = Math.min(760, W * 0.62), fh = Math.min(460, H * 0.72);
        StackPane frame = new StackPane(contentBox);
        frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
        frame.setStyle("-fx-background-color:rgba(10,6,3,0.96);-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        frame.setEffect(glow(30, 0.5));
        frame.setLayoutX(Math.max(0, (W - fw) / 2)); frame.setLayoutY(Math.max(0, (H - fh) / 2));
        fxLayer.getChildren().add(frame);

        // drag by the title bar
        final double[] d = new double[4];
        bar.setOnMousePressed(ev -> { d[0]=ev.getSceneX(); d[1]=ev.getSceneY(); d[2]=frame.getLayoutX(); d[3]=frame.getLayoutY(); });
        bar.setOnMouseDragged(ev -> {
            double nx = clampd(d[2] + (ev.getSceneX()-d[0]), 0, Math.max(0, fxLayer.getWidth()  - frame.getWidth()));
            double ny = clampd(d[3] + (ev.getSceneY()-d[1]), 0, Math.max(0, fxLayer.getHeight() - frame.getHeight()));
            frame.setLayoutX(nx); frame.setLayoutY(ny);
        });

        Process proc; java.io.BufferedWriter writer;
        try {
            ProcessBuilder pb = new ProcessBuilder(argv);
            pb.redirectErrorStream(true);
            pb.environment().put("TERM", "xterm-256color");
            proc = pb.start();
            writer = new java.io.BufferedWriter(new java.io.OutputStreamWriter(proc.getOutputStream()));
        } catch (Exception ex) {
            out.appendText("Failed to start: " + ex.getMessage() + "\n");
            addMsg("VYOM", "Couldn't start the terminal: " + ex.getMessage());
            return;
        }
        final Process fproc = proc; final java.io.BufferedWriter fwriter = writer;
        if (banner != null && !banner.isBlank()) out.appendText(banner + "\n");

        in.setOnAction(e -> {
            String line = in.getText(); in.clear();
            try { fwriter.write(line); fwriter.newLine(); fwriter.flush(); } catch (Exception ignored) {}
            if (localEcho) { out.appendText(line + "\n"); out.setScrollTop(Double.MAX_VALUE); }
        });

        final StringBuilder tail = new StringBuilder();
        Thread reader = new Thread(() -> {
            try (java.io.InputStreamReader r = new java.io.InputStreamReader(fproc.getInputStream())) {
                char[] buf = new char[2048]; int n;
                while ((n = r.read(buf)) != -1) {
                    final String chunk = stripAnsi(new String(buf, 0, n));
                    if (chunk.isEmpty()) continue;
                    synchronized (tail) { tail.append(chunk); if (tail.length() > 8000) tail.delete(0, tail.length() - 8000); }
                    Platform.runLater(() -> { out.appendText(chunk); out.setScrollTop(Double.MAX_VALUE); });
                }
            } catch (Exception ignored) {}
            int code; try { code = fproc.waitFor(); } catch (Exception e) { code = -1; }
            final int fcode = code;
            Platform.runLater(() -> {
                in.setDisable(true); in.setPromptText("session ended (exit " + fcode + ")");
                ttl.setText("● " + title + "  (closed)");
                String result; synchronized (tail) { result = extractConsoleResult(tail.toString()); }
                if (result != null) addMsg("VYOM", result);
                else if (localEcho) addMsg("VYOM", title + " finished (exit " + fcode + ").");
            });
        }, "vyom-console");
        reader.setDaemon(true); reader.start();

        final StackPane[] chip = new StackPane[1];
        minB.setOnAction(e -> {
            frame.setVisible(false); frame.setManaged(false);
            Label c = mono("▶ " + title + "  (click to open)", 10, BRIGHT);
            HBox cb = new HBox(c); cb.setPadding(new Insets(6, 12, 6, 12));
            cb.setStyle("-fx-background-color:rgba(10,6,3,0.92);-fx-background-radius:14;"
                      + "-fx-border-color:"+AMBER+";-fx-border-width:1;-fx-border-radius:14;-fx-cursor:hand;");
            StackPane cs = new StackPane(cb);
            cs.setLayoutX(24); cs.setLayoutY(Math.max(0, fxLayer.getHeight() - 70));
            cb.setOnMouseClicked(ev -> { fxLayer.getChildren().remove(cs); frame.setVisible(true); frame.setManaged(true); frame.toFront(); });
            chip[0] = cs; fxLayer.getChildren().add(cs);
        });
        clsB.setOnAction(e -> {
            try { fwriter.write("exit\n"); fwriter.flush(); } catch (Exception ignored) {}
            try { fproc.destroy(); } catch (Exception ignored) {}
            if (chip[0] != null) fxLayer.getChildren().remove(chip[0]);
            fxLayer.getChildren().remove(frame);
        });
    }

    /** strip the common ANSI escape sequences so an interactive PTY renders cleanly in the TextArea. */
    private static String stripAnsi(String s){
        if (s == null || s.isEmpty()) return "";
        s = s.replaceAll("\u001B\\][^\u0007]*\u0007", "");            // OSC ... BEL  (e.g. window-title sets)
        s = s.replaceAll("\u001B\\[[0-9;?=]*[ -/]*[@-~]", "");     // CSI          (colors, cursor moves)
        s = s.replaceAll("[\u0007\u000E\u000F\u0008]", "");         // bell, shift-out/in, backspace
        return s.replace("\r", "");
    }

    /** pull the headline result line out of a finished task's output for the chat (wifi-crack aware). */
    private String extractConsoleResult(String output){
        if (output == null) return null;
        for (String line : output.split("\n")) {
            if (line.contains("PASSWORD FOUND")) return line.replaceAll("[=]{3,}", "").trim();
        }
        if (output.contains("Password not recovered") || output.contains("[x]")) return "Wi-Fi: password not recovered with that method.";
        if (output.contains("no valid handshake")) return "Wi-Fi: the capture had no valid handshake.";
        if (output.contains("No handshake"))       return "Wi-Fi: no handshake captured — connect a device to the AP and retry.";
        return null;
    }

    /** a MediaPlayer runtime error on one frame: close just that frame cleanly and tell the user. */
    private void videoError(MediaFrame mf){
        MediaPlayer p = mf != null ? mf.player : null;
        String why = (p != null && p.getError() != null) ? p.getError().getMessage() : "playback error";
        closeFrame(mf);
        addMsg("VYOM", "Couldn't play that video (" + why + ").");
    }

    /* animate the orb node (Canvas) - shift and scale, eased. */
    /** Orb transition when media opens/closes. The horizontal shift is DISABLED (always
     *  re-centers to 0): the old tx=-W*0.30 was tuned for the old centered-orb layout and,
     *  with the current fluid layout, threw the orb half off-screen and got stranded there
     *  after fullscreen/minimize. The orb now stays put; video simply opens over it. Only
     *  the gentle scale is kept. */
    private void animateOrb(double tx, double scale){
        TranslateTransition tt = new TranslateTransition(Duration.millis(520), orb);
        tt.setToX(0); tt.setInterpolator(Interpolator.EASE_BOTH); tt.play();   // never shift horizontally
        ScaleTransition sc = new ScaleTransition(Duration.millis(520), orb);
        sc.setToX(scale); sc.setToY(scale); sc.setInterpolator(Interpolator.EASE_BOTH); sc.play();
    }

    /*
     * Geometry for the shown image, staged in the open area LEFT of the transcript/activity rail,
     * ABOVE the bottom voice bar, and BELOW the top telemetry bar. It may overlap the orb (which
     * lives in that open area) but never the HUD panels. Returns [contentW, contentH, cx, cy, pad].
     */
    /* [stageL, stageR, stageT, stageB] - the open area between the HUD panels, clamped to the window. */
    /** The orb's actual bright-core center in fxLayer coordinates. The orb is inset from
     *  the left (LEFT_RESERVE) and shifted between the agent column and the rail, so it is
     *  NOT at W/2 - compute it from the orb Canvas's real scene bounds (also picks up any
     *  animateOrb translate). Falls back to the fxLayer center if the orb isn't laid out. */
    private double[] orbCoreFx(){
        try {
            if (orb != null && orb.getScene() != null && orb.getWidth() > 0) {
                // the drawn core is at canvas-local (w/2 + biasX, h/2), NOT the bounds center
                javafx.geometry.Point2D coreScene =
                    orb.localToScene(orb.getWidth()/2 + orb.centerBiasX(), orb.getHeight()/2);
                javafx.geometry.Point2D c = fxLayer.sceneToLocal(coreScene);
                return new double[]{ c.getX(), c.getY() };
            }
        } catch (Exception ignore) {}
        return new double[]{ fxLayer.getWidth()/2, fxLayer.getHeight()/2 };
    }

    private double[] stageBounds(){
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        double gap = 18;
        double railL = (hudRail    != null && hudRail.getBoundsInParent().getWidth()  > 0)
                        ? hudRail.getBoundsInParent().getMinX() : W * 0.80;
        double topB  = (hudTop     != null && hudTop.getBoundsInParent().getHeight()  > 0)
                        ? hudTop.getBoundsInParent().getMaxY() : H * 0.10;
        double botT  = (hudBottom  != null && hudBottom.getBoundsInParent().getHeight() > 0)
                        ? hudBottom.getBoundsInParent().getMinY() : H * 0.86;
        double stageL = 24, stageR = Math.min(railL, W - 8) - gap;
        double stageT = Math.max(topB, 0) + gap, stageB = Math.min(botT, H - 8) - gap;
        return new double[]{ stageL, stageR, stageT, stageB };
    }

    private double[] imageStage(double ar){
        double[] s = stageBounds();
        double stageL = s[0], stageR = s[1], stageT = s[2], stageB = s[3];
        double pad = 10;
        double availW = Math.max(0, stageR - stageL), availH = Math.max(0, stageB - stageT);
        double cw, ch;
        if (availW / ar <= availH) { cw = availW; ch = availW / ar; }
        else { ch = availH; cw = availH * ar; }
        double cx = stageR - cw / 2 - pad;          // hug the right of the stage (just left of the rail)
        double cy = (stageT + stageB) / 2;
        return new double[]{ cw, ch, cx, cy, pad };
    }

    /** window/HUD resize: reposition EVERY open frame + the transient detail panel. (Name kept so the
     *  existing fxLayer/HUD size listeners keep calling it.) */
    private void repositionImageFrame(){
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        if (W <= 0 || H <= 0) return;
        for (MediaFrame mf : new java.util.ArrayList<>(frames)) {
            if (mf == fullscreenFrame) fill(mf);
            else if (mf.userPlaced) clampFrame(mf);
            else positionFrame(mf);
        }
        if (detailPanel != null) {   // content-sized transient panel: keep its size, clamp into the stage
            double[] s = stageBounds();
            double fw = detailPanel.getWidth(), fh = detailPanel.getHeight();
            detailPanel.setLayoutX(Math.max(s[0], Math.min(detailPanel.getLayoutX(), s[1] - fw)));
            detailPanel.setLayoutY(Math.max(s[2], Math.min(detailPanel.getLayoutY(), s[3] - fh)));
        }
    }

    /** auto-position a (not user-placed) frame at its cascade offset within the stage, media refit. */
    private void positionFrame(MediaFrame mf){
        if (mf == null || mf.node == null) return;
        double[] g = imageStage(mf.ar);
        double cw = g[0], ch = g[1], cx = g[2], cy = g[3], pad = g[4];
        if (cw < 60 || ch < 60) return;   // stage not sensible yet (mid-transition)
        double fw = cw + 2 * pad, fh = ch + 2 * pad;
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        fitMediaTo(mf, cw, ch);
        mf.node.setPrefSize(fw, fh); mf.node.setMaxSize(fw, fh); mf.node.setMinSize(fw, fh);
        mf.node.setTranslateX(0); mf.node.setTranslateY(0);
        mf.node.setLayoutX(Math.max(0, Math.min(cx - fw / 2 - mf.cascade, Math.max(0, W - fw))));
        mf.node.setLayoutY(Math.max(0, Math.min(cy - fh / 2 + mf.cascade, Math.max(0, H - fh))));
        orb.setTranslateX(0);   // never shift the orb off-center (see animateOrb)
    }

    /** keep a user-placed frame at its size/spot, clamped into the window. */
    private void clampFrame(MediaFrame mf){
        if (mf == null || mf.node == null) return;
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        double fw = mf.node.getWidth(), fh = mf.node.getHeight();
        mf.node.setTranslateX(0); mf.node.setTranslateY(0);
        mf.node.setLayoutX(Math.max(0, Math.min(mf.node.getLayoutX(), Math.max(0, W - fw))));
        mf.node.setLayoutY(Math.max(0, Math.min(mf.node.getLayoutY(), Math.max(0, H - fh))));
    }

    /** refit a frame's media node (child 0) to a content box; shared by resize + repositionImageFrame. */
    private void fitMediaTo(MediaFrame mf, double cw, double ch){
        if (mf == null || mf.node == null || mf.node.getChildren().isEmpty()) return;
        var node = mf.node.getChildren().get(0);
        if (node instanceof ImageView iv) { iv.setFitWidth(cw); iv.setFitHeight(ch); }
        else if (node instanceof MediaView mv) { mv.setFitWidth(cw); mv.setFitHeight(ch); }
        else if (node instanceof WebView wv) { wv.setPrefSize(cw, ch); wv.setMaxSize(cw, ch); wv.setMinSize(cw, ch); }
    }

    // ---------- drag-to-move + drag-to-resize the media frame (windowed only; aspect-locked) ----------

    private static final double FRAME_PAD = 10, FRAME_MIN_CW = 200;   // media frames use pad=10 (imageStage)

    /** Make a media frame draggable from ANYWHERE on its body (press+hold+drag) and resizable from a
     *  bottom-right grip. Move uses a translate transform while dragging (no per-frame layout -> smooth),
     *  committed to layout on release. A top strip stays as a visual grab handle (esp. for YouTube, whose
     *  WebView eats body clicks). photoClose adds a ✕ (photos otherwise have none). */
    private void addFrameChrome(MediaFrame mf, boolean photoClose){
        StackPane frame = mf.node;
        mf.userPlaced = false;   // a fresh open -> auto-position until the user adjusts

        // --- drag-to-move from anywhere on the frame; translate = cheap render-only move, baked on release ---
        final double[] d = new double[4];   // startSceneX, startSceneY, startLayoutX, startLayoutY
        frame.setOnMousePressed(e -> {
            mf.dragging = false;
            d[0] = e.getSceneX(); d[1] = e.getSceneY(); d[2] = frame.getLayoutX(); d[3] = frame.getLayoutY();
        });
        frame.setOnMouseDragged(e -> {
            if (fullscreenFrame == mf) return;
            if (!mf.dragging && Math.hypot(e.getSceneX() - d[0], e.getSceneY() - d[1]) < 3) return;   // ignore click jitter
            mf.dragging = true; mf.userPlaced = true;
            double W = fxLayer.getWidth(), H = fxLayer.getHeight(), fw = frame.getWidth(), fh = frame.getHeight();
            double nx = clampd(d[2] + (e.getSceneX() - d[0]), 0, Math.max(0, W - fw));
            double ny = clampd(d[3] + (e.getSceneY() - d[1]), 0, Math.max(0, H - fh));
            frame.setTranslateX(nx - frame.getLayoutX());
            frame.setTranslateY(ny - frame.getLayoutY());
        });
        frame.setOnMouseReleased(e -> {
            if (frame.getTranslateX() != 0 || frame.getTranslateY() != 0) {   // bake the drag into layout
                double nx = frame.getLayoutX() + frame.getTranslateX(), ny = frame.getLayoutY() + frame.getTranslateY();
                frame.setTranslateX(0); frame.setTranslateY(0);
                frame.setLayoutX(nx); frame.setLayoutY(ny);
            }
        });

        // top strip: a visible grab handle. Its press/drag bubble to the frame's drag; it only swallows a
        // CLICK so a click on it can't dismiss a photo.
        Region strip = new Region();
        strip.setPrefHeight(20); strip.setMaxHeight(20); strip.setMaxWidth(Double.MAX_VALUE);
        strip.setStyle("-fx-background-color:rgba(8,4,2,0.5);-fx-background-radius:12 12 0 0;");
        strip.setCursor(Cursor.MOVE);
        strip.setOnMouseClicked(e -> e.consume());
        StackPane.setAlignment(strip, Pos.TOP_CENTER);

        // resize grip (bottom-right, aspect-locked). Consumes its own events so it resizes, never moves.
        Region grip = new Region();
        grip.setPrefSize(18, 18); grip.setMaxSize(18, 18);
        grip.setStyle("-fx-border-color:"+AMBER+";-fx-border-width:0 3 3 0;-fx-border-radius:0 0 12 0;");
        grip.setCursor(Cursor.SE_RESIZE);
        final double[] rz = new double[2];
        grip.setOnMousePressed(e -> { rz[0] = e.getSceneX(); rz[1] = frame.getWidth() - 2 * FRAME_PAD; e.consume(); });
        grip.setOnMouseDragged(e -> {
            if (fullscreenFrame == mf) return;
            mf.userPlaced = true; resizeFrameTo(mf, rz[1] + (e.getSceneX() - rz[0])); e.consume();
        });
        grip.setOnMouseReleased(e -> e.consume());
        grip.setOnMouseClicked(e -> e.consume());
        StackPane.setAlignment(grip, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(grip, new Insets(0, 2, 2, 0));

        // z-order: strip just above the media (below the control bar + ✕); grip on TOP so it's clickable at
        // the corner even over the control bar. ✕ (already present for video/YouTube) stays above the strip.
        frame.getChildren().add(1, strip);
        frame.getChildren().add(grip);
        mf.strip = strip; mf.grip = grip;

        if (photoClose) {   // photos have no ✕ of their own - give them one (top-right), like video
            Button x = new Button("✕");
            x.setStyle("-fx-background-color:rgba(10,6,3,0.72);-fx-text-fill:"+BRIGHT+";-fx-font-size:12px;"
                     + "-fx-background-radius:18;-fx-border-color:"+AMBER+";-fx-border-width:1;-fx-border-radius:18;"
                     + "-fx-cursor:hand;-fx-padding:3 9 3 9;");
            x.setOnAction(e -> closeFrame(mf)); x.setOnMouseClicked(e -> e.consume());
            StackPane.setAlignment(x, Pos.TOP_RIGHT); StackPane.setMargin(x, new Insets(6, 6, 0, 0));
            frame.getChildren().add(x);
            mf.close = x;
        }
    }

    private static double clampd(double v, double lo, double hi){ return v < lo ? lo : (v > hi ? hi : v); }

    /** resize a frame to content-width cw (aspect-locked via mf.ar), clamped to [min, window], media refit. */
    private void resizeFrameTo(MediaFrame mf, double cw){
        if (mf == null || mf.node == null || mf.ar <= 0) return;
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        double maxCw = Math.min(W - 2 * FRAME_PAD, (H - 2 * FRAME_PAD) * mf.ar);   // fit within the window both ways
        cw = Math.max(FRAME_MIN_CW, Math.min(cw, maxCw));
        double ch = cw / mf.ar, fw = cw + 2 * FRAME_PAD, fh = ch + 2 * FRAME_PAD;
        fitMediaTo(mf, cw, ch);
        mf.node.setPrefSize(fw, fh); mf.node.setMaxSize(fw, fh); mf.node.setMinSize(fw, fh);
        mf.node.setLayoutX(Math.max(0, Math.min(mf.node.getLayoutX(), Math.max(0, W - fw))));
        mf.node.setLayoutY(Math.max(0, Math.min(mf.node.getLayoutY(), Math.max(0, H - fh))));
    }

    /* collapse a frame and scatter particles; one flies back into the orb. */
    /**
     * Open an AGENT DETAIL panel in the SAME frame the image display uses: reuse fxLayer + imageStage
     * for position/size, the same styling, and dismissImage() for dismissal. Content is plain text
     * pulled ONLY from the agents' read-only accessors. Clicking another orb swaps content (single
     * frame, exactly like showing a new image replaces the old).
     */
    private void showAgentDetail(String agent, javafx.scene.Node anchor){
        if (fxLayer == null || fxLayer.getWidth() <= 0) return;
        dismissDetail();

        double pad = 14, textW = 340;
        Label title = new Label(agent.toUpperCase());
        title.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";-fx-font-weight:bold;");
        Label body = new Label(agentDetailText(agent));
        body.setWrapText(true); body.setMinWidth(textW); body.setPrefWidth(textW); body.setMaxWidth(textW);
        body.setStyle("-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-text-fill:"+INK+";");
        VBox content = new VBox(8, title, body);
        content.setAlignment(Pos.TOP_LEFT);

        StackPane frame = new StackPane(content);
        StackPane.setAlignment(content, Pos.TOP_LEFT);
        frame.setPadding(new Insets(pad));
        frame.setMaxWidth(textW + 2 * pad);   // bound the width; height is FREE so it sizes to the content
        frame.setStyle("-fx-background-color:rgba(10,6,3,0.92);-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        frame.setEffect(glow(30, 0.5));
        frame.setOpacity(0); frame.setScaleX(0.06); frame.setScaleY(0.06);
        frame.setCursor(Cursor.HAND);
        frame.setOnMouseClicked(e -> dismissDetail());   // click dismisses the panel
        frame.setLayoutX(stageBounds()[0]); frame.setLayoutY(stageBounds()[2]);   // temp, until laid out
        fxLayer.getChildren().add(frame);
        detailPanel = frame;

        // JavaFX now needs one pulse to lay the frame out; THEN we know its real size and can place
        // it beside the clicked orb (so nothing clips and it opens next to its orb, not center).
        Platform.runLater(() -> {
            if (detailPanel != frame) return;   // dismissed or replaced meanwhile
            double[] st = stageBounds();
            double stageL = st[0], stageR = st[1], stageT = st[2], stageB = st[3];
            double fw = frame.getWidth(), fh = frame.getHeight();
            double ax = stageL, ayC = (stageT + stageB) / 2;
            if (anchor != null && anchor.getScene() != null) {
                javafx.geometry.Bounds b = anchor.localToScene(anchor.getBoundsInLocal());
                javafx.geometry.Point2D p = fxLayer.sceneToLocal(b.getMaxX(), b.getCenterY());
                ax = p.getX() + 16;   // just to the right of the orb
                ayC = p.getY();       // orb's vertical center
            }
            double lx = Math.max(stageL, Math.min(ax, stageR - fw));                 // stay inside the stage / left of rail
            double ly = Math.max(stageT, Math.min(ayC - fh / 2, stageB - fh));       // centered on the orb, clamped
            frame.setLayoutX(lx); frame.setLayoutY(ly);
            Timeline expand = new Timeline(new KeyFrame(Duration.millis(220),
                new KeyValue(frame.scaleXProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.scaleYProperty(), 1, Interpolator.EASE_BOTH),
                new KeyValue(frame.opacityProperty(), 1, Interpolator.EASE_BOTH)));
            expand.play();
        });
    }

    /** agent detail as plain text - pulled ONLY from the Step-3 read-only accessors (no invented data). */
    private String agentDetailText(String agent){
        StringBuilder b = new StringBuilder();
        long now = System.currentTimeMillis();
        switch (agent) {
            case "prahari": {
                Prahari p = (vyom != null) ? vyom.prahari() : null;
                if (p == null) { b.append("(starting…)"); break; }
                b.append(vyom.healthSummary()).append("\n");
                b.append("ollama: ").append(p.isOllamaUp() ? "up" : "down").append("\n\nmodels:\n");
                for (Prahari.Health h : p.snapshot().values()) {
                    long age = h.lastCheck() > 0 ? (now - h.lastCheck()) / 1000 : -1;
                    b.append("  ").append(h.name()).append(": ").append(h.state())
                     .append("  ~").append(h.latencyMs()).append("ms  fails=").append(h.consecFails())
                     .append(age >= 0 ? "  last=" + age + "s" : "").append("\n");
                }
                b.append("\nthresholds: fail=3 · cooldown=20s · degraded>9s");
                break;
            }
            case "kavach": {
                b.append(Kavach.I.summary()).append("\nblocked: ").append(Kavach.I.blockedCount()).append("\n\nallowlist:\n");
                for (String host : Kavach.I.allowlist()) b.append("  ").append(host).append("\n");
                b.append("\ntimeouts: api ").append(Kavach.I.apiTimeoutMs() / 1000).append("s · browse ")
                 .append(Kavach.I.browseTimeoutMs() / 1000).append("s\n");
                b.append("max size: api ").append(Kavach.I.apiMaxBytes() / (1024 * 1024)).append("MB · browse ")
                 .append(Kavach.I.browseMaxBytes() / (1024 * 1024)).append("MB");
                break;
            }
            case "netra": {
                Netra n = (vyom != null) ? vyom.netra() : null;
                if (n == null) { b.append("(starting…)"); break; }
                b.append("active: ").append(n.activeModel()).append("   status: ").append(n.status()).append("\n\npool:\n");
                for (String m : n.pool())
                    b.append("  ").append(n.label(m)).append(": ").append(n.modelUsable(m) ? "usable" : "down")
                     .append(n.label(m).equals(n.activeModel()) ? "  ← active" : "").append("\n");
                break;
            }
            case "vaani": {
                Vaani v = (vyom != null) ? vyom.vaani() : null;
                if (v == null) { b.append("(starting…)"); break; }
                b.append("STT active: ").append(v.activeStt()).append("\nTTS active: ").append(v.activeTts()).append("\n");
                b.append("phase: ").append(v.phase()).append("\n");
                b.append(v.dspSummary()).append("\n");
                b.append(v.latencyHud()).append("\n");
                b.append("ear: ").append(v.earPresent()
                        ? (v.earEngines().isBlank() ? "installed (idle)" : v.earEngines())
                        : "off (whisper.cpp / groq)").append("\n");
                b.append("vad: dual-pass (32ms halt)   barge: duck/stop/resume   echo: webrtc-apm\n\nSTT pool:\n");
                for (String pr : v.sttPool())
                    b.append("  ").append(pr).append(": fails=").append(v.failCount(pr))
                     .append(" down=").append(v.isDown(pr)).append(" cd=").append(v.cooldownRemainingMs(pr) / 1000).append("s\n");
                b.append("\nTTS pool:\n");
                for (String pr : v.ttsPool())
                    b.append("  ").append(pr).append(": fails=").append(v.failCount(pr))
                     .append(" down=").append(v.isDown(pr)).append(" cd=").append(v.cooldownRemainingMs(pr) / 1000).append("s\n");
                b.append("\nthresholds: fail=3 · cooldown=20s");
                break;
            }
            default: b.append("(unknown agent)");
        }
        return b.toString();
    }

    private void burst(StackPane fr){
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();
        double cx = fr.getLayoutX() + fr.getTranslateX() + fr.getWidth() / 2;
        double cy = fr.getLayoutY() + fr.getTranslateY() + fr.getHeight() / 2;

        Timeline collapse = new Timeline(new KeyFrame(Duration.millis(240),
            new KeyValue(fr.scaleXProperty(), 0.02, Interpolator.EASE_IN),
            new KeyValue(fr.scaleYProperty(), 0.02, Interpolator.EASE_IN),
            new KeyValue(fr.opacityProperty(), 0, Interpolator.EASE_IN)));
        collapse.setOnFinished(e -> fxLayer.getChildren().remove(fr));
        collapse.play();

        double orbX = W / 2 + orb.getTranslateX(), orbY = H / 2;
        for (int i = 0; i < 14; i++){
            Circle p = new Circle(3 + Math.random() * 2, Color.web(i == 0 ? BRIGHT : AMBER));
            p.setEffect(glow(10, 0.8));
            p.setLayoutX(cx); p.setLayoutY(cy);
            fxLayer.getChildren().add(p);
            double tX, tY; boolean home = (i == 0);
            if (home) { tX = orbX; tY = orbY; }
            else { double a = Math.random() * Math.PI * 2, d = 80 + Math.random() * 170; tX = cx + Math.cos(a) * d; tY = cy + Math.sin(a) * d; }
            Timeline t = new Timeline(new KeyFrame(Duration.millis(home ? 560 : 440),
                new KeyValue(p.layoutXProperty(), tX, Interpolator.EASE_OUT),
                new KeyValue(p.layoutYProperty(), tY, Interpolator.EASE_OUT),
                new KeyValue(p.opacityProperty(), 0, Interpolator.EASE_OUT)));
            t.setOnFinished(e -> fxLayer.getChildren().remove(p));
            t.play();
        }
    }

    /** Ask whether to keep the image - inline in the transcript, no popup window.
     *  No -> delete it (the shown image stays, it's already loaded into memory). */
    private void askSaveImage(File f){
        Label q = mono("Save this image to your Mac?", 11, INK);
        Button save = pillButton("Save");
        Button dont = pillButton("Don't save");
        HBox btns = new HBox(8, save, dont);
        btns.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(7, q, btns);
        box.setPadding(new Insets(10));
        box.setStyle(cardStyle());
        HBox row = new HBox(box);
        row.setAlignment(Pos.CENTER_LEFT);
        chat.getChildren().add(row);
        fadeIn(row);
        if (chatScroll != null) Platform.runLater(() -> chatScroll.setVvalue(1.0));

        save.setOnAction(e -> {
            chat.getChildren().remove(row);
            log("saved: " + f.getName());
            cue("Image saved", "Image saved.");
        });
        dont.setOnAction(e -> {
            chat.getChildren().remove(row);
            try { java.nio.file.Files.deleteIfExists(f.toPath()); } catch (Exception ignored) {}
            log("discarded (not saved): " + f.getName());
            cue("Image discarded", "Image discarded.");
        });
    }

    private Button pillButton(String text){
        Button b = new Button(text);
        b.setStyle("-fx-background-color:rgba(240,144,46,0.12);-fx-text-fill:"+AMBER+";-fx-font-family:"+MONO+";"
            + "-fx-font-size:11px;-fx-background-radius:14;-fx-border-color:"+STROKE+";-fx-border-radius:14;"
            + "-fx-padding:6 16;-fx-cursor:hand;");
        return b;
    }

    /** a rounded, amber-framed thumbnail in the chat; click to enlarge in-app. */
    private void showThumbnail(File f){
        try {
            Image img = new Image(f.toURI().toString(), 280, 0, true, true, true); // background load
            ImageView iv = new ImageView(img);
            iv.setFitWidth(280); iv.setPreserveRatio(true); iv.setSmooth(true);

            StackPane frame = new StackPane(iv);
            frame.setPadding(new Insets(3));
            frame.setStyle("-fx-background-color:rgba(240,144,46,0.08);-fx-background-radius:12;"
                         + "-fx-border-color:"+STROKE+";-fx-border-radius:12;");
            frame.setEffect(glow(18, 0.2));
            frame.setCursor(Cursor.HAND);
            frame.setOnMouseClicked(e -> showOverlay(f));

            Label cap = mono("image · click to enlarge", 8, DIM);
            VBox col = new VBox(4, frame, cap);
            col.setAlignment(Pos.CENTER_LEFT);
            HBox row = new HBox(col);
            row.setAlignment(Pos.CENTER_LEFT);
            chat.getChildren().add(row);
            fadeIn(row);
            if (chatScroll!=null) Platform.runLater(() -> chatScroll.setVvalue(1.0));
        } catch (Exception ignored) {}
    }

    /** full-size view inside the window (no external Preview); click anywhere to close. */
    private void showOverlay(File f){
        try {
            Image img = new Image(f.toURI().toString(), true);
            ImageView iv = new ImageView(img);
            iv.setPreserveRatio(true); iv.setSmooth(true);
            iv.fitWidthProperty().bind(rootStack.widthProperty().multiply(0.9));
            iv.fitHeightProperty().bind(rootStack.heightProperty().multiply(0.88));

            Label hint = mono("click to close", 10, DIM);
            VBox box = new VBox(10, iv, hint);
            box.setAlignment(Pos.CENTER);
            StackPane overlay = new StackPane(box);
            overlay.setStyle("-fx-background-color:rgba(3,2,1,0.94);");
            overlay.setOnMouseClicked(e -> rootStack.getChildren().remove(overlay));
            rootStack.getChildren().add(overlay);
            fadeIn(overlay);
        } catch (Exception ignored) {}
    }

    // ---------- small helpers ----------
    private void setProc(String a, String b, String color){
        procLabel.setText(a); procSub.setText(b);
        procLabel.setTextFill(Color.web(color));
        if (phaseDot!=null){ phaseDot.setFill(Color.web(color)); phaseDot.setEffect(glow(10,0.8)); }
    }
    private boolean hasEnv(String k){ String v = Env.get(k); return v!=null && !v.isBlank(); }

    /** Frosted-bubble fill (macOS Control-Center style): a soft milky warm interior with
     *  only a whisper of top-to-bottom variance - no sharp specular band. Reads as
     *  diffuse light through a puffy translucent bubble, not a flat glass pane. Alphas
     *  kept low (~0.22-0.28) so the background actually shows through. */
    private String glassFill(){
        return "linear-gradient(to bottom,"
             + " rgba(130,90,50,0.22) 0%,"       // warm milky top
             + " rgba(95,62,32,0.24) 55%,"       // body
             + " rgba(62,40,20,0.28) 100%)";     // slightly deeper base
    }
    /** Soft dual rim - no hard amber outer, just two warm-white hairlines. Reads as a
     *  frosted bubble edge catching ambient light. */
    private String glassBorder(int radius){
        int inner = Math.max(radius - 1, 0);
        return "-fx-border-color: rgba(255,232,200,0.22), rgba(255,220,180,0.12);"
             + "-fx-border-width:1, 1;-fx-border-insets:0, 1;"
             + "-fx-border-radius:"+radius+", "+inner+";";
    }
    /** Soft floating drop-shadow so bubble cards read as raised over the background. */
    private DropShadow bubbleFloat(){
        DropShadow d = new DropShadow();
        d.setColor(Color.web(AMBER, 0.16));
        d.setRadius(24); d.setOffsetY(5); d.setSpread(0.02);
        return d;
    }
    private String cardStyle(){
        return "-fx-background-color:"+glassFill()+";-fx-background-radius:20;" + glassBorder(20);
    }
    /** Reusable glass button chrome (used by every media/browser/sandbox control bar).
     *  Pass the ring color so alert variants (RED) stay distinguishable. */
    private String glassBtn(String borderColor){
        // Frosted-bubble button: soft milky warm body, warm-white dual rim.
        // borderColor tints the outer ring so AMBER vs RED sandbox variants stay
        // distinguishable at a glance.
        return "-fx-background-color: linear-gradient(to bottom,"
             + " rgba(130,90,50,0.28) 0%,"
             + " rgba(85,55,28,0.32) 100%);"
             + "-fx-text-fill:"+BRIGHT+";-fx-font-size:12px;"
             + "-fx-background-radius:18;"
             + "-fx-border-color:"+borderColor+", rgba(255,232,200,0.22);"
             + "-fx-border-width:1, 1;-fx-border-insets:0, 1;-fx-border-radius:18, 17;"
             + "-fx-cursor:hand;-fx-padding:3 9 3 9;";
    }
    private VBox titledCard(String title, Node content){
        Label t = mono(title, 9, DIM);
        t.setStyle(t.getStyle()+"-fx-padding:0 0 2 2;");
        VBox box = new VBox(6, t, content);
        box.setPadding(new Insets(12));
        box.setStyle(cardStyle());
        box.setEffect(bubbleFloat());       // soft raised-bubble shadow
        return box;
    }
    /** A titled card whose header carries controls on the right (e.g. the transcript's session buttons). */
    private VBox titledCardControls(String title, Node content, Node controls){
        Label t = mono(title, 9, DIM);
        t.setStyle(t.getStyle()+"-fx-padding:0 0 2 2;");
        HBox header = new HBox(8, t, spacer(), controls);
        header.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(6, header, content);
        box.setPadding(new Insets(12));
        box.setStyle(cardStyle());
        box.setEffect(bubbleFloat());
        return box;
    }
    /** a small circular glass button (e.g. the "+" new-session control above the transcript). */
    private Label miniFab(String glyph, double size){
        Label f = new Label(glyph);
        f.setAlignment(Pos.CENTER);
        f.setPrefSize(size, size); f.setMinSize(size, size); f.setMaxSize(size, size);
        double r = size / 2;
        String idle = "-fx-font-size:15px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";"
            + "-fx-background-radius:"+r+";-fx-border-radius:"+r+";-fx-cursor:hand;"
            + "-fx-background-color: linear-gradient(to bottom, rgba(130,90,50,0.22) 0%, rgba(90,58,30,0.26) 100%);"
            + "-fx-border-color: rgba(255,232,200,0.24);-fx-border-width:1;";
        String hot = idle.replace("0.22)", "0.34)").replace("0.26)", "0.38)")
                         .replace("rgba(255,232,200,0.24)", "rgba(240,144,46,0.42)");
        f.setStyle(idle);
        f.setOnMouseEntered(e -> f.setStyle(hot));
        f.setOnMouseExited (e -> f.setStyle(idle));
        return f;
    }
    /** a round glyph badge (chat/plugin icon) for the list cards in the Sessions/Plugins panels. */
    private Label panelBadge(String glyph){
        Label b = new Label(glyph);
        b.setAlignment(Pos.CENTER);
        b.setMinSize(30, 30); b.setPrefSize(30, 30); b.setMaxSize(30, 30);
        b.setStyle("-fx-font-size:14px;-fx-background-radius:15;-fx-border-radius:15;-fx-border-width:1;"
            + "-fx-background-color: radial-gradient(center 50% 35%, radius 75%, rgba(240,144,46,0.30), rgba(80,50,26,0.32));"
            + "-fx-border-color: rgba(255,220,180,0.28);");
        b.setEffect(glow(8, 0.35));
        return b;
    }
    /** a tiny outlined tag chip (e.g. "SELF-AUTHORED", "CURRENT") in the given accent color. */
    private Label panelChip(String text, String color){
        Label c = new Label(text.toUpperCase());
        c.setStyle("-fx-font-size:8px;-fx-font-family:"+MONO+";-fx-text-fill:"+color+";-fx-padding:2 7;"
            + "-fx-background-radius:8;-fx-border-radius:8;-fx-border-width:1;-fx-border-color:"+color+";"
            + "-fx-background-color:rgba(240,144,46,0.06);");
        return c;
    }
    /** a hoverable glass list-row card, used by the Sessions and Plugins panels. */
    private HBox glassRow(boolean accent){
        HBox row = new HBox(10);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(9, 11, 9, 11));
        String base = "-fx-background-radius:12;-fx-border-radius:12;-fx-border-width:1;"
            + "-fx-border-color:" + (accent ? "rgba(240,144,46,0.55)" : "rgba(255,220,180,0.14)") + ";"
            + "-fx-background-color:" + (accent ? "rgba(240,144,46,0.10)" : "rgba(255,255,255,0.03)") + ";";
        String hot = "-fx-background-radius:12;-fx-border-radius:12;-fx-border-width:1;"
            + "-fx-border-color:rgba(240,144,46,0.55);-fx-background-color:rgba(240,144,46,0.14);";
        row.setStyle(base);
        row.setOnMouseEntered(e -> row.setStyle(hot));
        row.setOnMouseExited (e -> row.setStyle(base));
        return row;
    }

    /** a small rounded (non-circular) pill button for the transcript header (Sessions / Plugins). */
    private Label miniPill(String text){
        Label b = new Label(text);
        String idle = "-fx-background-color:rgba(240,144,46,0.12);-fx-text-fill:"+AMBER+";-fx-font-family:"+MONO+";"
            + "-fx-font-size:10px;-fx-background-radius:12;-fx-border-color:"+STROKE+";-fx-border-radius:12;"
            + "-fx-padding:4 12;-fx-cursor:hand;";
        String hot = idle.replace("rgba(240,144,46,0.12)", "rgba(240,144,46,0.24)");
        b.setStyle(idle);
        b.setOnMouseEntered(e -> b.setStyle(hot));
        b.setOnMouseExited (e -> b.setStyle(idle));
        return b;
    }
    private ScrollPane transparentScroll(Node content){
        ScrollPane sp = new ScrollPane(content);
        sp.setFitToWidth(true);
        sp.setStyle("-fx-background:transparent;-fx-background-color:transparent;");
        sp.setPannable(true);
        return sp;
    }
    private Label mono(String t, double size, String color){
        Label l = new Label(t);
        l.setStyle("-fx-font-size:"+size+"px;-fx-text-fill:"+color+";-fx-font-family:"+MONO+";");
        return l;
    }
    private HBox pill(Node n){
        HBox h = new HBox(n);
        h.setAlignment(Pos.CENTER);
        h.setPadding(new Insets(4,9,4,9));
        h.setStyle(okPill());
        return h;
    }
    // shared chip styles: normal (burnt-orange) and a subtle warning tint for agent chips.
    private String okPill(){
        return "-fx-background-color: linear-gradient(to bottom,"
             + " rgba(130,90,50,0.20) 0%,"
             + " rgba(95,62,32,0.22) 100%);"
             + "-fx-background-radius:14;" + glassBorder(14);
    }
    private String warnPill(){
        return "-fx-background-color: linear-gradient(to bottom,"
             + " rgba(150,80,60,0.22) 0%,"
             + " rgba(110,55,40,0.24) 100%);"
             + "-fx-background-radius:14;"
             + "-fx-border-color: rgba(255,180,150,0.28), rgba(255,220,200,0.14);"
             + "-fx-border-width:1, 1;-fx-border-insets:0, 1;-fx-border-radius:14, 13;";
    }
    private HBox chip(Node dot, Node label){
        HBox h = new HBox(6, dot, label);
        h.setAlignment(Pos.CENTER);
        h.setPadding(new Insets(4,10,4,8));
        h.setStyle("-fx-background-color: linear-gradient(to bottom,"
                 + " rgba(130,90,50,0.20) 0%,"
                 + " rgba(95,62,32,0.22) 100%);"
                 + "-fx-background-radius:14;" + glassBorder(14));
        return h;
    }
    private Label backendChip(String name){
        Label l = new Label(name);
        l.setUserData(name);
        return l;
    }
    private void setChip(Node n, boolean on){
        Label l = (Label) n;
        String base = "-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-padding:5 12;-fx-background-radius:14;";
        if (on) {
            l.setStyle(base + "-fx-text-fill:"+BRIGHT+";"
                + "-fx-background-color: linear-gradient(to bottom,"
                + " rgba(150,105,60,0.26) 0%,"
                + " rgba(115,75,40,0.28) 100%);"
                + "-fx-border-color: rgba(255,232,200,0.28), rgba(255,220,180,0.14);"
                + "-fx-border-width:1, 1;-fx-border-insets:0, 1;-fx-border-radius:14, 13;");
        } else {
            l.setStyle(base + "-fx-text-fill:#5c4526;-fx-background-color:transparent;"
                + "-fx-border-color:rgba(240,144,46,0.12);-fx-border-radius:14;");
        }
    }
    private Circle dot(String color){
        Circle c = new Circle(4, Color.web(color));
        c.setEffect(glow(8,0.7));
        return c;
    }
    private DropShadow glow(double radius, double intensity){
        DropShadow d = new DropShadow();
        d.setColor(Color.web(AMBER, intensity));
        d.setRadius(radius); d.setSpread(0.2);
        return d;
    }
    /** A round glass button for the input row. Its fill matches the command box's dark glass
     *  (same rgba as the textbox) so it reads as part of the same bar, not a brighter chip.
     *  Non-bold glyph; hover warms the fill slightly. Caller sets the glyph (text or graphic). */
    private Label roundFab(double size, int r){
        Label f = new Label();
        f.setAlignment(Pos.CENTER);
        f.setContentDisplay(javafx.scene.control.ContentDisplay.CENTER);
        f.setPrefSize(size, size); f.setMinSize(size, size); f.setMaxSize(size, size);
        String idle = "-fx-font-size:19px;-fx-font-family:"+MONO+";-fx-text-fill:"+BRIGHT+";"
            + "-fx-background-radius:"+r+";-fx-border-radius:"+r+","+(r-1)+";-fx-cursor:hand;"
            // identical dark glass to the command box (rgba 0.22 -> 0.26) so tones match exactly
            + "-fx-background-color: linear-gradient(to bottom, rgba(130,90,50,0.22) 0%, rgba(90,58,30,0.26) 100%);"
            + "-fx-border-color: rgba(255,232,200,0.24), rgba(255,220,180,0.12);-fx-border-width:1,1;-fx-border-insets:0,1;";
        String hot = idle.replace("0.22)", "0.34)").replace("0.26)", "0.38)")
                         .replace("rgba(255,232,200,0.24)", "rgba(240,144,46,0.42)");
        f.setStyle(idle);
        f.setOnMouseEntered(e -> f.setStyle(hot));
        f.setOnMouseExited (e -> f.setStyle(idle));
        return f;
    }

    /** A crisp "+" built from two rounded bars, centered on the node's own midpoint. Thickness is
     *  {@code thick} px (thin, unlike a bold font glyph) and it never inherits font baseline skew. */
    private javafx.scene.Node plusGlyph(double arm, double thick){
        javafx.scene.shape.Rectangle h = new javafx.scene.shape.Rectangle(arm, thick);
        javafx.scene.shape.Rectangle v = new javafx.scene.shape.Rectangle(thick, arm);
        h.setArcWidth(thick); h.setArcHeight(thick);
        v.setArcWidth(thick); v.setArcHeight(thick);
        h.setFill(Color.web(BRIGHT)); v.setFill(Color.web(BRIGHT));
        StackPane g = new StackPane(h, v);   // StackPane centers both bars -> they cross dead-center
        g.setMouseTransparent(true);
        return g;
    }

    /** A filled, softly-rounded square - the universal STOP glyph, in a warm off-white on the red fab. */
    private javafx.scene.Node stopGlyph(double s){
        javafx.scene.shape.Rectangle sq = new javafx.scene.shape.Rectangle(s, s);
        sq.setArcWidth(3); sq.setArcHeight(3);
        sq.setFill(Color.web("#ffdcd3"));
        sq.setMouseTransparent(true);
        return sq;
    }

    private String micStyle(boolean active){
        String outer = active ? "rgba(255,178,90,0.65)" : "rgba(255,232,200,0.28)";
        String bg = active
            ? "linear-gradient(to bottom, rgba(180,120,70,0.38) 0%, rgba(140,90,50,0.40) 100%)"   // pressed - warmer/brighter bubble
            : "linear-gradient(to bottom, rgba(130,90,50,0.22) 0%, rgba(90,58,30,0.24) 100%)";    // resting - cool milky bubble
        return "-fx-border-color:"+outer+", rgba(255,232,200,0.16);"
             + "-fx-border-width:1, 1;-fx-border-insets:0, 1;-fx-border-radius:26, 25;"
             + "-fx-background-radius:26;-fx-background-color:"+bg+";"
             + "-fx-text-fill:"+(active?BRIGHT:AMBER)+";-fx-padding:12 18;-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-cursor:hand;";
    }
    private void fadeIn(Node n){
        FadeTransition f = new FadeTransition(Duration.millis(280), n);
        f.setFromValue(0); f.setToValue(1); f.play();
    }
    private String fmt(long ms){ return ms<1000 ? ms+"ms" : String.format("%.1fs", ms/1000.0); }
    private Region spacer(){ Region r=new Region(); HBox.setHgrow(r, Priority.ALWAYS); return r; }

    @Override
    public void stop(){
        // Run ALL cleanup EXPLICITLY here, because Chromium.shutdown() may call Runtime.halt(0) (to dodge JCEF's
        // crashing dispose hook) which skips every JVM shutdown hook. Lifecycle is the ONE owner: it stops the mind,
        // flushes data, then every engine / server / voice daemon / process WE started, in order. Idempotent.
        try { saveCurrentSession(); } catch (Throwable ignore) {}   // persist the open session before we tear down
        try { if (wake != null) wake.stop(); } catch (Throwable ignore) {}
        try { Lifecycle.shutdownAll(); } catch (Throwable ignore) {}
        Chromium.get().shutdown();   // LAST: may Runtime.halt(0) here if CEF started; cleanup already ran
    }

    public static void main(String[] args){ launch(args); }
}
