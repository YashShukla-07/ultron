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
    private double t = 0;
    private double irisDX = 0, irisDY = 0;                     // netra: smoothed iris offset toward the cursor
    private volatile boolean speaking = false;                 // vaani: is Vyom talking right now?
    private double voiceGain = 0.14;                           // vaani: smoothed loud-when-speaking envelope
    // last pointer position in scene coords (shared - one scene); NaN until the first mouse move.
    private static volatile double ptrSceneX = Double.NaN, ptrSceneY = Double.NaN;

    public AgentOrb(double size, Kind kind){
        super(size, size);
        this.kind = kind;
        this.g = getGraphicsContext2D();
        // NO setEffect blur here: this Canvas redraws ~45fps, and a blur effect would re-rasterise it to a Metal
        // texture every frame (the pattern that crashed the renderer). The glow is DRAWN in draw() instead - cheap.
        if (kind == Kind.NETRA) trackCursor();   // the eye follows the pointer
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
    public void setWarn(boolean w){ warn = w; }   // colour is read live in draw() now (no effect to recolour)

    /** vaani: Vyom's TTS started/stopped - the equalizer swells while it speaks, settles when silent. */
    public void setSpeaking(boolean s){ this.speaking = s; }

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
                if (now - last < 22_000_000L) return;   // ~45fps - smooth but light (tiny emblem)
                last = now; t += 0.033; draw();
            }}.start();
    }

    private void draw(){
        double w = getWidth(), h = getHeight(); if (w <= 0 || h <= 0) return;
        g.clearRect(0, 0, w, h);
        double cx = w / 2, cy = h / 2, R = Math.min(w, h) * 0.32;
        haloGlow(cx, cy, R);                       // DRAWN outer glow (replaces the old blur effect), gently breathing
        haloRing(cx, cy, R);                       // shared faint frame - cohesion across the family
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
    private void radar(double cx, double cy, double R){
        for (int k = 0; k < 3; k++){
            double ph = ((t * 0.3) + k / 3.0) % 1.0;
            double rr = ph * R, a = (1 - ph) * (1 - ph) * 0.8;   // ease-out fade
            glowOval(cx - rr, cy - rr, rr * 2, rr * 2, a, 1.3);
            double ba = t * 0.7 + k * 2.1;                        // a blip riding the ring
            g.setFill(lit(0.4, a * 1.3)); g.fillOval(cx + Math.cos(ba) * rr - 2, cy - Math.sin(ba) * rr - 2, 4, 4);
        }
        double degs = (t * 46) % 360, rad = Math.toRadians(degs);
        g.setFill(col(0.16));                                    // trailing sweep wedge
        g.fillArc(cx - R, cy - R, R * 2, R * 2, degs - 46, 46, ArcType.ROUND);
        g.setStroke(lit(0.4, 0.9)); g.setLineWidth(1.6);         // bright leading edge
        g.strokeLine(cx, cy, cx + Math.cos(rad) * R, cy - Math.sin(rad) * R);
        coreGlow(cx, cy, R * 0.5, 1);
        sparks(cx, cy, R, 2, 0.5, 0);
    }

    // ---------- KAVACH: rotating hex shield ----------
    private void shield(double cx, double cy, double R){
        coreGlow(cx, cy, R * 0.55, 0.7);
        hexPath(cx, cy, R, t * 0.1);   g.setFill(col(0.10)); g.fill();   // translucent plate
        hexPath(cx, cy, R, t * 0.1);   glowPath(0.9, 2.2);               // outer edge
        hexPath(cx, cy, R * 0.58, -t * 0.16); glowPath(0.5, 1.4);        // inner ring
        double vtx = t * 0.6;                                            // a bright node riding the rim
        coreGlow(cx + Math.cos(vtx) * R, cy - Math.sin(vtx) * R, 7, 1);
        double pulse = 0.55 + 0.4 * Math.sin(t * 1.4);
        g.setFill(lit(0.5, pulse)); g.fillOval(cx - 3, cy - 3, 6, 6);
        sparks(cx, cy, R, 3, -0.35, 0.5);
    }
    private void hexPath(double cx, double cy, double r, double rot){
        g.beginPath();
        for (int i = 0; i <= 6; i++){
            double a = rot + i * Math.PI / 3, x = cx + Math.cos(a) * r, y = cy + Math.sin(a) * r;
            if (i == 0) g.moveTo(x, y); else g.lineTo(x, y);
        }
        g.closePath();
    }

    // ---------- NETRA: a scanning, blinking eye ----------
    private void eye(double cx, double cy, double R){
        double cyc = (t * 0.4) % 8.0;                             // blink every ~ few seconds
        double open = 1.0;
        if (cyc < 0.6){ double p = cyc / 0.6; open = 0.12 + 0.88 * Math.abs(p - 0.5) * 2; }
        double ew = R * 1.05, eh = R * 0.66 * open, ir = R * 0.46;

        // ---- the iris FOLLOWS THE CURSOR (auto-scans gently until the first mouse move) ----
        double maxShift = R * 0.42, tx, ty;
        if (!Double.isNaN(ptrSceneX)){
            javafx.geometry.Point2D p = sceneToLocal(ptrSceneX, ptrSceneY);
            double dx = p.getX() - cx, dy = p.getY() - cy, d = Math.hypot(dx, dy);
            double s = d > 1 ? Math.min(maxShift, d) / d : 0;
            tx = dx * s; ty = dy * s * 0.7;                     // slightly less vertical travel (eye shape)
        } else { tx = Math.sin(t * 0.5) * R * 0.4; ty = 0; }
        irisDX += (tx - irisDX) * 0.18; irisDY += (ty - irisDY) * 0.18;   // smooth glide toward the target
        double ix = cx + irisDX, iy = cy + irisDY;

        coreGlow(cx, cy, R * 0.55, 0.35);
        g.save(); almond(cx, cy, ew, eh); g.clip();             // everything below is clipped to the lids

        // iris body: inner shade -> bright mid band -> dark limbus at the rim
        RadialGradient iris = new RadialGradient(0, 0, ix, iy, ir, false, NC,
            new Stop(0.0, col(0.20)), new Stop(0.45, lit(0.4, 0.97)),
            new Stop(0.82, col(0.5)), new Stop(1.0, col(0.12)));
        g.setFill(iris); g.fillOval(ix - ir, iy - ir, ir * 2, ir * 2);

        // fine radial striations - two interleaved sets (long bright + short dim) for texture
        for (int k = 0; k < 36; k++){
            double a = t * 0.12 + k * (Math.PI / 18);
            boolean lng = (k % 2 == 0);
            double r0 = ir * 0.40, r1 = ir * (lng ? 0.93 : 0.74);
            g.setStroke(col(lng ? 0.55 : 0.28)); g.setLineWidth(lng ? 0.7 : 0.5);
            g.strokeLine(ix + Math.cos(a) * r0, iy + Math.sin(a) * r0,
                         ix + Math.cos(a) * r1, iy + Math.sin(a) * r1);
        }
        // veins - wavy, branching threads radiating over the iris (organic detail)
        g.setStroke(col(0.5)); g.setLineWidth(1.0);
        for (int k = 0; k < 7; k++){
            double a = k * (2 * Math.PI / 7) + 0.3, wob = Math.sin(k * 3.1) * ir * 0.16, perp = a + Math.PI / 2;
            double r0 = ir * 0.34, r1 = ir * 0.95;
            double mx = ix + Math.cos(a) * (r0 + r1) / 2 + Math.cos(perp) * wob;
            double my = iy + Math.sin(a) * (r0 + r1) / 2 + Math.sin(perp) * wob;
            g.beginPath();
            g.moveTo(ix + Math.cos(a) * r0, iy + Math.sin(a) * r0);
            g.quadraticCurveTo(mx, my, ix + Math.cos(a) * r1, iy + Math.sin(a) * r1);
            g.stroke();
            double ba = a + (k % 2 == 0 ? 0.3 : -0.3);          // a small branch off the main vein
            g.beginPath();
            g.moveTo(ix + Math.cos(a) * ir * 0.72, iy + Math.sin(a) * ir * 0.72);
            g.lineTo(ix + Math.cos(ba) * ir * 0.9, iy + Math.sin(ba) * ir * 0.9);
            g.stroke();
        }
        // concentric detail rings + a crinkled collarette around the pupil
        g.setStroke(col(0.32)); g.setLineWidth(0.7);
        g.strokeOval(ix - ir * 0.72, iy - ir * 0.72, ir * 1.44, ir * 1.44);
        g.strokeOval(ix - ir * 0.90, iy - ir * 0.90, ir * 1.80, ir * 1.80);
        g.setStroke(lit(0.3, 0.55)); g.setLineWidth(0.9);
        g.strokeOval(ix - ir * 0.52, iy - ir * 0.52, ir * 1.04, ir * 1.04);   // collarette
        // limbal ring - crisp dark outer edge
        g.setStroke(col(0.6)); g.setLineWidth(1.5); g.strokeOval(ix - ir, iy - ir, ir * 2, ir * 2);

        // pupil: gently dilating, with a soft rim
        double pd = ir * (0.34 + 0.05 * Math.sin(t * 0.7));
        RadialGradient pupil = new RadialGradient(0, 0, ix, iy, pd, false, NC,
            new Stop(0.0, Color.color(0, 0, 0, 0.9)), new Stop(0.8, Color.color(0, 0, 0, 0.85)),
            new Stop(1.0, col(0.25)));
        g.setFill(pupil); g.fillOval(ix - pd, iy - pd, pd * 2, pd * 2);

        // catchlights: one bright, one faint secondary (fixed light source)
        g.setFill(lit(0.95, 0.9));  g.fillOval(ix - ir * 0.22, iy - ir * 0.42, ir * 0.30, ir * 0.30);
        g.setFill(lit(0.85, 0.45)); g.fillOval(ix + ir * 0.24, iy + ir * 0.18, ir * 0.14, ir * 0.14);
        g.restore();

        almond(cx, cy, ew, eh); glowPath(0.85, 2.0);             // eyelid outline
        sparks(cx, cy, R, 2, 0.45, 1.2);
    }
    /** an almond outline (two Bézier lids) as the current path. */
    private void almond(double cx, double cy, double ew, double eh){
        g.beginPath();
        g.moveTo(cx - ew, cy);
        g.bezierCurveTo(cx - ew * 0.4, cy - eh, cx + ew * 0.4, cy - eh, cx + ew, cy);
        g.bezierCurveTo(cx + ew * 0.4, cy + eh, cx - ew * 0.4, cy + eh, cx - ew, cy);
        g.closePath();
    }

    // ---------- VAANI: a glowing audio equalizer ----------
    private void waves(double cx, double cy, double R){
        int bars = 15; double span = R * 2.5, gapR = 0.5;
        double bw = span / (bars + (bars - 1) * gapR), gap = bw * gapR;
        double total = bars * bw + (bars - 1) * gap, x0 = cx - total / 2, baseY = cy + R * 0.72;
        g.setStroke(col(0.22)); g.setLineWidth(1);               // baseline glow
        g.strokeLine(x0 - 5, baseY, x0 + total + 5, baseY);
        // overall loudness tracks Vyom's voice: swell fast on speak, settle slowly on silence
        double target = speaking ? 1.0 : 0.14;
        voiceGain += (target - voiceGain) * (target > voiceGain ? 0.4 : 0.06);
        for (int k = 0; k < bars; k++){
            // each bar = its own blend of layered sines (hashed freqs + phases): looks random, stays smooth
            double f1 = 1.3 + 0.5 * hash(k, 1), f2 = 2.3 + 0.9 * hash(k, 2);
            double v = 0.5 + 0.30 * Math.sin(t * f1 + hash(k, 3) * 6.2832)
                           + 0.20 * Math.sin(t * f2 + hash(k, 4) * 6.2832)
                           + 0.12 * Math.sin(t * 0.7 + hash(k, 5) * 6.2832);
            double bell = 0.35 + 0.65 * Math.sin(Math.PI * (k + 0.5) / bars);   // mild spectrum bias, taller mid
            double shape = (0.16 + 0.84 * clamp(v)) * (0.6 + 0.4 * bell);
            // while speaking, a fast per-bar flutter mimics syllables; silent bars just breathe
            double flutter = speaking ? (0.7 + 0.3 * Math.abs(Math.sin(t * 7 + hash(k, 6) * 6.2832))) : 1.0;
            double hh = shape * voiceGain * flutter * R * 1.7;
            double bx = x0 + k * (bw + gap);
            g.setFill(new LinearGradient(bx, baseY - hh, bx, baseY, false, NC,   // hot top -> dim base
                new Stop(0.0, lit(0.4, 0.95)), new Stop(1.0, col(0.28))));
            g.fillRoundRect(bx, baseY - hh, bw, hh, bw, bw);
            g.setFill(new LinearGradient(bx, baseY, bx, baseY + hh * 0.4, false, NC,   // reflection
                new Stop(0.0, col(0.2)), new Stop(1.0, col(0.0))));
            g.fillRoundRect(bx, baseY, bw, hh * 0.4, bw, bw);
        }
        sparks(cx, cy, R, 2, 0.4, 0.8);
    }
}
