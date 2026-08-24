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
    private static final String MONO   = "'SF Mono','Menlo',monospace";

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final String[] ACKS = {"Yes?", "Yes, sir?", "Go ahead.", "I'm listening.", "Yes boss?"};

    private Orb orb;
    private VoiceInput voiceIn;
    private VoiceOutput voiceOut;
    private final SpeechToText stt = new SpeechToText();
    private Wake wake;
    private VyomEngine vyom;
    private Stage stage;
    private final OllamaManager ollama = new OllamaManager();

    // HUD nodes
    private Label procLabel, procSub, voiceState, toolLabel, routeLabel, cpuLabel, ramLabel;
    private Label prahariLabel, kavachLabel, netraLabel, vaaniLabel;   // agent HUD chips
    private HBox prahariPill, kavachPill, netraPill, vaaniPill;        // kept, so they can take a warning tint
    private VBox orbColumn;                                            // left-edge agent-orb column
    private AgentOrb[] agentOrbs;                                      // distinct emblems: prahari, kavach, netra, vaani
    private AgentOrb vaaniOrb;                                         // the equalizer emblem, driven by Vyom's voice
    private Circle phaseDot, ollamaDot;
    private VBox chat, activity;
    private ScrollPane chatScroll, activityScroll;
    private Label kaliChip, phoneChip;
    private StackPane rootStack;   // scene root, for the full-image overlay
    private Pane fxLayer;          // absolute-positioned overlay for the image animation
    private Region voiceGlow;      // Siri-style bottom-edge glow while taking voice input
    private FadeTransition glowPulse;
    private Timeline currentType;  // the reply currently typing out (so it can be interrupted)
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
    private static final int MAX_FRAMES = 7, MAX_WEBVIEWS = 3;   // total frames; simultaneous WebViews (memory-heavy)
    private Node hudTop, hudRail, hudBottom;   // HUD regions the media must not cover

    /** One open media frame (photo/video/YouTube): all its own state + teardown, so frames are independent. */
    private final class MediaFrame {
        StackPane node; final String kind;   // "photo" | "video" | "youtube"
        MediaPlayer player; WebView web;
        double ar = 16.0 / 9.0, cascade = 0;
        boolean userPlaced = false, dragging = false;
        Region strip, grip; javafx.scene.Node controls; Button close;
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

    // detect a saved image path in engine output, so we can show it inline
    private static final Pattern IMG_PATH =
        Pattern.compile("(/[^\\s\"']+\\.(?:jpg|jpeg|png|gif|webp))", Pattern.CASE_INSENSITIVE);
    // photo.show marks a path to PREVIEW (display only, no save/discard prompt)
    private static final Pattern VIEW_PATH =
        Pattern.compile("VYOM_VIEW\\s+(/[^\\s\"']+\\.(?:jpg|jpeg|png|gif|webp))", Pattern.CASE_INSENSITIVE);
    // video.show marks a path to PLAY in the HUD frame
    private static final Pattern PLAY_PATH =
        Pattern.compile("VYOM_PLAY\\s+(/[^\\s\"']+\\.(?:mp4|mov|m4v))", Pattern.CASE_INSENSITIVE);
    // youtube.play markers: play an id in the WebView frame, or open a blocked video in the browser
    private static final Pattern YT_PLAY    = Pattern.compile("VYOM_YT_PLAY\\s+([A-Za-z0-9_-]{11})");
    private static final Pattern YT_BROWSER = Pattern.compile("VYOM_YT_BROWSER\\s+(\\S+)");
    // console.run marker: open a live console frame and run <command> in it (tab-separated title + command)
    private static final Pattern CONSOLE_MARK = Pattern.compile("VYOM_CONSOLE\\t([^\\t]*)\\t(.+)");
    private final Set<String> shownImages = new HashSet<>();

    @Override
    public void start(Stage stage) {
        this.stage = stage;
        ollama.ensureUp();
        orb = new Orb(760, 760);
        voiceIn = new VoiceInput();
        voiceOut = new VoiceOutput();
        voiceOut.warmUp();   // preload the voice so speech isn't late on the first reply
        // pause wake-word listening while Vyom is talking, so it never hears itself say "Vyom"
        voiceOut.setSpeechListener(new VoiceOutput.SpeechListener(){
            public void onSpeakStart(){
                if (wake != null) wake.setSpeaking(true);   // keep listening for "stop"
                if (vaaniOrb != null) vaaniOrb.setSpeaking(true);   // the equalizer swells while Vyom talks
            }
            public void onSpeakEnd(){
                if (wake != null) { wake.setSpeaking(false); wake.cooldown(900); }
                if (vaaniOrb != null) vaaniOrb.setSpeaking(false);
                // continuous conversation: listen for a follow-up. Safe now - the mic was muted the
                // whole time Vyom spoke, so there's no echo to loop on.
                if (wake != null && wake.isRunning() && lastInputVoice
                        && (voiceIn == null || !voiceIn.isListening())) {
                    Platform.runLater(() -> { wake.arm(); voiceState.setText("LISTENING…"); setVoiceGlow(true); armGlowTimeout(); });
                }
            }
        });

        Scanner sharedIn = new Scanner(System.in);
        new Thread(() -> {
            vyom = new VyomEngine(sharedIn);
            // Vaani owns voice; SpeechToText/VoiceOutput are its executors. Wired here because the
            // executors live in the GUI (not VyomCore). Injected into both + the engine (for the HUD).
            Vaani vaani = new Vaani(stt, voiceOut, vyom.prahari());
            stt.setVaani(vaani);
            voiceOut.setVaani(vaani);
            vyom.setVaani(vaani);
            vyom.setListener(new VyomEngine.Listener() {
                public void onStatus(String line){ Platform.runLater(() -> log(line)); }
                public void onPhase(String phase){ Platform.runLater(() -> applyPhase(phase)); }
            });
            vyom.setApprover(this::requestApproval);   // GUI approval dialog instead of stdin
            Platform.runLater(() -> {
                if (toolLabel!=null) toolLabel.setText(vyom.toolCount()+" TOOLS");
                addMsg("VYOM", "Core online. " + vyom.toolCount() + " tools ready.");
                log("engine ready - " + vyom.toolCount() + " tools");
                startWakeWord();
            });
        }, "vyom-engine-init").start();

        voiceIn.setLevelListener(level -> orb.setVoiceLevel(level));

        stage.setScene(buildScene());
        stage.setTitle("Vyom");
        stage.show();

        startTelemetry();
    }

    private void applyPhase(String phase){
        switch (phase){
            case "thinking" -> { orb.setThinking(); setProc("THINKING","reasoning", BRIGHT); }
            case "unload"   -> { orb.setUnload();   setProc("UNLOADING","freeing model", DIM); }
            case "download" -> { orb.setDownload(); setProc("LOADING","loading model", DIM); }
            case "speaking" -> { orb.setSpeaking(); setProc("WORKING","executing", OKGRN); }
            default          -> { orb.setIdle();     setProc("IDLE","all systems nominal", AMBER); }
        }
    }

    private Scene buildScene() {
        StackPane orbHost = new StackPane(orb);
        orb.widthProperty().bind(orbHost.widthProperty());
        orb.heightProperty().bind(orbHost.heightProperty());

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
        prahariPill  = pill(prahariLabel);
        kavachPill   = pill(kavachLabel);
        netraPill    = pill(netraLabel);
        vaaniPill    = pill(vaaniLabel);
        HBox telem = new HBox(8, ollamaChip, pill(cpuLabel), pill(ramLabel), pill(routeLabel),
                              pill(toolLabel), prahariPill, kavachPill, netraPill, vaaniPill);
        telem.setAlignment(Pos.CENTER_RIGHT);

        HBox top = new HBox(10, brand, brandSub, spacer(), telem);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(16,20,16,22));
        top.setStyle(cardStyle());
        top.setEffect(glow(24, 0.25));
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
        proc.setPadding(new Insets(12,16,12,16));
        proc.setStyle(cardStyle());

        // ---------- CHAT card ----------
        chat = new VBox(10);
        chat.setPadding(new Insets(12));
        chatScroll = transparentScroll(chat);
        // auto-scroll to the newest message: fires AFTER layout, so it lands on the true bottom
        // (covers new bubbles and the letter-by-letter typing which keeps growing the height)
        chat.heightProperty().addListener((o, old, h) -> chatScroll.setVvalue(1.0));
        VBox.setVgrow(chatScroll, Priority.ALWAYS);
        VBox chatCard = titledCard("TRANSCRIPT", chatScroll);
        VBox.setVgrow(chatCard, Priority.ALWAYS);

        // ---------- ACTIVITY feed card ----------
        activity = new VBox(3);
        activity.setPadding(new Insets(10));
        activityScroll = transparentScroll(activity);
        activityScroll.setMinHeight(150); activityScroll.setMaxHeight(170);
        VBox activityCard = titledCard("ACTIVITY", activityScroll);

        VBox rail = new VBox(12, proc, chatCard, activityCard);
        rail.setPadding(new Insets(12));
        rail.setPrefWidth(360);
        rail.setPickOnBounds(false);

        // ---------- BOTTOM: backends + voice ----------
        kaliChip  = backendChip("KALI");
        phoneChip = backendChip("PHONE");
        HBox backends = new HBox(8, backendChip("LOCAL"), kaliChip, phoneChip);
        backends.setAlignment(Pos.CENTER);
        // LOCAL is always available; kali/phone light up if configured
        setChip(backends.getChildren().get(0), true);
        setChip(kaliChip,  hasEnv("KALI_HOST"));
        setChip(phoneChip, hasEnv("PHONE_HOST"));

        voiceState = new Label("TAP TO SPEAK");
        voiceState.setStyle("-fx-font-size:12px;-fx-text-fill:"+AMBER+";-fx-font-family:"+MONO+";");
        Label mic = new Label("◉  SPEAK");
        mic.setStyle(micStyle(false));
        mic.setOnMouseEntered(e -> mic.setStyle(micStyle(true)));
        mic.setOnMouseExited(e -> mic.setStyle(micStyle(voiceIn!=null && voiceIn.isListening())));
        mic.setOnMouseClicked(e -> { toggleVoice(); mic.setStyle(micStyle(voiceIn.isListening())); });

        TextField cmd = new TextField();
        cmd.setPromptText("type command…");
        cmd.setMaxWidth(400);
        cmd.setStyle("-fx-background-color:rgba(240,144,46,0.06);-fx-text-fill:"+INK+";-fx-font-family:"+MONO+";"
            +"-fx-prompt-text-fill:#7a481a;-fx-background-radius:20;-fx-padding:10 16;"
            +"-fx-border-color:"+STROKE+";-fx-border-radius:20;");
        cmd.setOnAction(e -> { String t=cmd.getText().strip(); if(!t.isEmpty()){ lastInputVoice = false; submit(t); cmd.clear(); } });
        // while you're typing: close the mic AND cancel any auto-listen follow-up, so afterwards
        // Vyom waits for the wake word again (not a lingering armed state).
        cmd.focusedProperty().addListener((o, was, typing) -> {
            cmdFocused = typing;
            // keep the mic paused while typing OR while media is holding it (so ending typing mid-video
            // doesn't re-open the mic and re-muffle playback)
            if (wake != null) { wake.setPaused(typing || mediaHoldsMic); if (typing) wake.disarm(); }
            voiceState.setText(typing ? "MIC OFF — TYPING" : "SAY “VYOM” or tap");
        });
        cmd.textProperty().addListener((o, old, txt) -> {   // every keystroke re-asserts it, not just on focus
            if (wake != null && !txt.isEmpty()) { wake.setPaused(true); wake.disarm(); }
        });

        VBox voice = new VBox(10, backends, voiceState, mic, cmd);
        voice.setAlignment(Pos.CENTER);
        voice.setPadding(new Insets(0,0,22,0));

        BorderPane hud = new BorderPane();
        hud.setTop(top);
        hud.setRight(rail);
        hud.setBottom(voice);
        hud.setPickOnBounds(false);
        hudTop = top; hudRail = rail; hudBottom = voice;   // the image is staged clear of these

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
        hud.setLeft(orbColumn);
        BorderPane.setMargin(orbColumn, new Insets(12, 0, 12, 10));

        // narrow-window guard: hide the column if the centered main orb's left extent would reach it
        Runnable orbColumnGuard = () -> {
            double w = orb.getWidth(), h = orb.getHeight();
            double orbLeftExtent = w / 2 - Math.min(w, h) * 0.34;   // matches Orb.draw(): R = min(w,h)*0.34
            boolean room = orbLeftExtent > 172;                     // column ~150 + ~22 gap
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
        voiceGlow.setBackground(new Background(new BackgroundFill(
            new LinearGradient(0, 1, 0, 0, true, CycleMethod.NO_CYCLE,
                new Stop(0.0, Color.web(BRIGHT, 0.90)),
                new Stop(0.35, Color.web(AMBER, 0.30)),
                new Stop(1.0, Color.web(AMBER, 0.0))),
            CornerRadii.EMPTY, Insets.EMPTY)));
        voiceGlow.setEffect(new GaussianBlur(26));
        voiceGlow.setOpacity(0);
        StackPane.setAlignment(voiceGlow, Pos.BOTTOM_CENTER);

        // glow sits behind the HUD so the controls stay crisp on top of it
        rootStack = new StackPane(orbHost, voiceGlow, hud, fxLayer);
        rootStack.setBackground(new Background(new BackgroundFill(Color.web(BASE), CornerRadii.EMPTY, Insets.EMPTY)));
        Scene scene = new Scene(rootStack, 1040, 920);
        scene.getStylesheets().add(scrollbarCss());   // amber scrollbars that match the HUD
        return scene;
    }

    /**
     * Approval for a risky (WRITE/DANGEROUS) tool. Runs on the engine's worker
     * thread; shows a modal dialog on the FX thread and blocks until the user
     * chooses. Replaces the terminal's stdin y/n prompt (which the GUI lacks).
     */
    private boolean requestApproval(Tool tool, Step step){
        // image generation isn't gated up front - we generate, show it, then ask
        // whether to SAVE it (see askSaveImage). So allow the generate step to run.
        if (tool.name().equals("image.generate")) return true;
        java.util.concurrent.CompletableFuture<Boolean> f = new java.util.concurrent.CompletableFuture<>();
        // INLINE approval, in the transcript (no popup). Still an explicit per-action confirm - the engine
        // thread blocks on f.get() until you click Allow/Deny, exactly like the old modal.
        Platform.runLater(() -> {
            log("approval needed: " + tool.name() + " [" + tool.risk() + "]");
            Label q = mono("Allow  " + tool.name() + "  [" + tool.risk() + "] ?", 11, INK);
            Label detail = mono(String.valueOf(step.args()), 9, DIM);
            detail.setWrapText(true); detail.setMaxWidth(360);
            Button allow = pillButton("Allow");
            Button deny  = pillButton("Deny");
            HBox btns = new HBox(8, allow, deny); btns.setAlignment(Pos.CENTER_LEFT);
            VBox box = new VBox(6, q, detail, btns);
            box.setPadding(new Insets(10));
            box.setStyle(cardStyle());
            HBox rowc = new HBox(box); rowc.setAlignment(Pos.CENTER_LEFT);
            chat.getChildren().add(rowc); fadeIn(rowc);
            if (chatScroll != null) Platform.runLater(() -> chatScroll.setVvalue(1.0));
            allow.setOnAction(e -> { chat.getChildren().remove(rowc); log("approved: " + tool.name()); f.complete(true); });
            deny.setOnAction(e  -> { chat.getChildren().remove(rowc); log("denied: " + tool.name());  f.complete(false); });
        });
        try { return f.get(); } catch (Exception e){ return false; }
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
            ".scroll-pane .corner { -fx-background-color: transparent; }";
        return "data:text/css;base64," +
            java.util.Base64.getEncoder().encodeToString(css.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    // ---------- telemetry loop ----------
    private void startTelemetry(){
        Thread t = new Thread(() -> {
            com.sun.management.OperatingSystemMXBean os =
                (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            while (true) {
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

    /** start always-on "Hey Vyom" listening (needs Whisper). */
    private void startWakeWord(){
        if (!stt.available()) { log("voice off - whisper not set up"); return; }
        wake = new PortableVoice(stt);
        log("voice engine: portable (whisper + software barge-in)");
        wake.setListener(new Wake.Listener(){
            public void onCommand(String cmd){ Platform.runLater(() -> { lastInputVoice = true; setVoiceGlow(false); orb.setThinking(); submit(cmd); }); }
            public void onArmed(){ Platform.runLater(() -> {
                lastInputVoice = true;
                voiceState.setText("LISTENING…"); setVoiceGlow(true); armGlowTimeout();
                String ack = ACKS[(int)(Math.random()*ACKS.length)];   // answer when called by name
                addMsg("VYOM", ack);          // show instantly
                voiceOut.speakQuick(ack);     // speak instantly (no render delay)
            }); }
            public void onInterrupt(){ Platform.runLater(() -> stopSpeaking()); }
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
        PauseTransition p = new PauseTransition(Duration.seconds(6.5));
        p.setOnFinished(e -> setVoiceGlow(false));
        p.play();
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

    private void toggleVoice(){
        if (voiceIn.isListening()){
            voiceIn.stopListening(); orb.setVoiceActive(false); setVoiceGlow(false);
            voiceState.setText("TRANSCRIBING…"); orb.setThinking();
            log("transcribing voice…");
            new Thread(() -> {
                String text = "";
                try {
                    java.nio.file.Path wav = java.nio.file.Files.createTempFile("vyom-voice", ".wav");
                    java.nio.file.Path saved = voiceIn.saveWav(wav);
                    if (saved != null) text = stt.transcribe(saved);
                    java.nio.file.Files.deleteIfExists(wav);
                } catch (Exception ignored) {}
                final String heard = text;
                Platform.runLater(() -> {
                    if (wake != null) wake.setPaused(false);   // resume wake listening after SPEAK
                    voiceState.setText(idlePrompt());
                    if (!heard.isBlank()) {
                        lastInputVoice = true;
                        submit(heard);
                    } else {
                        orb.setIdle();
                        addMsg("VYOM", stt.available()
                                ? "(didn't catch that)"
                                : "(voice not set up - install whisper-cpp + a model)");
                    }
                });
            }, "vyom-stt").start();
        } else {
            if (wake != null) wake.setPaused(true);   // one mic user at a time
            voiceIn.startListening(); orb.setVoiceActive(true); setVoiceGlow(true);
            voiceState.setText("LISTENING…"); orb.setThinking();
            log("listening…");
        }
    }

    private void submit(String goal){
        if (vyom == null){ addMsg("VYOM","(engine still starting…)"); return; }
        dismissDetail();   // close any transient detail/picker panel; open MEDIA frames persist across commands
        addMsg("YASH", goal);
        long t0 = System.nanoTime();
        new Thread(() -> {
            String reply = vyom.run(goal);
            long ms = (System.nanoTime()-t0)/1_000_000;
            boolean cloud = vyom.lastUsedCloud();
            String winner = vyom.lastCloudWinner();
            Platform.runLater(() -> {
                routeLabel.setText(cloud ? (winner.isBlank() ? "CLOUD" : winner.toUpperCase()) : "LOCAL");
                routeLabel.setTextFill(Color.web(cloud ? BRIGHT : DIM));
                log("done in " + fmt(ms) + " · " + (cloud ? ("cloud:"+winner) : "local"));
                Matcher cm = CONSOLE_MARK.matcher(reply);
                if (cm.find()) {
                    runInConsole(cm.group(1), cm.group(2));
                    voiceOut.speak("Opening console",
                        d -> Platform.runLater(() -> typeMsg("VYOM", "Opening a console for: " + cm.group(1), d > 0 ? d : speechDurationMs("Opening console"))));
                } else if (reply.contains("VYOM_YT_PICK")) {
                    showYouTubePicker(reply);
                    voiceOut.speak("Here's what I found",
                        d -> Platform.runLater(() -> typeMsg("VYOM", "Here's what I found on YouTube.", d > 0 ? d : speechDurationMs("Here's what I found on YouTube"))));
                } else if (looksLikeYouTubePlay(reply)) {
                    maybePlayYouTube(reply);
                    voiceOut.speak("Playing from YouTube",
                        d -> Platform.runLater(() -> typeMsg("VYOM", "Playing from YouTube.", d > 0 ? d : speechDurationMs("Playing from YouTube"))));
                } else if (reply.contains("VYOM_YT_BROWSER")) {
                    openYouTubeInBrowser(reply);
                    voiceOut.speak("That one won't embed, opening it in your browser",
                        d -> Platform.runLater(() -> typeMsg("VYOM", "That one won't embed — opened it in your browser.", d > 0 ? d : speechDurationMs("opening in your browser"))));
                } else if (looksLikeVideo(reply)) {
                    // play the located video in the HUD frame; speak a clean line (not the marker/path)
                    maybePlayVideo(reply);
                    voiceOut.speak("Here is your video",
                        d -> Platform.runLater(() -> typeMsg("VYOM", "Here's your video.", d > 0 ? d : speechDurationMs("Here is your video"))));
                } else if (looksLikeImage(reply)) {
                    // don't echo the raw "image saved (...): /path"; show a clean line + animation
                    maybeShowImage(reply);
                    voiceOut.speak("Here is your image",
                        d -> Platform.runLater(() -> typeMsg("VYOM", "Here's your image.", d > 0 ? d : speechDurationMs("Here is your image"))));
                } else if (worthSpeaking(reply)) {
                    // type the text out letter-by-letter, over the voice's exact duration
                    voiceOut.speak(reply, d -> Platform.runLater(() -> typeMsg("VYOM", reply, d > 0 ? d : speechDurationMs(reply))));
                } else {
                    addMsg("VYOM", reply);    // not spoken -> show immediately
                }
            });
        }, "vyom-run").start();
    }

    // ---------- chat + activity ----------
    private void addMsg(String who, String text){ addBubble(who, text); }

    /** build a chat bubble with the given (possibly empty) text; return its body label. */
    private Label addBubble(String who, String text){
        boolean me = who.equals("YASH");
        Label body = new Label(text);
        body.setWrapText(true);
        body.setMaxWidth(280);
        body.setStyle("-fx-font-size:12px;-fx-font-family:"+MONO+";-fx-text-fill:"+(me?INK:BRIGHT)+";"
            +"-fx-background-color:"+(me?"rgba(140,170,210,0.10)":"rgba(240,144,46,0.10)")+";"
            +"-fx-background-radius:12;-fx-padding:8 12;"
            +"-fx-border-color:"+(me?"rgba(140,170,210,0.25)":"rgba(240,144,46,0.30)")+";-fx-border-radius:12;");
        Label meta = new Label((me?"YASH":"VYOM") + " · " + LocalTime.now().format(CLOCK));
        meta.setStyle("-fx-font-size:8px;-fx-font-family:"+MONO+";-fx-text-fill:"+DIM+";-fx-padding:0 4;");
        VBox bubble = new VBox(2, body, meta);
        bubble.setAlignment(me ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        HBox row = new HBox(bubble);
        row.setAlignment(me ? Pos.CENTER_RIGHT : Pos.CENTER_LEFT);
        chat.getChildren().add(row);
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
        voiceOut.stop();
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
        Matcher m = IMG_PATH.matcher(text);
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
        try {
            double W = fxLayer.getWidth(), H = fxLayer.getHeight();
            if (W <= 0 || H <= 0) { showThumbnail(f); return; }
            enforceCaps(false);
            boolean first = frames.isEmpty();

            Image img = new Image(f.toURI().toString());        // sync load: we need its real dimensions now
            double ar = (img.getWidth() > 0 && img.getHeight() > 0) ? img.getWidth() / img.getHeight() : 1.0;
            double[] g = imageStage(ar);
            double cw = g[0], ch = g[1], frameCX = g[2], frameCY = g[3], pad = g[4];
            double fw = cw + 2 * pad, fh = ch + 2 * pad;
            if (fw < 220 || ch < 120) { showThumbnail(f); return; }   // window too small to stage it big

            double cascade = cascadeFor();
            double scale = 0.60, tx = -W * 0.30;
            double orbR  = Math.min(W, H) * 0.34 * scale;
            double emitX = W / 2 + tx + orbR * 0.8, emitY = H / 2;
            if (first) animateOrb(tx, scale);            // shift the orb aside only for the first frame

            ImageView iv = new ImageView(img);
            iv.setPreserveRatio(true); iv.setSmooth(true);
            iv.setFitWidth(cw); iv.setFitHeight(ch);
            StackPane frame = new StackPane(iv);
            frame.setPadding(new Insets(pad));
            frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
            frame.setStyle("-fx-background-color:rgba(10,6,3,0.78);-fx-background-radius:14;"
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
            for (MediaFrame m : frames) if ("youtube".equals(m.kind)) { web++; if (oldestWeb == null) oldestWeb = m; }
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
        double emitX = W / 2 + tx + orbR * 0.8, emitY = H / 2;
        if (first) animateOrb(tx, scale);

        // ---- playback controls (burnt-orange). Each consumes its own clicks; the VIDEO frame itself has
        //      NO click-to-dismiss (unlike photos) - a video is dismissed via the ✕ button or next command. ----
        String btn = "-fx-background-color:rgba(10,6,3,0.72);-fx-text-fill:"+BRIGHT+";-fx-font-size:12px;"
                   + "-fx-background-radius:18;-fx-border-color:"+AMBER+";-fx-border-width:1;-fx-border-radius:18;"
                   + "-fx-cursor:hand;-fx-padding:3 9 3 9;";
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
        bar.setStyle("-fx-background-color:rgba(8,4,2,0.62);-fx-background-radius:0 0 12 12;");
        bar.setOnMousePressed(e -> e.consume());   // consume so bar clicks never reach the frame's double-click
        bar.setOnMouseClicked(e -> e.consume());

        // Pin ALL controls to the BOTTOM via a mouse-transparent overlay: its empty center lets a
        // double-click reach the video (fullscreen), and only the bottom bar intercepts clicks.
        BorderPane overlay = new BorderPane();
        overlay.setPickOnBounds(false);
        overlay.setBottom(bar);

        // ✕ close (stays TOP-RIGHT): closes just THIS frame (clean release: stop audio + dispose).
        Button close = new Button("✕");
        close.setStyle(btn);
        close.setOnAction(e -> closeFrame(mf));
        close.setOnMouseClicked(e -> e.consume());

        StackPane frame = new StackPane(mv, overlay, close);   // MediaView is child(0) so reposition/fill refits it
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(6, 6, 0, 0));
        frame.setPadding(new Insets(pad));
        frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
        frame.setStyle("-fx-background-color:rgba(10,6,3,0.85);-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        frame.setEffect(glow(34, 0.5));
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
        try {
            if (java.awt.Desktop.isDesktopSupported()
                    && java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE))
                java.awt.Desktop.getDesktop().browse(java.net.URI.create(url));
            else new ProcessBuilder("open", url).start();
        } catch (Exception e) {
            try { new ProcessBuilder("open", url).start(); } catch (Exception ignored) {}
        }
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
        double emitX = W / 2 + tx + orbR * 0.8, emitY = H / 2;
        if (first) animateOrb(tx, scale);

        String btn = "-fx-background-color:rgba(10,6,3,0.72);-fx-text-fill:"+BRIGHT+";-fx-font-size:12px;"
                   + "-fx-background-radius:18;-fx-border-color:"+AMBER+";-fx-border-width:1;-fx-border-radius:18;"
                   + "-fx-cursor:hand;-fx-padding:3 9 3 9;";
        Button full  = new Button("⛶");         full.setStyle(btn);  full.setOnAction(e -> toggleFullscreen(mf));
        Button openb = new Button("⧉ browser"); openb.setStyle(btn); openb.setOnAction(e -> openBrowser(watchUrl));
        HBox row = new HBox(8, full, openb); row.setAlignment(Pos.CENTER_LEFT);
        VBox bar = new VBox(row);
        bar.setPadding(new Insets(6, 30, 8, 12));   // extra right pad so buttons clear the resize grip
        bar.setStyle("-fx-background-color:rgba(8,4,2,0.62);-fx-background-radius:0 0 12 12;");
        bar.setOnMousePressed(e -> e.consume()); bar.setOnMouseClicked(e -> e.consume());
        BorderPane overlay = new BorderPane(); overlay.setPickOnBounds(false); overlay.setBottom(bar);

        Button close = new Button("✕"); close.setStyle(btn);
        close.setOnAction(e -> closeFrame(mf)); close.setOnMouseClicked(e -> e.consume());

        StackPane frame = new StackPane(web, overlay, close);   // WebView is child(0) so reposition/fill refits it
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(6, 6, 0, 0));
        frame.setPadding(new Insets(pad));
        frame.setPrefSize(fw, fh); frame.setMaxSize(fw, fh); frame.setMinSize(fw, fh);
        frame.setStyle("-fx-background-color:rgba(10,6,3,0.85);-fx-background-radius:14;"
                     + "-fx-border-color:"+AMBER+";-fx-border-width:1.5;-fx-border-radius:14;");
        frame.setEffect(glow(34, 0.5));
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
        boolean listening = (wake != null && wake.isRunning() && !wake.isPaused())
                         || (voiceIn != null && voiceIn.isListening());
        if (!listening) { mediaHoldsMic = false; return; }
        mediaHoldsMic = true;
        if (voiceIn != null && voiceIn.isListening()) {
            voiceIn.stopListening(); orb.setVoiceActive(false); setVoiceGlow(false);
        }
        if (wake != null) { wake.setPaused(true); wake.disarm(); }
    }

    /** Video closed (any teardown path): resume the mic to its PRIOR state - only if media paused it and the
     *  user isn't currently typing (the typing handler owns the mic while the command box is focused). */
    private void resumeMicAfterMedia(){
        if (!mediaHoldsMic) return;
        mediaHoldsMic = false;
        if (wake != null && wake.isRunning() && !cmdFocused) wake.setPaused(false);
    }

    // mic ref-count: pause the mic when the FIRST audio frame opens, resume only when the LAST one closes.
    private void openAudio(){ micAudioCount++; if (micAudioCount == 1) pauseMicForMedia(); }
    private void closeAudio(){ micAudioCount--; if (micAudioCount <= 0) { micAudioCount = 0; resumeMicAfterMedia(); } }

    /** Close ONE frame (✕, error, cap-eviction): exit fullscreen if it's the fullscreen one, stop its idle,
     *  release its player/web (stop audio + dispose), burst its node, drop the mic ref-count, and re-center the
     *  orb when it was the last frame. Idempotent (a frame not in the list is ignored). */
    private void closeFrame(MediaFrame mf){
        if (mf == null || !frames.remove(mf)) return;
        boolean wasAudio = mf.hasAudio();
        if (fullscreenFrame == mf) {
            fullscreenFrame = null; stopIdle(mf);
            if (rootStack != null) rootStack.setCursor(Cursor.DEFAULT);
            if (stage != null && stage.isFullScreen()) stage.setFullScreen(false);   // listener sees fullscreenFrame==null -> no-op
        }
        stopIdle(mf);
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

    // ---------- live console frame: run a shell command inside Vyom (stream output + type input) ----------

    /** Run {@code command} in a console frame: streams stdout/stderr live, a bottom input line writes to the
     *  process stdin (for "press ENTER"/replug prompts), a — minimizes to a chip, ✕ stops+closes, and the
     *  final result is posted to the chat. Self-contained (its own frame in fxLayer; never a MediaFrame). */
    private void runInConsole(String title, String command){
        if (fxLayer == null || fxLayer.getWidth() <= 0) { addMsg("VYOM", "Can't open a console right now."); return; }
        double W = fxLayer.getWidth(), H = fxLayer.getHeight();

        TextArea out = new TextArea();
        out.setEditable(false); out.setWrapText(false);
        out.setStyle("-fx-control-inner-background:#0b0704;-fx-background-color:#0b0704;-fx-text-fill:"+INK+";"
                   + "-fx-font-family:"+MONO+";-fx-font-size:11px;-fx-highlight-fill:rgba(240,144,46,0.35);");
        VBox.setVgrow(out, Priority.ALWAYS);

        TextField in = new TextField();
        in.setPromptText("type + Enter to answer the task (e.g. just Enter to continue)…");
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
            ProcessBuilder pb = new ProcessBuilder("/bin/bash", "-lc", command);
            pb.redirectErrorStream(true);
            proc = pb.start();
            writer = new java.io.BufferedWriter(new java.io.OutputStreamWriter(proc.getOutputStream()));
        } catch (Exception ex) {
            out.appendText("Failed to start: " + ex.getMessage() + "\n");
            addMsg("VYOM", "Couldn't start the task: " + ex.getMessage());
            return;
        }
        final Process fproc = proc; final java.io.BufferedWriter fwriter = writer;
        out.appendText("$ " + command + "\n");

        in.setOnAction(e -> {
            String line = in.getText(); in.clear();
            try { fwriter.write(line); fwriter.newLine(); fwriter.flush(); } catch (Exception ignored) {}
            out.appendText(line + "\n"); out.setScrollTop(Double.MAX_VALUE);
        });

        final StringBuilder tail = new StringBuilder();
        Thread reader = new Thread(() -> {
            try (java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(fproc.getInputStream()))) {
                String ln;
                while ((ln = br.readLine()) != null) {
                    final String l = ln;
                    synchronized (tail) { tail.append(l).append('\n'); if (tail.length() > 6000) tail.delete(0, tail.length() - 6000); }
                    Platform.runLater(() -> { out.appendText(l + "\n"); out.setScrollTop(Double.MAX_VALUE); });
                }
            } catch (Exception ignored) {}
            int code; try { code = fproc.waitFor(); } catch (Exception e) { code = -1; }
            final int fcode = code;
            Platform.runLater(() -> {
                in.setDisable(true); in.setPromptText("task finished (exit " + fcode + ")");
                ttl.setText("● " + title + "  (done)");
                String result; synchronized (tail) { result = extractConsoleResult(tail.toString()); }
                addMsg("VYOM", result != null ? result : (title + " finished (exit " + fcode + ")."));
            });
        }, "vyom-console");
        reader.setDaemon(true); reader.start();

        final StackPane[] chip = new StackPane[1];
        minB.setOnAction(e -> {
            frame.setVisible(false); frame.setManaged(false);
            Label c = mono("▶ " + title + "  (running — click to open)", 10, BRIGHT);
            HBox cb = new HBox(c); cb.setPadding(new Insets(6, 12, 6, 12));
            cb.setStyle("-fx-background-color:rgba(10,6,3,0.92);-fx-background-radius:14;"
                      + "-fx-border-color:"+AMBER+";-fx-border-width:1;-fx-border-radius:14;-fx-cursor:hand;");
            StackPane cs = new StackPane(cb);
            cs.setLayoutX(24); cs.setLayoutY(Math.max(0, fxLayer.getHeight() - 70));
            cb.setOnMouseClicked(ev -> { fxLayer.getChildren().remove(cs); frame.setVisible(true); frame.setManaged(true); frame.toFront(); });
            chip[0] = cs; fxLayer.getChildren().add(cs);
        });
        clsB.setOnAction(e -> {
            try { fproc.destroy(); } catch (Exception ignored) {}
            if (chip[0] != null) fxLayer.getChildren().remove(chip[0]);
            fxLayer.getChildren().remove(frame);
        });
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

    /** animate the orb node (Canvas) - shift and scale, eased. */
    private void animateOrb(double tx, double scale){
        TranslateTransition tt = new TranslateTransition(Duration.millis(520), orb);
        tt.setToX(tx); tt.setInterpolator(Interpolator.EASE_BOTH); tt.play();
        ScaleTransition sc = new ScaleTransition(Duration.millis(520), orb);
        sc.setToX(scale); sc.setToY(scale); sc.setInterpolator(Interpolator.EASE_BOTH); sc.play();
    }

    /**
     * Geometry for the shown image, staged in the open area LEFT of the transcript/activity rail,
     * ABOVE the bottom voice bar, and BELOW the top telemetry bar. It may overlap the orb (which
     * lives in that open area) but never the HUD panels. Returns [contentW, contentH, cx, cy, pad].
     */
    /** [stageL, stageR, stageT, stageB] - the open area between the HUD panels, clamped to the window. */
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
        if (frames.size() == 1) orb.setTranslateX(-W * 0.30);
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

    /** collapse a frame and scatter particles; one flies back into the orb. */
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
                b.append("STT active: ").append(v.activeStt()).append("\nTTS active: ").append(v.activeTts()).append("\n\nSTT pool:\n");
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
            voiceOut.speak("Image saved", d -> Platform.runLater(() -> typeMsg("VYOM", "Image saved.", d > 0 ? d : speechDurationMs("Image saved"))));
        });
        dont.setOnAction(e -> {
            chat.getChildren().remove(row);
            try { java.nio.file.Files.deleteIfExists(f.toPath()); } catch (Exception ignored) {}
            log("discarded (not saved): " + f.getName());
            voiceOut.speak("Image discarded", d -> Platform.runLater(() -> typeMsg("VYOM", "Image discarded.", d > 0 ? d : speechDurationMs("Image discarded"))));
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

    private String cardStyle(){
        return "-fx-background-color:"+GLASS+";-fx-background-radius:16;"
             + "-fx-border-color:"+STROKE+";-fx-border-radius:16;";
    }
    private VBox titledCard(String title, Node content){
        Label t = mono(title, 9, DIM);
        t.setStyle(t.getStyle()+"-fx-padding:0 0 2 2;");
        VBox box = new VBox(6, t, content);
        box.setPadding(new Insets(12));
        box.setStyle(cardStyle());
        box.setEffect(glow(22,0.18));
        return box;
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
    private String okPill(){ return "-fx-background-color:rgba(240,144,46,0.06);-fx-background-radius:11;-fx-border-color:"+STROKE+";-fx-border-radius:11;"; }
    private String warnPill(){ return "-fx-background-color:rgba(224,96,58,0.10);-fx-background-radius:11;-fx-border-color:rgba(224,96,58,0.55);-fx-border-radius:11;"; }
    private HBox chip(Node dot, Node label){
        HBox h = new HBox(6, dot, label);
        h.setAlignment(Pos.CENTER);
        h.setPadding(new Insets(4,10,4,8));
        h.setStyle("-fx-background-color:rgba(240,144,46,0.06);-fx-background-radius:11;"
                 +"-fx-border-color:"+STROKE+";-fx-border-radius:11;");
        return h;
    }
    private Label backendChip(String name){
        Label l = new Label(name);
        l.setUserData(name);
        return l;
    }
    private void setChip(Node n, boolean on){
        Label l = (Label) n;
        l.setStyle("-fx-font-size:10px;-fx-font-family:"+MONO+";-fx-padding:5 12;-fx-background-radius:12;-fx-border-radius:12;"
            + (on ? "-fx-text-fill:"+BRIGHT+";-fx-background-color:rgba(240,144,46,0.12);-fx-border-color:"+STROKE+";"
                  : "-fx-text-fill:#5c4526;-fx-background-color:transparent;-fx-border-color:rgba(240,144,46,0.12);"));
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
    private String micStyle(boolean active){
        String border = active ? BRIGHT : "rgba(240,144,46,0.5)";
        String bg = active ? "rgba(240,144,46,0.18)" : "rgba(240,144,46,0.04)";
        return "-fx-border-color:"+border+";-fx-border-radius:26;-fx-background-radius:26;-fx-background-color:"+bg+";"
             + "-fx-text-fill:"+(active?BRIGHT:AMBER)+";-fx-padding:12 30;-fx-font-size:13px;-fx-font-family:"+MONO+";-fx-cursor:hand;";
    }
    private void fadeIn(Node n){
        FadeTransition f = new FadeTransition(Duration.millis(280), n);
        f.setFromValue(0); f.setToValue(1); f.play();
    }
    private String fmt(long ms){ return ms<1000 ? ms+"ms" : String.format("%.1fs", ms/1000.0); }
    private Region spacer(){ Region r=new Region(); HBox.setHgrow(r, Priority.ALWAYS); return r; }

    @Override
    public void stop(){ if (wake != null) wake.stop(); ollama.shutdown(); }

    public static void main(String[] args){ launch(args); }
}
