import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.RadialGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.ArcType;

/**
 * AgentOrb - a small, DISTINCT, animated emblem for each background agent, in the HUD's burnt-orange
 * style. Each agent has its own motif (not just a tint of the same orb):
 *   PRAHARI - a radar sweep with pinging rings (the health watchdog)
 *   KAVACH  - a rotating hex shield (the security shield)
 *   NETRA   - a scanning, blinking eye (the vision agent; नेत्र = "eye")
 *   VAANI   - a glowing audio equalizer (the voice agent; वाणी = "voice")
 * setWarn(true) turns the emblem OFFRED - the same red its chip uses - when the agent is degraded.
 * Style: a hot radial-gradient core, gradient-filled motif, a soft two-pass bloom, orbiting sparks,
 * and a faint halo ring so all four read as members of the same family.
 */
public class AgentOrb extends Canvas {

    public enum Kind { PRAHARI, KAVACH, NETRA, VAANI }

    // warm base color per kind (RGB 0..1); all share the OFFRED warn color.
    private static final double[][] BASE = {
        {1.00, 0.62, 0.26},   // prahari - amber
        {1.00, 0.80, 0.36},   // kavach  - gold
        {1.00, 0.50, 0.22},   // netra   - orange
        {1.00, 0.86, 0.50},   // vaani   - pale gold
    };
    private static final double[] WARN = {224/255.0, 96/255.0, 58/255.0};
    private static final CycleMethod NC = CycleMethod.NO_CYCLE;

    private final Kind kind;
    private final GraphicsContext g;
    private volatile boolean warn = false;
    private volatile boolean dirty = true;   // needs a (re)draw? static agents draw once, then only on state change
    private double t = 0;
    private double irisDX = 0, irisDY = 0;                     // netra: smoothed iris offset toward the cursor
    private volatile boolean speaking = false;                 // vaani: is Vyom talking right now?
    private double voiceGain = 0.14;                           // vaani: smoothed loud-when-speaking envelope
    // last pointer position in scene coords (shared - one scene); NaN until the first mouse move.
    private static volatile double ptrSceneX = Double.NaN, ptrSceneY = Double.NaN;

    @SuppressWarnings("this-escape")   // JavaFX Canvas.getGraphicsContext2D() in the ctor; AgentOrb is not subclassed further
    public AgentOrb(double size, Kind kind){
        super(size, size);
        this.kind = kind;
        this.g = getGraphicsContext2D();
        // STATIC agents (prahari/kavach/netra) draw ONE frozen frame -> ~0 GPU. Freeze their clock at a nice pose.
        // Only VAANI animates, and only while Vyom speaks. No blur effect (that re-rasterises per frame).
        if (kind != Kind.VAANI) t = 1.35;
        start();
    }

