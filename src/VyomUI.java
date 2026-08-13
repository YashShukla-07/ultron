import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.stage.Stage;

import java.util.Scanner;

/**
 * VyomUI - the unified Vyom app. Click the icon -> this opens -> the real Vyom engine
 * runs inside it. The orb is Vyom's face; it reacts to voice and narrates the engine's
 * work through gestures.
 *
 * Default package so it can construct VyomEngine (which uses the default-package engine
 * classes) directly. Build together with the engine:
 *   cd ~/ALPHAP/ultron && javac --module-path $PATH_TO_FX/lib \
 *       --add-modules javafx.controls -d out src/*.java
 *   java  --module-path $PATH_TO_FX/lib --add-modules javafx.controls -cp out VyomUI
 */
public class VyomUI extends Application {

    private Orb orb;
    private VoiceInput voiceIn;
    private VoiceOutput voiceOut;
    private final SpeechToText stt = new SpeechToText();
    private VyomEngine vyom;
    private final OllamaManager ollama = new OllamaManager();

    private Label procLabel, procSub, voiceState, modelLabel, toolLabel;
    private VBox chat;
    private ScrollPane chatScroll;

    @Override
    public void start(Stage stage) {
        ollama.ensureUp();   // start ollama if not already running
        orb = new Orb(760, 760);
        voiceIn = new VoiceInput();
        voiceOut = new VoiceOutput();

        // build the real engine on a background thread (it starts VMs/plugins etc.)
        Scanner sharedIn = new Scanner(System.in);
        new Thread(() -> {
            vyom = new VyomEngine(sharedIn);
            vyom.setListener(new VyomEngine.Listener() {
                public void onStatus(String line){ Platform.runLater(() -> log(line)); }
                public void onPhase(String phase){ Platform.runLater(() -> applyPhase(phase)); }
            });
            Platform.runLater(() -> {
                if (toolLabel!=null) toolLabel.setText(vyom.toolCount()+" TOOLS");
                addMsg("VYOM", "Core online. " + vyom.toolCount() + " tools ready.");
            });
        }, "vyom-engine-init").start();

        voiceIn.setLevelListener(level -> orb.setVoiceLevel(level));

        stage.setScene(buildScene());
        stage.setTitle("Vyom");
        stage.show();
    }

    private void applyPhase(String phase){
        switch (phase){
            case "thinking" -> { orb.setThinking(); setProc("THINKING","reasoning"); }
            case "unload"   -> { orb.setUnload();   setProc("UNLOADING","freeing model"); }
            case "download" -> { orb.setDownload(); setProc("LOADING","loading model"); }
            case "speaking" -> { orb.setSpeaking(); setProc("WORKING","executing"); }
            default          -> { orb.setIdle();     setProc("IDLE","all systems nominal"); }
        }
    }