    /** watch the whole scene's pointer so netra's iris can look toward the cursor. */
    private void trackCursor(){
        sceneProperty().addListener((o, oldSc, sc) -> {
            if (sc == null) return;
            javafx.event.EventHandler<javafx.scene.input.MouseEvent> h =
                e -> { ptrSceneX = e.getSceneX(); ptrSceneY = e.getSceneY(); };
            sc.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_MOVED, h);
            sc.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_DRAGGED, h);
        });
    }

    /** degraded/down -> OFFRED (matches the chip); ok -> the agent's warm base. */
    public void setWarn(boolean w){ if (w != warn) { warn = w; dirty = true; } }   // recolour -> one redraw

    /** vaani: Vyom's TTS started/stopped - the equalizer animates while it speaks, settles static when silent. */
    public void setSpeaking(boolean s){ this.speaking = s; dirty = true; }

    private double[] rgb(){ return warn ? WARN : BASE[kind.ordinal()]; }
    private Color col(double a){ double[] c = rgb(); return Color.color(c[0], c[1], c[2], clamp(a)); }
    /** the agent's hue lifted toward white by k (0..1) - for hot cores / bright edges. */
    private Color lit(double k, double a){
        double[] c = rgb();
        return Color.color(c[0]+(1-c[0])*k, c[1]+(1-c[1])*k, c[2]+(1-c[2])*k, clamp(a));
    }
    private Color glowColor(){ double[] c = rgb(); return Color.color(c[0], c[1], c[2], 0.7); }
    private static double clamp(double x){ return x < 0 ? 0 : (x > 1 ? 1 : x); }
    /** deterministic 0..1 hash of a bar index + salt - gives each bar its own stable phase/frequency. */
    private static double hash(int k, int s){ double x = Math.sin(k * 12.9898 + s * 78.233) * 43758.5453; return x - Math.floor(x); }

    private void start(){
        new AnimationTimer(){ long last = 0;
            @Override public void handle(long now){
                if (VyomUI.RENDER_PAUSED) return;       // window not visible -> don't draw at all
                if (!VyomUI.AGENTS_ACTIVE) return;      // HUD hidden (browser focused) -> don't draw at all
                // LIVE only for Vaani while Vyom speaks (or the bars are still settling). Everything else is static:
                // it draws one frame when `dirty` (init / warn / speak-toggle) and then costs nothing.
                boolean live = (kind == Kind.VAANI) && (speaking || voiceGain > 0.16);
                if (!live && !dirty) return;
                if (now - last < 33_000_000L) return;   // ~30fps cap when it actually draws
                last = now;
                if (live) t += 0.033;                   // only Vaani advances its clock
                draw();
                dirty = false;
            }}.start();
    }

    private void draw(){
        double w = getWidth(), h = getHeight(); if (w <= 0 || h <= 0) return;
        g.clearRect(0, 0, w, h);
        double cx = w / 2, cy = h / 2, R = Math.min(w, h) * 0.32;
        haloGlow(cx, cy, R);                       // DRAWN outer glow (replaces the old blur effect)
        haloRing(cx, cy, R);                       // shared faint frame - cohesion across the family
        gyroAccent(cx, cy, R);                     // JARVIS tilted reactor ring (matches the new orb)
        hudTicks(cx, cy, R);                       // HUD tick ring (matches the new orb)
        switch (kind){
            case PRAHARI: radar(cx, cy, R); break;
            case KAVACH:  shield(cx, cy, R); break;
            case NETRA:   eye(cx, cy, R); break;
            case VAANI:   waves(cx, cy, R); break;
        }
    }

    // ---------- shared style helpers ----------

    private void haloRing(double cx, double cy, double R){
        g.setStroke(col(0.10)); g.setLineWidth(1);
        g.strokeOval(cx - R * 1.28, cy - R * 1.28, R * 2.56, R * 2.56);
    }

    /** JARVIS tilted reactor ring around the emblem (static) - ties every agent to the new orb's look. */
    private void gyroAccent(double cx, double cy, double R){
        double rad = R * 1.14, sq = 0.42;
        g.save(); g.translate(cx, cy); g.rotate(-24);
        g.setStroke(col(0.10));      g.setLineWidth(2.4); g.strokeOval(-rad, -rad*sq, rad*2, rad*2*sq);
        g.setStroke(lit(0.35, 0.30)); g.setLineWidth(0.9); g.strokeOval(-rad, -rad*sq, rad*2, rad*2*sq);
        g.restore();
    }
    /** faint HUD tick ring, like the orb's. */
    private void hudTicks(double cx, double cy, double R){
        g.setStroke(col(0.14)); g.setLineWidth(0.7);
        for (int k = 0; k < 36; k++){ double a = k * Math.PI / 18, r0 = R * 1.34, r1 = R * (k % 9 == 0 ? 1.44 : 1.39);
            g.strokeLine(cx + Math.cos(a) * r0, cy + Math.sin(a) * r0, cx + Math.cos(a) * r1, cy + Math.sin(a) * r1); }
    }

    /** Soft outer glow, DRAWN as a radial gradient (not a blur effect) so it's cheap on a per-frame canvas.
     *  Gently breathes so the emblem feels alive. Fades to transparent well inside the canvas edge. */
    private void haloGlow(double cx, double cy, double R){
        double breath = 0.82 + 0.18 * Math.sin(t * 1.6);
        double gr = R * 1.5;
        double[] c = rgb();
        RadialGradient rg = new RadialGradient(0, 0, cx, cy, gr, false, NC,
            new Stop(0.0, col(0.30 * breath)),
            new Stop(0.5, col(0.12 * breath)),
            new Stop(1.0, Color.color(c[0], c[1], c[2], 0)));
        g.setFill(rg); g.fillOval(cx - gr, cy - gr, gr * 2, gr * 2);
    }

    /** hot core: white-hot centre -> agent hue -> transparent. */
    private void coreGlow(double cx, double cy, double r, double intensity){
        RadialGradient rg = new RadialGradient(0, 0, cx, cy, r, false, NC,
            new Stop(0.0, lit(0.7, 0.95 * intensity)),
            new Stop(0.4, col(0.55 * intensity)),
            new Stop(1.0, col(0.0)));
        g.setFill(rg); g.fillOval(cx - r, cy - r, r * 2, r * 2);
    }

    /** two-pass stroke: a soft wide bloom under a crisp bright line. */
    private void glowOval(double x, double y, double w, double h, double a, double lw){
        g.setStroke(col(a * 0.28)); g.setLineWidth(lw * 2.8); g.strokeOval(x, y, w, h);
        g.setStroke(lit(0.35, a));  g.setLineWidth(lw);       g.strokeOval(x, y, w, h);
    }
    private void glowPath(double a, double lw){   // strokes the CURRENT path twice
        g.setStroke(col(a * 0.28)); g.setLineWidth(lw * 2.8); g.stroke();
        g.setStroke(lit(0.35, a));  g.setLineWidth(lw);       g.stroke();
    }

    /** a few tiny sparks orbiting the emblem, twinkling. */
    private void sparks(double cx, double cy, double R, int n, double speed, double phase){
        for (int k = 0; k < n; k++){
            double a = t * speed + phase + k * (2 * Math.PI / n), rad = R * 1.18;
            double x = cx + Math.cos(a) * rad, y = cy - Math.sin(a) * rad;
            double tw = 0.45 + 0.55 * Math.sin(t * 3 + k * 1.7), s = 1.3 + 1.3 * tw;
            g.setFill(lit(0.4, 0.75 * tw)); g.fillOval(x - s, y - s, s * 2, s * 2);
        }
    }

    // ---------- PRAHARI: radar sweep + pinging rings ----------
    // ---------- PRAHARI: targeting reticle / scanner HUD (static) ----------
    private void radar(double cx, double cy, double R){
        coreGlow(cx, cy, R * 0.34, 0.85);
        for (int k = 1; k <= 3; k++){ double rr = R * (0.34 + k * 0.22); glowOval(cx - rr, cy - rr, rr * 2, rr * 2, 0.55 - k * 0.09, 1.0); }
        double gap = R * 0.18, arm = R * 0.98;                                    // crosshair with a centre gap
        g.setStroke(lit(0.3, 0.5)); g.setLineWidth(1.0);
        g.strokeLine(cx - arm, cy, cx - gap, cy); g.strokeLine(cx + gap, cy, cx + arm, cy);
        g.strokeLine(cx, cy - arm, cx, cy - gap); g.strokeLine(cx, cy + gap, cx, cy + arm);
        double br = R * 1.0, bl = R * 0.24;                                       // 4 corner target brackets
        g.setStroke(lit(0.4, 0.8)); g.setLineWidth(1.5);
        for (int s = 0; s < 4; s++){ double sx = (s % 2 == 0 ? -1 : 1), sy = (s < 2 ? -1 : 1), x = cx + sx * br, y = cy + sy * br;
            g.strokeLine(x, y, x - sx * bl, y); g.strokeLine(x, y, x, y - sy * bl); }
        double degs = (t * 34) % 360, rad = Math.toRadians(degs);                 // frozen scan wedge
        g.setFill(col(0.14)); g.fillArc(cx - R * 0.86, cy - R * 0.86, R * 1.72, R * 1.72, degs, 42, ArcType.ROUND);
        g.setStroke(lit(0.45, 0.9)); g.setLineWidth(1.5);
        g.strokeLine(cx, cy, cx + Math.cos(rad) * R * 0.86, cy - Math.sin(rad) * R * 0.86);
        for (int b = 0; b < 3; b++){ double ba = hash(b, 1) * 6.2832, brd = R * (0.4 + hash(b, 2) * 0.45);  // blips
            g.setFill(lit(0.5, 0.9)); g.fillOval(cx + Math.cos(ba) * brd - 2, cy - Math.sin(ba) * brd - 2, 4, 4); }
    }

    // ---------- KAVACH: rotating hex shield ----------
    // ---------- KAVACH: hex energy shield (static) ----------
    private void shield(double cx, double cy, double R){
        coreGlow(cx, cy, R * 0.45, 0.7);
        double rot = t * 0.1;
        hexPath(cx, cy, R * 0.96, rot);  g.setFill(col(0.09)); g.fill();   // translucent plate
        hexPath(cx, cy, R * 0.96, rot);  glowPath(0.95, 2.2);              // outer edge
        hexPath(cx, cy, R * 0.60, rot + 0.30); glowPath(0.55, 1.4);        // inner hex
        g.setStroke(col(0.30)); g.setLineWidth(0.8);                       // spokes to the vertices
        for (int i = 0; i < 6; i++){ double a = rot + i * Math.PI / 3; g.strokeLine(cx, cy, cx + Math.cos(a) * R * 0.96, cy + Math.sin(a) * R * 0.96); }
        for (int i = 0; i < 6; i++){ double a = rot + i * Math.PI / 3, x = cx + Math.cos(a) * R * 0.96, y = cy + Math.sin(a) * R * 0.96;   // vertex nodes
            g.setFill(lit(0.5, 0.9)); g.fillOval(x - 2.3, y - 2.3, 4.6, 4.6); }
        g.setFill(lit(0.6, 0.95)); g.fillOval(cx - 3.2, cy - 3.2, 6.4, 6.4);   // centre lock
    }
    private void hexPath(double cx, double cy, double r, double rot){
        g.beginPath();
        for (int i = 0; i <= 6; i++){
            double a = rot + i * Math.PI / 3, x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r;
            if (i == 0) g.moveTo(x, y); else g.lineTo(x, y);
        }
        g.closePath();
    }

    // ---------- NETRA: a static optical sensor / lens eye ----------
    private void eye(double cx, double cy, double R){
        // STATIC sensor eye: a machined optical lens - concentric bezels, aperture blades, a glowing pupil.
        double ew = R * 1.08, eh = R * 0.68, ir = R * 0.50;
        double ix = cx, iy = cy;

        coreGlow(cx, cy, R * 0.55, 0.40);
        g.save(); almond(cx, cy, ew, eh); g.clip();            // clip the lens to the almond aperture

        // lens body: dark well -> bright optical ring -> dark limbus
        RadialGradient lens = new RadialGradient(0, 0, ix, iy, ir, false, NC,
            new Stop(0.0, col(0.14)), new Stop(0.40, col(0.22)),
            new Stop(0.66, lit(0.4, 0.85)), new Stop(0.86, col(0.45)), new Stop(1.0, col(0.10)));
        g.setFill(lens); g.fillOval(ix - ir, iy - ir, ir * 2, ir * 2);

        // aperture blades - straight chords forming a machined iris polygon
        int blades = 9;
        g.setStroke(col(0.42)); g.setLineWidth(0.9);
        g.beginPath();
        for (int k = 0; k <= blades; k++){
            double a = k * (2 * Math.PI / blades) + 0.35;
            double x = ix + Math.cos(a) * ir * 0.60, y = iy + Math.sin(a) * ir * 0.60;
            if (k == 0) g.moveTo(x, y); else g.lineTo(x, y);
        }
        g.stroke();
        // radial sensor spokes to each blade vertex
        for (int k = 0; k < blades; k++){
            double a = k * (2 * Math.PI / blades) + 0.35;
            g.setStroke(col(0.30)); g.setLineWidth(0.6);
            g.strokeLine(ix + Math.cos(a) * ir * 0.60, iy + Math.sin(a) * ir * 0.60,
                         ix + Math.cos(a) * ir * 0.95, iy + Math.sin(a) * ir * 0.95);
        }
        // fine graduated ticks around the bezel
        for (int k = 0; k < 48; k++){
            double a = k * (Math.PI / 24);
            double r1 = ir * (k % 4 == 0 ? 0.80 : 0.86), r0 = ir * 0.92;
            g.setStroke(col(k % 4 == 0 ? 0.5 : 0.24)); g.setLineWidth(k % 4 == 0 ? 0.8 : 0.5);
            g.strokeLine(ix + Math.cos(a) * r0, iy + Math.sin(a) * r0,
                         ix + Math.cos(a) * r1, iy + Math.sin(a) * r1);
        }
        // concentric bezel rings
        g.setStroke(col(0.34)); g.setLineWidth(0.7);
        g.strokeOval(ix - ir * 0.95, iy - ir * 0.95, ir * 1.90, ir * 1.90);
        g.setStroke(lit(0.3, 0.5)); g.setLineWidth(0.9);
        g.strokeOval(ix - ir * 0.60, iy - ir * 0.60, ir * 1.20, ir * 1.20);   // aperture ring
        // limbal ring - crisp bright outer edge
        g.setStroke(lit(0.4, 0.7)); g.setLineWidth(1.5); g.strokeOval(ix - ir, iy - ir, ir * 2, ir * 2);

        // pupil: a glowing optical well with a hot centre
        double pd = ir * 0.34;
        RadialGradient pupil = new RadialGradient(0, 0, ix, iy, pd, false, NC,
            new Stop(0.0, lit(0.7, 0.98)), new Stop(0.28, lit(0.35, 0.6)),
            new Stop(0.55, Color.color(0, 0, 0, 0.85)), new Stop(1.0, col(0.35)));
        g.setFill(pupil); g.fillOval(ix - pd, iy - pd, pd * 2, pd * 2);
        g.setStroke(col(0.55)); g.setLineWidth(1.0); g.strokeOval(ix - pd, iy - pd, pd * 2, pd * 2);

        // a static horizontal scan line across the lens
        g.setStroke(lit(0.4, 0.5)); g.setLineWidth(0.8);
        g.strokeLine(ix - ir * 0.95, iy - ir * 0.30, ix + ir * 0.95, iy - ir * 0.30);

        // catchlight - fixed light source, upper-left
        g.setFill(lit(0.95, 0.85)); g.fillOval(ix - ir * 0.30, iy - ir * 0.40, ir * 0.22, ir * 0.22);
        g.restore();

        almond(cx, cy, ew, eh); glowPath(0.85, 2.0);             // lens housing outline
        // four corner index brackets around the housing
        double bw = ew * 0.9, bh = eh * 1.25, br = 5;
        g.setStroke(col(0.35)); g.setLineWidth(1.0);
        for (int sx = -1; sx <= 1; sx += 2) for (int sy = -1; sy <= 1; sy += 2){
            double x = cx + sx * bw, y = cy + sy * bh;
            g.strokeLine(x, y, x - sx * br, y); g.strokeLine(x, y, x, y - sy * br);
        }
    }
    /** an almond outline (two Bézier lids) as the current path. */
    private void almond(double cx, double cy, double ew, double eh){
        g.beginPath();
        g.moveTo(cx - ew, cy);
        g.bezierCurveTo(cx - ew * 0.4, cy - eh, cx + ew * 0.4, cy - eh, cx + ew, cy);
        g.bezierCurveTo(cx + ew * 0.4, cy + eh, cx - ew * 0.4, cy + eh, cx - ew, cy);
        g.closePath();
    }

    // ---------- VAANI: a glowing audio waveform ----------
    private void waves(double cx, double cy, double R){
        double span = R * 2.6, x0 = cx - span / 2, x1 = cx + span / 2, midY = cy;
        int N = 96;                                              // samples across the trace
        // overall loudness tracks Vyom's voice: swell fast on speak, settle slowly on silence
        double target = speaking ? 1.0 : 0.10;
        voiceGain += (target - voiceGain) * (target > voiceGain ? 0.4 : 0.06);
        double amp = voiceGain * R * 0.82;

        // centre axis
        g.setStroke(col(0.16)); g.setLineWidth(1);
        g.strokeLine(x0 - 4, midY, x1 + 4, midY);

        // sample the waveform: sum of a few sines, tapered by a bell envelope at the ends
        double[] px = new double[N + 1], py = new double[N + 1];
        for (int i = 0; i <= N; i++){
            double fx = (double) i / N;                          // 0..1 across the trace
            double env = Math.sin(Math.PI * fx);                 // fade to zero at both ends
            double s = 0.62 * Math.sin(fx * 11 + t * 3.0)
                     + 0.26 * Math.sin(fx * 23 - t * 4.7 + 1.3)
                     + 0.14 * Math.sin(fx * 41 + t * 6.1 + 2.1);
            px[i] = x0 + fx * span;
            py[i] = midY - s * env * amp;
        }
        // main trace - 2-pass glow (wide soft under-stroke + bright core)
        strokePolyline(px, py, col(0.35), 4.5);
        strokePolyline(px, py, lit(0.45, 0.95), 1.6);
        // faint mirror trace below the axis for symmetry
        double[] my = new double[N + 1];
        for (int i = 0; i <= N; i++) my[i] = midY + (midY - py[i]) * 0.55;
        strokePolyline(px, my, col(0.14), 1.0);

        // a travelling highlight node riding the crest (only while speaking)
        if (voiceGain > 0.16){
            int idx = (int) (((t * 0.18) % 1.0) * N);
            idx = Math.max(0, Math.min(N, idx));
            double s = 3.0 * voiceGain + 1.5;
            g.setFill(lit(0.7, 0.9)); g.fillOval(px[idx] - s, py[idx] - s, s * 2, s * 2);
        }
        // end-cap nodes
        g.setFill(lit(0.4, 0.7));
        g.fillOval(px[0] - 2.4, py[0] - 2.4, 4.8, 4.8);
        g.fillOval(px[N] - 2.4, py[N] - 2.4, 4.8, 4.8);
    }
    /** stroke an open polyline through the given points in one path. */
    private void strokePolyline(double[] xs, double[] ys, Color c, double w){
        g.setStroke(c); g.setLineWidth(w);
        g.beginPath();
        g.moveTo(xs[0], ys[0]);
        for (int i = 1; i < xs.length; i++) g.lineTo(xs[i], ys[i]);
        g.stroke();
    }
}