    private Scene buildScene() {
        // ORB fills the window (background layer)
        StackPane orbHost = new StackPane(orb);
        orb.widthProperty().bind(orbHost.widthProperty());
        orb.heightProperty().bind(orbHost.heightProperty());

        // ---- HUD overlay ----
        // top bar
        Label brand = new Label("व्योम");
        brand.setStyle("-fx-font-size:24px;-fx-text-fill:#F0902E;-fx-font-family:'Georgia';");
        modelLabel = tag("qwen2.5-7b");
        toolLabel = tag("… tools");
        HBox top = new HBox(20, brand, spacer(), modelLabel, toolLabel);
        top.setAlignment(Pos.CENTER_LEFT);
        top.setPadding(new Insets(14,20,0,20));

        // process status (top-right feel via right alignment under top bar)
        procLabel = new Label("BOOTING");
        procLabel.setStyle("-fx-font-size:13px;-fx-text-fill:#F0902E;-fx-font-family:'monospace';");
        procSub = new Label("starting engine…");
        procSub.setStyle("-fx-font-size:10px;-fx-text-fill:#b56320;-fx-font-family:'monospace';");
        VBox proc = new VBox(2, procLabel, procSub);
        proc.setAlignment(Pos.CENTER_RIGHT);
        proc.setPadding(new Insets(6,20,0,0));

        // chat (right side, scrolling)
        chat = new VBox(8);
        chat.setPadding(new Insets(10));
        chatScroll = new ScrollPane(chat);
        chatScroll.setFitToWidth(true);
        chatScroll.setPrefWidth(320);
        chatScroll.setStyle("-fx-background:transparent;-fx-background-color:transparent;");
        chatScroll.setMaxHeight(280);

        // voice-first controls
        voiceState = new Label("TAP TO SPEAK");
        voiceState.setStyle("-fx-font-size:12px;-fx-text-fill:#F0902E;-fx-font-family:'monospace';");
        Label mic = new Label("◉  SPEAK");
        mic.setStyle("-fx-border-color:rgba(230,122,34,0.5);-fx-border-radius:24;-fx-text-fill:#F0902E;"
            +"-fx-padding:12 26;-fx-font-size:13px;-fx-font-family:'monospace';-fx-cursor:hand;");
        mic.setOnMouseClicked(e -> toggleVoice());

        TextField cmd = new TextField();
        cmd.setPromptText("type command (secondary)…");
        cmd.setMaxWidth(360);
        cmd.setStyle("-fx-background-color:rgba(230,122,34,0.05);-fx-text-fill:#F0902E;"
            +"-fx-prompt-text-fill:#7a481a;-fx-border-color:transparent transparent rgba(230,122,34,0.35) transparent;");
        cmd.setOnAction(e -> { String t=cmd.getText().strip(); if(!t.isEmpty()){ submit(t); cmd.clear(); } });

        VBox voice = new VBox(8, voiceState, mic, cmd);
        voice.setAlignment(Pos.CENTER);
        voice.setPadding(new Insets(0,0,18,0));

        // layout: top + proc pinned top; chat pinned right; voice pinned bottom; orb fills
        BorderPane hud = new BorderPane();
        VBox topStack = new VBox(top, proc);
        hud.setTop(topStack);
        hud.setRight(chatScroll);
        BorderPane.setAlignment(chatScroll, Pos.CENTER_RIGHT);
        BorderPane.setMargin(chatScroll, new Insets(0,14,0,0));
        hud.setBottom(voice);
        hud.setPickOnBounds(false);   // let clicks pass to orb where empty

        StackPane rootStack = new StackPane(orbHost, hud);
        rootStack.setBackground(new Background(new BackgroundFill(Color.web("#040201"), CornerRadii.EMPTY, Insets.EMPTY)));

        return new Scene(rootStack, 980, 900);
    }

    private void toggleVoice(){
        if (voiceIn.isListening()){
            // stop recording, then transcribe the captured speech and run it as a command
            voiceIn.stopListening(); orb.setVoiceActive(false);
            voiceState.setText("TRANSCRIBING…"); orb.setThinking();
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
                    voiceState.setText("TAP TO SPEAK");
                    if (!heard.isBlank()) {
                        submit(heard);                 // same path as typed input: chat + run() + speak
                    } else {
                        orb.setIdle();
                        addMsg("VYOM", stt.available()
                                ? "(didn't catch that)"
                                : "(voice not set up - install whisper-cpp + a model)");
                    }
                });
            }, "vyom-stt").start();
        } else {
            voiceIn.startListening(); orb.setVoiceActive(true);
            voiceState.setText("LISTENING…"); orb.setThinking();
        }
    }

    /** send a command to the real engine on a worker thread. */
    private void submit(String goal){
        if (vyom == null){ addMsg("VYOM","(engine still starting…)"); return; }
        addMsg("YASH", goal);
        new Thread(() -> {
            String reply = vyom.run(goal);
            Platform.runLater(() -> {
                addMsg("VYOM", reply);
                voiceOut.speak(reply);
            });
        }, "vyom-run").start();
    }

    // ---- helpers ----
    private void setProc(String a, String b){ procLabel.setText(a); procSub.setText(b); }
    private void log(String s){ /* could append to a log panel */ }
    private void addMsg(String who, String text){
        Label l = new Label(who + " ▸ " + text);
        l.setWrapText(true);
        l.setMaxWidth(300);
        l.setStyle("-fx-font-size:11px;-fx-font-family:'monospace';-fx-text-fill:"
            + (who.equals("YASH") ? "#a9c4e0;" : "#d99340;"));
        chat.getChildren().add(l);
        if (chatScroll!=null) Platform.runLater(() -> chatScroll.setVvalue(1.0));
    }
    private Label tag(String t){
        Label l = new Label(t);
        l.setStyle("-fx-font-size:10px;-fx-text-fill:#F0902E;-fx-font-family:'monospace';"
            +"-fx-border-color:rgba(230,122,34,0.3);-fx-padding:3 8;");
        return l;
    }
    private Region spacer(){ Region r=new Region(); HBox.setHgrow(r, Priority.ALWAYS); return r; }

    @Override
    public void stop(){ ollama.shutdown(); }

    public static void main(String[] args){ launch(args); }
}
