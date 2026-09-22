import javafx.animation.AnimationTimer;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * व्योम orb - the approved "Orb 3" design, ported to JavaFX.
 * Layers (inner -> outer):
 *   - unstable thin woven spiral cage (skeleton) with blinding center
 *   - realistic fractal lightning bolts jolting outward from core
 *   - 4 counter-rotating UNSTABLE rings
 *   - noise-fire particle shell (hollow: sparse center / dense rim), turbulent
 * Fire heat scales with state: IDLE (deep red) -> THINKING/working -> SPEAKING/extreme (white hot).
 * All transitions eased with a spring for smoothness.
 */
public class Orb extends Canvas {

    // behavior controller (separate file) drives all status animation
    private final OrbBehavior behavior = new OrbBehavior();
    public OrbBehavior behavior(){ return behavior; }
    // Draw-space horizontal bias (px) and overall size scale. Bias shifts the drawn orb
    // right so it centers in the open area (canvas spans the full width incl. the agent
    // column); sizeScale shrinks it. Both are independent of the node's translate/scale.
    private double biasX = 0, sizeScale = 1.0;
    public void setCenterBiasX(double px){ this.biasX = px; }
    public double centerBiasX(){ return biasX; }
    public void setSizeScale(double s){ this.sizeScale = Math.max(0.1, s); }
    public double sizeScale(){ return sizeScale; }
    public void setVoiceLevel(double v){ this.voiceLevel = Math.max(0,Math.min(1,v)); }
    public void setVoiceActive(boolean a){ this.voiceActive = a; if(!a) this.voiceLevel=0; }
    /** live tint: an RGB multiplier on the fire palette (mutated in place; reference stays final). */
    public void setTint(double r,double g,double b){ tint[0]=r; tint[1]=g; tint[2]=b; }

    private final GraphicsContext g;
    private final Random rnd = new Random(7);
    private final SimplexNoise noise = new SimplexNoise(1337);

    // fire palette
    private static final double[] DARK={40,6,3},EMBER={120,20,9},RED={200,32,16},
                                  ORANGE={238,88,22},GOLD={255,185,68},WHITE={255,250,232};

    // ---- outer shell particles ----
    private final int N;                       // particle count (parameterized; main orb = 1000, rim-concentrated)
    private final double[] ux, uy, uz, seed;
    // reused every frame in drawShell to avoid allocating N-element arrays 60-120x/sec (GC churn)
    private final double[][] shellP;
    private final Integer[]  shellOrder;

    // ---- skeleton woven cage loops ----
    private double[][][] cage;   // [loop][point][xyz]

    // ---- lightning bolts ----
    private static class Bolt { double dx,dy,dz,reach,life,maxLife,seed; boolean branch; }
    private final List<Bolt> bolts=new ArrayList<>();
    private final int BOLTS;                    // lightning bolt count (main orb = 7)
    private final int cageLoops;                // woven cage loops (main orb = 7)
    private final double[] tint;                // RGB multiplier on the fire palette ({1,1,1} = unchanged)

    private double t=0, rotY=0;
    private double heat=0.0;      // mirrored from behavior each frame
    private double absorb=0.0;    // mirrored from behavior each frame
    // voice reactivity (Siri-like) - set from VaaniEar via the app
    private volatile double voiceLevel=0.0;   // 0..1 live mic amplitude
    private volatile boolean voiceActive=false;
    private double vLevelSmooth=0.0;

    // collapse-to-star: 0 = full orb, 1 = compact star. When the HUD loses focus we collapse (skipping the whole
    // heavy pipeline -> tiny GPU cost); on return we big-bang back. Contraction eases; expansion snaps out fast.
    private volatile double collapseTarget=0.0;
    private double collapse=0.0, collapseFrom=0.0, collapseDur=0.6;
    private long collapseStart=0;

    // OFFLINE FOCUS MODE (GPU saver): online -> the reactor spins (the cloud is thinking, the GPU is free);
    // offline / Brain=LOCAL -> the local model needs the GPU, so the core spins DOWN to a still, focused ember
    // and we STOP redrawing entirely. `spin` is the global motion multiplier: every per-frame time advance
    // (rotY, t, bolts, runner) is scaled by it, so spin->0 halts all motion into one held frame we can freeze on.
    // The creative read: with the cloud gone, Vyom pulls its power inward and holds still to pour it into thought.
    private volatile boolean online=true;
    private double motion=1.0, motionFrom=1.0, motionTarget=1.0, motionDur=1.6;   // 1 = full spin, 0 = still
    private long motionStart=0;
    private boolean dirty=true;   // force one draw after the spin settles, so the still frame renders before we freeze
    // reconnect surge: spikes to 1 when we come back ONLINE and decays over ~0.9s, flaring the core bright-white
    // as the reactor bursts back to life. Offline is a calm power-DOWN; online is this power-UP flare.
    private double surge=0.0;

    // The two glows are now a FIXED size (no breathing), so each is rendered ONCE to an image and blitted every
    // frame - a cheap texture copy instead of a huge per-pixel radial-gradient fill. Built lazily once R is known.
    private javafx.scene.image.Image skGlowImg, bloomImg;
    private void buildGlowImages(double R){
        double[] gc = fire(0.8);                        // fixed idle glow colour
        double gR = R*0.33*1.9, brR = R*0.33*0.55;
        skGlowImg = glowImage(gR*2, gc[0], gc[1], gc[2], 0.32);
        bloomImg  = glowImage(brR*2, 255, 252, 242, 0.9);
    }
    private javafx.scene.image.Image glowImage(double diameter, double r, double gg, double b, double aInner){
        int S = Math.max(64, Math.min(1024, (int)Math.round(diameter)));
        Canvas tmp = new Canvas(S, S);
        GraphicsContext tg = tmp.getGraphicsContext2D();
        tg.setFill(new javafx.scene.paint.RadialGradient(0, 0, S/2.0, S/2.0, S/2.0, false,
            javafx.scene.paint.CycleMethod.NO_CYCLE,
            new javafx.scene.paint.Stop(0, Color.color(r/255, gg/255, b/255, aInner)),
            new javafx.scene.paint.Stop(1, Color.color(r/255, gg/255, b/255, 0))));
        tg.fillOval(0, 0, S, S);
        javafx.scene.SnapshotParameters sp = new javafx.scene.SnapshotParameters();
        sp.setFill(Color.TRANSPARENT);
        return tmp.snapshot(sp, null);
    }
    public void setCollapsed(boolean c){
        double target = c ? 1.0 : 0.0;
        if (target == collapseTarget) return;
        collapseTarget = target;
        collapseFrom   = collapse;
        collapseDur    = c ? 0.6 : 3.0;              // quick contract to a star; slow 3s bloom back (no sudden pop)
        collapseStart  = System.nanoTime();
    }

    /** OFFLINE FOCUS MODE. online=true -> the core spins (cloud brain, GPU free). online=false -> the local
     *  model owns the GPU, so the reactor spins DOWN over ~1.6s to a still, focused ember and the render loop
     *  freezes (stops redrawing) until it wakes for voice, a state change, or coming back online. Going back
     *  online spins it up faster (~1.1s) so it feels like it snaps back to life. Idempotent. */
    public void setOnline(boolean o){
        if (o == online) return;
        online = o;
        motionFrom  = motion;
        motionTarget = o ? 1.0 : 0.0;
        motionDur   = o ? 1.1 : 1.6;
        motionStart = System.nanoTime();
        if (o) surge = 1.0;   // coming back online -> flare the core bright as it powers up (offline stays calm)
        dirty = true;         // ensure the transition (and its final still frame) actually draws
    }

    /** the main orb: full detail, untinted. Shell trimmed 3000 -> 1000 particles (cuts CPU; GPU is compositor-bound,
     *  not particle-bound), with the draw's rim emphasis raised so 1000 read as dense at the visible edge. */
    // ---- JARVIS build: extra layers (code-text sprites, orbiting debris, dust). Cage + shell reuse the existing
    //      fields. Scatter is deterministic (seeded rnd) so it's stable across frames. ----
    private static final String[] JCODE = {"sys.init()","0xFF3A","malloc()",">>SCAN","ACK","hash256","core.0","RDY","AES256","200 OK","fork()","fn main","spawn()","IRQ 0x7","DMA"};
    private double[][] jTexts, jDebris, jDust;
    private final double[] jRunX = new double[141], jRunY = new double[141];
    private static double jh(double s){ double x=Math.sin(s*127.1+311.7)*43758.5; return x-Math.floor(x); }
    private void buildJarvisScatter(){
        jTexts=new double[38][7];   // fewer labels -> elegant sparse data, not overlapping clutter
        for(int i=0;i<38;i++){ double phi=Math.acos(2*rnd.nextDouble()-1), th0=rnd.nextDouble()*6.283, r=1.06+rnd.nextDouble()*0.12;
            jTexts[i]=new double[]{phi,th0,r,0.3+rnd.nextDouble()*0.5,(int)(rnd.nextDouble()*JCODE.length),0.0003+rnd.nextDouble()*0.0008,rnd.nextDouble()>0.5?1:-1}; }
        jDebris=new double[26][5];
        for(int i=0;i<26;i++) jDebris[i]=new double[]{1.2+rnd.nextDouble()*1.5,0.3+rnd.nextDouble(),(rnd.nextDouble()-0.5)*2,rnd.nextDouble()*6.283,rnd.nextDouble()>0.6?1:0};
        jDust=new double[420][3];
        for(int i=0;i<420;i++){ double phi=Math.acos(2*rnd.nextDouble()-1), th=rnd.nextDouble()*6.283, r=0.5+Math.pow(rnd.nextDouble(),0.6)*2.3;
            jDust[i]=new double[]{Math.sin(phi)*Math.cos(th)*r,Math.cos(phi)*r,Math.sin(phi)*Math.sin(th)*r}; }
    }
    /** JARVIS projection: whole-orb Y-rotation (ry) + a fixed viewing tilt. returns {px,py,depth}. */
    private double[] jProj(double x,double y,double z,double R,double cx,double cy,double ry){
        double cY=Math.cos(ry),sY=Math.sin(ry); double x1=x*cY-z*sY, z1=x*sY+z*cY;
        double cT=Math.cos(0.42),sT=Math.sin(0.42); double y2=y*cT-z1*sT, z2=y*sT+z1*cT;
        return new double[]{ cx+x1*R, cy+y2*R, z2 };
    }
    private void gyroJ(double cx,double cy,double rad,double spin,double squash,double runner){
        double cS=Math.cos(spin),sS=Math.sin(spin),cT=Math.cos(0.42),sT=Math.sin(0.42); double[] prev=null;
        for(int i=0;i<=140;i++){ double th=i/140.0*6.283; double x=Math.cos(th),z=Math.sin(th)*squash,y=Math.sin(th)*(1-squash)*0.35;
            double xr=x*cS-z*sS,zr=x*sS+z*cS; double y2=y*cT-zr*sT,z2=y*sT+zr*cT; double px=cx+xr*rad,py=cy+y2*rad; jRunX[i]=px; jRunY[i]=py;
            double[] p={px,py,z2}; if(prev!=null){ double d=(p[2]+prev[2])/2, al=clA((0.10+0.36*(d+1)/2)*(1+(1-motion)*0.35));   // ring line brightens a touch in deep focus
                g.setStroke(Color.color(1,0.80,0.47,al*0.3)); g.setLineWidth(3.0); g.strokeLine(prev[0],prev[1],p[0],p[1]);
                g.setStroke(Color.color(1,0.80,0.47,al)); g.setLineWidth(d>0?1.5:0.7); g.strokeLine(prev[0],prev[1],p[0],p[1]); } prev=p; }
        // the bright runner dots read as flowing energy - fade them out with `motion` so offline the ring goes calm/normal
        if (motion > 0.02){
            int idx=(int)(((runner%140)+140)%140);
            for(int k=-6;k<=6;k++){ int j=((idx+k)%140+140)%140; double a=(1-Math.abs(k)/7.0)*motion; g.setFill(Color.color(1,0.96,0.84,a)); double s=1.6*a+0.6; g.fillOval(jRunX[j]-s,jRunY[j]-s,s*2,s*2); }
        }
    }
    private static double clA(double x){ return x<0?0:(x>1?1:x); }

    public Orb(double w,double h){ this(w,h,1000,7,5,null); }   // 5 cage loops (was 7) - cleaner, less tangle

    /** parameterized orb: particle / bolt / cage-loop counts + an optional RGB tint on the fire palette. */
    @SuppressWarnings("this-escape")   // JavaFX Canvas.getGraphicsContext2D() in the ctor; Orb is not subclassed further
    public Orb(double w,double h,int particles,int boltCount,int loops,double[] rgbTint){
        super(w,h);
        this.g=getGraphicsContext2D();
        this.N=particles; this.BOLTS=boltCount; this.cageLoops=loops;
        this.tint=(rgbTint!=null)?rgbTint:new double[]{1,1,1};
        this.ux=new double[N]; this.uy=new double[N]; this.uz=new double[N]; this.seed=new double[N];
        this.shellP=new double[N][7]; this.shellOrder=new Integer[N];
        double golden=Math.PI*(3-Math.sqrt(5));
        for (int i=0;i<N;i++){
            double y=1-(i/(double)(N-1))*2, r=Math.sqrt(1-y*y), th=golden*i;
            ux[i]=Math.cos(th)*r; uy[i]=y; uz[i]=Math.sin(th)*r; seed[i]=rnd.nextDouble()*10;
        }
        buildCage();
        for (int i=0;i<BOLTS;i++){ Bolt b=newBolt(); b.life=rnd.nextDouble()*b.maxLife; bolts.add(b); }
        buildJarvisScatter();
        start();
    }

    // convenience passthroughs to the behavior controller
    public void setIdle(){ behavior.idle(); }
    public void setThinking(){ behavior.thinking(); }
    public void setSpeaking(){ behavior.speaking(); }
    public void setSearching(){ behavior.searching(); }
    public void setUnload(){ behavior.modelUnload(); }
    public void setDownload(){ behavior.modelDownload(); }
    public void setError(){ behavior.error(); }

    private void buildCage(){
        int LOOPS=cageLoops, SEG=90;
        cage=new double[LOOPS][SEG+1][3];
        for (int l=0;l<LOOPS;l++){
            double incl=(l/(double)LOOPS)*Math.PI;
            int dir=(l%2==0)?1:-1;
            for (int i=0;i<=SEG;i++){
                double u=i/(double)SEG*Math.PI*2;
                double lat=Math.sin(u)*0.9, lon=u*dir+incl;
                double clat=Math.cos(lat*Math.PI/2), slat=Math.sin(lat*Math.PI/2);
                double x=clat*Math.cos(lon), y=slat, z=clat*Math.sin(lon);
                double ca=Math.cos(incl), sa=Math.sin(incl);
                double y2=y*ca - z*sa, z2=y*sa + z*ca;
                cage[l][i][0]=x; cage[l][i][1]=y2; cage[l][i][2]=z2;
            }
        }
    }

    private Bolt newBolt(){
        Bolt b=new Bolt();
        double th=rnd.nextDouble()*Math.PI*2, z=2*rnd.nextDouble()-1, r=Math.sqrt(1-z*z);
        b.dx=r*Math.cos(th); b.dy=z; b.dz=r*Math.sin(th);
        b.reach=0.55+rnd.nextDouble()*0.18;
        b.life=0; b.maxLife=0.18+rnd.nextDouble()*0.30;
        b.seed=rnd.nextDouble()*100; b.branch=rnd.nextDouble()<0.5;
        return b;
    }

    private void start(){
        // cap to ~60fps: on 120Hz/ProMotion displays this halves the render work AND keeps the
        // (fixed-step) animation at its intended speed instead of running 2x fast.
        // DECOUPLED rates: advance the animation at ~60fps (so motion SPEED is unchanged - no slow-motion), but
        // only RENDER at ~40fps. draw() is the fill-rate/GPU cost (a full Retina-res translucent repaint + overdraw
        // every frame), so drawing 40x/s instead of 60x/s cuts ~a third of the GPU while the physics stay smooth.
        final long UPDATE_NS = 15_500_000L;   // ~60fps physics
        final long DRAW_NS   = 25_000_000L;   // ~40fps render (a CPU saver; framerate does NOT affect the GPU floor)
        new AnimationTimer(){ long last=0, lastUpdate=0, lastRender=0;
            @Override public void handle(long now){
                if (VyomUI.RENDER_PAUSED) { last=0; lastUpdate=0; return; }   // window not visible -> nothing
                // OFFLINE FREEZE: once offline and the spin-down has fully settled (no voice, no tween in flight),
                // hold the still frame - skip update+draw so every GPU cycle goes to the local model instead.
                boolean tweening = Math.abs(motion - motionTarget) > 0.003 || Math.abs(collapse - collapseTarget) > 0.003;
                boolean live = voiceActive || tweening || dirty;
                if (!online && !live) { last=0; lastUpdate=0; return; }
                if (now - lastUpdate >= UPDATE_NS){
                    lastUpdate = now;
                    if (last==0) last=now;
                    double dt=Math.min(0.05,(now-last)/1e9); last=now;
                    update(dt);
                }
                if (now - lastRender >= DRAW_NS){ lastRender = now; draw(); dirty=false; }
            }}.start();
    }

    private void update(double dt){
        // time-based collapse tween (smoothstep) so the bloom takes a deliberate 3s instead of a sudden pop
        if (collapse != collapseTarget){
            double el = (System.nanoTime() - collapseStart) / 1e9;
            double p  = collapseDur <= 0 ? 1 : Math.min(1, el / collapseDur);
            double e  = p * p * (3 - 2 * p);   // smoothstep
            collapse = collapseFrom + (collapseTarget - collapseFrom) * e;
            if (p >= 1) collapse = collapseTarget;
        }
        // OFFLINE FOCUS tween: ease `motion` 1<->0. Every per-frame advance below is scaled by it, so at 0 the
        // whole orb halts into one still frame the render loop then freezes on (the GPU goes to the local model).
        if (motion != motionTarget){
            double el = (System.nanoTime() - motionStart) / 1e9;
            double p  = motionDur <= 0 ? 1 : Math.min(1, el / motionDur);
            double e  = p * p * (3 - 2 * p);   // smoothstep
            motion = motionFrom + (motionTarget - motionFrom) * e;
            if (p >= 1) { motion = motionTarget; dirty = true; }   // settled -> render the final still frame, then freeze
        }
        t += 0.010 * motion;             // freeze the global clock (runners, scatter, gyro spins) as motion -> 0
        behavior.step();                 // advance the status controller
        heat = behavior.getHeat();       // mirror values for rendering
        if (!online) heat = Math.max(heat, 0.42 * (1 - motion));   // hold a brighter, concentrated "focused ember" when stilled (not a dead core)
        if (surge > 0){ surge = Math.max(0, surge - dt / 0.9); heat = Math.max(heat, surge * 0.9); }   // reconnect flare -> bright white, fading
        absorb = behavior.getAbsorb();
        // SIRI-LIKE voice reaction: while listening, orb brightens/pulses with the mic level
        if (voiceActive){
            vLevelSmooth += (voiceLevel - vLevelSmooth)*0.3;
            heat = Math.max(heat, 0.4 + vLevelSmooth*0.6);
        } else {
            vLevelSmooth += (0 - vLevelSmooth)*0.1;
        }
        rotY += (0.0011 + heat*0.0022) * motion;   // slower, calmer drift; * motion so it decelerates to a stop offline
    }

    // ---- color helpers ----
    private static double[] mix(double[] a,double[] b,double f){
        return new double[]{a[0]+(b[0]-a[0])*f, a[1]+(b[1]-a[1])*f, a[2]+(b[2]-a[2])*f};
    }
    private static double[] fire(double temp){
        temp=clamp(temp,0,1);
        if (temp<0.20) return mix(DARK,EMBER,temp/0.20);
        if (temp<0.48) return mix(EMBER,RED,(temp-0.20)/0.28);
        if (temp<0.68) return mix(RED,ORANGE,(temp-0.48)/0.20);
        if (temp<0.86) return mix(ORANGE,GOLD,(temp-0.68)/0.18);
        return mix(GOLD,WHITE,(temp-0.86)/0.14);
    }
    private void setFill(double[] c,double a){ g.setFill(Color.color(clamp(c[0]*tint[0]/255,0,1),clamp(c[1]*tint[1]/255,0,1),clamp(c[2]*tint[2]/255,0,1),clamp(a,0,1))); }
    private void setStroke(double[] c,double a){ g.setStroke(Color.color(clamp(c[0]*tint[0]/255,0,1),clamp(c[1]*tint[1]/255,0,1),clamp(c[2]*tint[2]/255,0,1),clamp(a,0,1))); }

    private double[] proj(double x,double y,double z,double R,double cx,double cy,double cosY,double sinY){
        double x1=x*cosY-z*sinY, z1=x*sinY+z*cosY;
        return new double[]{cx+x1*R, cy+y*R, z1};
    }

    private void draw(){
        double w=getWidth(), h=getHeight(); if (w<=0||h<=0) return;
        double cx=w/2 + biasX, cy=h/2;
        double R=Math.min(w,h)*0.28*sizeScale;
        g.clearRect(0,0,w,h);

        // COLLAPSED (browsing/unfocused): skip the whole pipeline, draw the cheap star -> near-zero GPU.
        if (collapse > 0.9){ drawStar(cx, cy, R * 0.072); return; }
        R *= (1 - collapse * 0.9);   // shrink toward the star as it collapses; big-bang back on expand

        double T = t * 100;                                   // frame-equivalent clock for spins/runners
        double focus = 1 - motion;                            // 0 = online, 1 = fully stilled (offline deep focus)
        double orbit = 0.12 + 0.88 * motion;                  // orbiting dust/debris/text get pulled INTO the core as motion -> 0
        double hb = 1 + heat * 0.6 + vLevelSmooth * 0.5 + focus * 0.35;   // + deep-focus brightness lift when stilled

        // outer glow
        g.setFill(new javafx.scene.paint.RadialGradient(0,0,cx,cy,R*2.2,false,javafx.scene.paint.CycleMethod.NO_CYCLE,
            new javafx.scene.paint.Stop(0,Color.color(1,0.55,0.16,clA(0.20*hb))), new javafx.scene.paint.Stop(0.5,Color.color(1,0.43,0.12,0.06)), new javafx.scene.paint.Stop(1,Color.color(1,0.43,0.12,0))));
        g.fillOval(cx-R*2.2,cy-R*2.2,R*4.4,R*4.4);
        // dust
        for(double[] d:jDust){ double[] p=jProj(d[0]*orbit,d[1]*orbit,d[2]*orbit,R,cx,cy,rotY); g.setFill(Color.color(1,0.59,0.20,clA((0.09+0.16*(p[2]+1)/2)*(0.5+0.5*motion)))); g.fillRect(p[0],p[1],1,1); }
        // gyro ring (back)
        gyroJ(cx,cy,R*1.42, 1.05+T*0.003, 0.5, T*0.7);
        // woven spiral cage (rotates with the orb)
        for(double[][] loop:cage){ double[] pv=null;
            for(double[] v:loop){ double[] p=jProj(v[0],v[1],v[2],R,cx,cy,rotY);
                if(pv!=null){ double d=(p[2]+pv[2])/2, al=0.10+0.42*(d+1)/2;
                    g.setStroke(Color.color(1,0.59,0.22,clA(al*0.28))); g.setLineWidth(3.0); g.strokeLine(pv[0],pv[1],p[0],p[1]);
                    g.setStroke(Color.color(1,0.88,0.67,clA(al))); g.setLineWidth(d>0?1.1:0.7); g.strokeLine(pv[0],pv[1],p[0],p[1]); } pv=p; } }
        // partial arcs (fewer -> the clean gyro orbits read through instead of a tangle)
        for(int i=0;i<8;i++){ double lat=(jh(i+400)-0.5)*Math.PI*0.85, sl=jh(i+401)*6.283+T*0.002, arc=0.4+jh(i+402)*1.3, rr=Math.cos(lat)*1.08, y=Math.sin(lat)*1.08; double[] pv=null;
            for(int jj=0;jj<=36;jj++){ double a=sl+jj/36.0*arc; double[] p=jProj(rr*Math.cos(a),y,rr*Math.sin(a),R,cx,cy,rotY);
                if(pv!=null){ double d=(p[2]+pv[2])/2; g.setStroke(Color.color(1,0.69,0.29,clA(0.12+0.32*(d+1)/2))); g.setLineWidth(d>0?1.0:0.5); g.strokeLine(pv[0],pv[1],p[0],p[1]); } pv=p; } }
        // orbiting debris
        for(double[] d:jDebris){ double a=T*0.009*d[1]+d[3]; double rd=d[0]*orbit; double[] p=jProj(Math.cos(a)*Math.cos(d[2])*rd,Math.sin(d[2])*Math.sin(a*0.8)*rd,Math.sin(a)*rd,R,cx,cy,rotY);
            g.setFill(d[4]>0?Color.color(1,0.75,0.35,0.8):Color.color(0.9,0.47,0.16,0.6)); double s=d[4]>0?2.2:1.5; g.fillRect(p[0]-s/2,p[1]-s/2,s,s); }
        // drifting code-text
        g.setFont(javafx.scene.text.Font.font("Menlo",9)); g.setTextAlign(javafx.scene.text.TextAlignment.CENTER);
        for(double[] tx:jTexts){ double th=tx[1]+T*tx[5]*tx[6]; double tr=tx[2]*orbit; double[] p=jProj(Math.sin(tx[0])*Math.cos(th)*tr,Math.cos(tx[0])*tr,Math.sin(tx[0])*Math.sin(th)*tr,R,cx,cy,rotY);
            g.setFill(Color.color(1,0.59,0.18,clA(tx[3]*0.9*Math.pow((p[2]+1)/2, 1.7)))); g.fillText(JCODE[(int)tx[4]],p[0],p[1]); }
        // fire-particle shell (dotted globe) - held STATIC (fixed rotation) while everything else spins
        for(int i=0;i<N;i++){ double[] p=jProj(ux[i]*0.5,uy[i]*0.5,uz[i]*0.5,R,cx,cy,0.2); double d=p[2],rim=1-Math.abs(d); boolean front=d>0;
            double sd=seed[i]/10.0, a=(front?0.6:0.18)*(0.15+0.85*Math.pow(rim,1.2))*(0.4+0.7*sd); if(a<0.05) continue;
            setFill(fire(0.45+0.4*sd+heat*0.3), Math.min(0.95,a*hb)); double sz=0.6+1.5*rim; g.fillOval(p[0]-sz/2,p[1]-sz/2,sz,sz); }
        // blinding core (steady; swells a touch with heat/voice)
        double cs=1+heat*0.18+vLevelSmooth*0.28;
        g.setFill(new javafx.scene.paint.RadialGradient(0,0,cx,cy,R*0.46*cs,false,javafx.scene.paint.CycleMethod.NO_CYCLE,
            new javafx.scene.paint.Stop(0.0,Color.color(1,1,0.99,1)), new javafx.scene.paint.Stop(0.14,Color.color(1,0.97,0.88,0.95)), new javafx.scene.paint.Stop(0.38,Color.color(1,0.77,0.38,0.55)),
            new javafx.scene.paint.Stop(0.66,Color.color(1,0.55,0.20,0.18)), new javafx.scene.paint.Stop(1.0,Color.color(1,0.51,0.16,0))));
        g.fillOval(cx-R*0.46*cs,cy-R*0.46*cs,R*0.92*cs,R*0.92*cs);
        g.setFill(Color.color(1,1,1,0.9)); g.fillOval(cx-R*0.05,cy-R*0.05,R*0.1,R*0.1);
        // gyro rings (front)
        gyroJ(cx,cy,R*1.24, T*0.0045, 1.05, -T*0.85); gyroJ(cx,cy,R*1.32, 2.15-T*0.006, 0.82, T*1.05);
        // HUD tick ring
        g.setStroke(Color.color(1,0.70,0.30,0.15)); g.setLineWidth(0.7);
        for(int k=0;k<64;k++){ double a=k*Math.PI/32,r0=R*1.75,r1=R*(k%8==0?1.85:1.8); g.strokeLine(cx+Math.cos(a)*r0,cy+Math.sin(a)*r0,cx+Math.cos(a)*r1,cy+Math.sin(a)*r1); }
    }

    /** Compact "star" shown while collapsed: a miniature of the orb - a white-hot core, the same fire-palette radial
     *  glow, and a few flickering embers, breathing gently. A handful of draw calls, so the GPU is nearly free. */
    private void drawStar(double cx, double cy, double r){
        double pulse = 0.92 + 0.08 * Math.sin(t * 3.0) + 0.05 * Math.sin(t * 7.3 + 1.1);   // gentle breathing flicker
        double[] gold   = fire(0.90), orange = fire(0.60), ember = fire(0.32);
        double glowR = r * 5.4 * pulse;
        // fiery radial glow: white-hot centre -> gold -> orange -> ember -> transparent (mirrors the orb's core)
        javafx.scene.paint.RadialGradient rg = new javafx.scene.paint.RadialGradient(0, 0, cx, cy, glowR, false,
            javafx.scene.paint.CycleMethod.NO_CYCLE,
            new javafx.scene.paint.Stop(0.00, Color.color(1, 1, 1, 0.95)),
            new javafx.scene.paint.Stop(0.13, colorOf(gold,   0.90 * pulse)),
            new javafx.scene.paint.Stop(0.36, colorOf(orange, 0.48 * pulse)),
            new javafx.scene.paint.Stop(0.68, colorOf(ember,  0.16 * pulse)),
            new javafx.scene.paint.Stop(1.00, Color.color(0, 0, 0, 0)));
        g.setFill(rg); g.fillOval(cx - glowR, cy - glowR, glowR * 2, glowR * 2);
        // white-hot dense core (20% smaller, but the glow around it keeps it clearly emitting light)
        double cr = r * 1.24 * pulse;
        g.setFill(Color.color(1, 1, 1, 0.97)); g.fillOval(cx - cr, cy - cr, cr * 2, cr * 2);
        // a few flickering embers drifting around it for texture (cheap, ~12 dots)
        for (int k = 0; k < 12; k++){
            double a = k / 12.0 * Math.PI * 2 + t * 0.35;
            double rad = r * (2.3 + 1.3 * Math.sin(k * 2.3 + t * 1.4));
            double ex = cx + Math.cos(a) * rad, ey = cy + Math.sin(a) * rad * 0.92;
            double es = 0.7 + 0.9 * Math.abs(Math.sin(k * 1.7 + t * 2.1));
            setFill(gold, 0.45 * es); g.fillOval(ex - es, ey - es, es * 2, es * 2);
        }
    }

    /** Fire-palette colour with the live tint applied, as a Color (for gradient stops). Mirrors setFill(). */
    private Color colorOf(double[] c, double a){
        return Color.color(clamp(c[0]*tint[0]/255,0,1), clamp(c[1]*tint[1]/255,0,1), clamp(c[2]*tint[2]/255,0,1), clamp(a,0,1));
    }


    // ---------- searching scan sweep ----------
    private void drawScan(double cx,double cy,double R){
        if (!behavior.isScanActive()) return;
        double ang=behavior.getScanAngle();
        for (int s2=0;s2<3;s2++){
            double a2=ang - s2*0.15;
            double alpha=(1-s2/3.0)*0.5;
            g.setStroke(Color.color(1,235/255.0,180/255.0,clamp(alpha,0,1)));
            g.setLineWidth(2.2-s2*0.5);
            g.strokeArc(cx-R*0.9,cy-R*0.9,R*1.8,R*1.8, Math.toDegrees(a2)-9, 18, javafx.scene.shape.ArcType.OPEN);
            g.setStroke(Color.color(1,235/255.0,180/255.0,clamp(alpha*0.5,0,1)));
            g.strokeLine(cx,cy, cx+Math.cos(a2)*R*0.9, cy+Math.sin(a2)*R*0.9);
        }
    }

    // ---------- error nuke shockwaves (horizontal, mild, symmetric) ----------
    private void drawErrorWaves(double cx,double cy,double R){
        double errTimer=behavior.getErrorTimer();
        for (OrbBehavior.Wave wv : behavior.getErrorWaves()){
            double rr0=wv.r*R;                    // wv.r is fraction of R
            double prog=(rr0 - R*0.3)/(R*1.7);
            double fade=Math.sin(clamp(prog,0,1)*Math.PI);
            if (fade<0.02) continue;
            double ry=rr0*0.5;                    // round-ish oval, up AND down
            double age=errTimer - wv.born;
            int STEPS=140;
            double[][] pts=new double[STEPS+1][2];
            for (int i=0;i<=STEPS;i++){
                double ang=Math.PI*2*i/STEPS;
                double ripple=Math.sin(ang*8+age*10)*0.007 + Math.sin(ang*14-age*7)*0.004;
                double rrr=rr0*(1+ripple);
                pts[i][0]=cx+Math.cos(ang)*rrr;
                pts[i][1]=cy+Math.sin(ang)*ry*(1+ripple);
            }
            g.setLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
            g.setLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
            // soft glow
            g.setStroke(Color.color(1,55/255.0,28/255.0,clamp(fade*0.10,0,1)));
            g.setLineWidth(6*fade+1); strokePoly(pts);
            // leading edge
            g.setStroke(Color.color(1,70/255.0,35/255.0,clamp(fade*0.28,0,1)));
            g.setLineWidth(1.6*fade+0.4); strokePoly(pts);
            // hot highlight
            g.setStroke(Color.color(1,170/255.0,110/255.0,clamp(fade*0.18,0,1)));
            g.setLineWidth(0.8*fade+0.2); strokePoly(pts);
        }
    }
    private void strokePoly(double[][] pts){
        g.beginPath(); g.moveTo(pts[0][0],pts[0][1]);
        for (int i=1;i<pts.length;i++) g.lineTo(pts[i][0],pts[i][1]);
        g.stroke();
    }

    // ---------- skeleton (unstable woven cage) ----------
    private void drawSkeleton(double cx,double cy,double R){
        // instability frequency scales with heat: idle = slow/calm, extreme = fast/violent
        double sf = 0.25 + heat*0.9;   // frequency multiplier
        double sR=R*0.33*(1 + 0.03*Math.sin(t*23.7*sf) + 0.015*Math.sin(t*41.3*sf));
        // soft glow bloom under the cage (matches preview)
        double[] gcol=fire(Math.min(1,0.55+heat*0.4+0.25));
        if (skGlowImg==null) buildGlowImages(R);
        double gR=R*0.33*1.9;                       // FIXED radius (no breathing) -> cached blit, not a live gradient
        g.drawImage(skGlowImg, cx-gR, cy-gR, gR*2, gR*2);
        double jx=0.18*Math.sin(t*7.3*sf)+0.10*Math.sin(t*19.1*sf);
        double jy=0.18*Math.cos(t*6.1*sf)+0.10*Math.sin(t*15.7*sf);
        double amp = 0.35 + heat*0.65;   // idle = smaller wobble
        double ax=rotY*0.7+0.2+jx*amp, ay=-rotY*1.0+jy*amp;
        double temp=0.55+heat*0.4;
        double cosA=Math.cos(ay),sinA=Math.sin(ay),cosX=Math.cos(ax),sinX=Math.sin(ax);
        double jit=0.006+heat*0.012;
        for (double[][] loop: cage){
            double prevx=0,prevy=0,prevz=0; boolean have=false;
            for (int idx=0; idx<loop.length; idx++){
                double[] v=loop[idx];
                // rotate
                double x1=v[0]*cosA - v[2]*sinA, z1=v[0]*sinA + v[2]*cosA;
                double y1=v[1]*cosX - z1*sinX, z2=v[1]*sinX + z1*cosX;
                double tx=Math.sin(t*13*sf+idx*1.7)*jit, ty=Math.cos(t*11*sf+idx*2.1)*jit;
                double px=cx+(x1+tx)*sR, py=cy+(y1+ty)*sR, pz=z2;
                if (have){
                    double depth=((pz+prevz)/2+1)/2;
                    setStroke(fire(temp+depth*0.18), 0.12+0.5*depth);
                    g.setLineWidth(0.4+depth*0.7);
                    g.strokeLine(prevx,prevy,px,py);
                }
                prevx=px; prevy=py; prevz=pz; have=true;
            }
        }
        // blinding center - soft radial bloom (matches preview gradient)
        double brR=R*0.33*0.55;                     // FIXED radius (no breathing) -> cached blit
        g.drawImage(bloomImg, cx-brR, cy-brR, brR*2, brR*2);
    }

    // ---------- lightning ----------
    private void drawLightning(double cx,double cy,double R,double cosY,double sinY){
        final double INNER=0.33;
        for (int bi=0; bi<bolts.size(); bi++){
            Bolt b=bolts.get(bi);
            b.life+=0.016*motion;   // lightning stops arcing as the reactor stills (motion -> 0)
            if (b.life>b.maxLife){ bolts.set(bi,newBolt()); continue; }
            double prog=b.life/b.maxLife;
            double env=Math.pow(1-prog,1.6)*(0.7+0.3*Math.sin(prog*40));
            if (env<0.04) continue;
            List<double[]> path=fractalBolt(b.dx,b.dy,b.dz,INNER,b.reach,b.seed,1,R,cx,cy,cosY,sinY);
            double avgZ=0; for (double[] p: path) avgZ+=p[2]; avgZ/=path.size();
            double depth=(avgZ+1)/2;
            double[] glowC=fire(Math.min(1,0.55+heat*0.3));
            strokeBolt(path, 1.6*env+0.3, 6*env, 0.9*env*(0.55+0.45*depth), 0.16*env*(0.5+depth), glowC);
            if (b.branch && path.size()>4){
                int nb=2+rnd.nextInt(2);
                for (int kk=0;kk<nb;kk++){
                    int bp=(int)(path.size()*(0.4+rnd.nextDouble()*0.4));
                    if (bp>=path.size()-1) continue;
                    double fdx=b.dx+(rnd.nextDouble()-0.5)*0.7, fdy=b.dy+(rnd.nextDouble()-0.5)*0.7, fdz=b.dz+(rnd.nextDouble()-0.5)*0.7;
                    double fl=Math.sqrt(fdx*fdx+fdy*fdy+fdz*fdz); fdx/=fl;fdy/=fl;fdz/=fl;
                    double curR=INNER+(b.reach-INNER)*((double)bp/path.size());
                    List<double[]> fp=fractalBolt(fdx,fdy,fdz,curR,b.reach*0.95,b.seed+kk*31.7,1.7,R,cx,cy,cosY,sinY);
                    if (fp.size()>1) strokeBolt(fp, 1.0*env+0.2, 3.5*env, 0.7*env*(0.5+depth), 0.10*env, glowC);
                }
            }
        }
    }

    private List<double[]> fractalBolt(double dx,double dy,double dz,double innerR,double reach,
                                       double seedB,double jitterT,double R,double cx,double cy,double cosY,double sinY){
        // basis
        double uxx=-dy, uyy=dx, uzz=0;
        if (Math.abs(dx)<1e-3 && Math.abs(dy)<1e-3){ uxx=1;uyy=0;uzz=0; }
        double ul=Math.sqrt(uxx*uxx+uyy*uyy+uzz*uzz); uxx/=ul;uyy/=ul;uzz/=ul;
        double vxx=dy*uzz-dz*uyy, vyy=dz*uxx-dx*uzz, vzz=dx*uyy-dy*uxx;
        double[] start={dx*innerR,dy*innerR,dz*innerR}, end={dx*reach,dy*reach,dz*reach};
        List<double[]> pts=new ArrayList<>(); pts.add(start); pts.add(end);
        double displace=0.13*(0.6+heat*0.6);
        for (int iter=0;iter<5;iter++){
            List<double[]> np=new ArrayList<>();
            for (int i=0;i<pts.size()-1;i++){
                double[] a=pts.get(i), bb=pts.get(i+1);
                np.add(a);
                double mx=(a[0]+bb[0])/2, my=(a[1]+bb[1])/2, mz=(a[2]+bb[2])/2;
                double amp=displace/(iter+1);
                double r1=Math.sin(seedB+i*13.1+iter*7.7 + t*18*jitterT)*amp;
                double r2=Math.cos(seedB+i*9.3+iter*5.1 + t*15*jitterT)*amp;
                mx+=uxx*r1+vxx*r2; my+=uyy*r1+vyy*r2; mz+=uzz*r1+vzz*r2;
                np.add(new double[]{mx,my,mz});
            }
            np.add(pts.get(pts.size()-1));
            pts=np;
        }
        // project
        List<double[]> P=new ArrayList<>();
        for (double[] p: pts) P.add(proj(p[0],p[1],p[2],R,cx,cy,cosY,sinY));
        return P;
    }

    private void strokeBolt(List<double[]> P,double wCore,double wGlow,double aCore,double aGlow,double[] glowC){
        g.setLineCap(javafx.scene.shape.StrokeLineCap.ROUND);
        g.setLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        // glow
        setStroke(glowC,aGlow); g.setLineWidth(wGlow);
        g.beginPath(); g.moveTo(P.get(0)[0],P.get(0)[1]);
        for (int i=1;i<P.size();i++) g.lineTo(P.get(i)[0],P.get(i)[1]);
        g.stroke();
        // hot white core with taper
        for (int i=0;i<P.size()-1;i++){
            double u=i/(double)(P.size()-1);
            double wdt=Math.max(0.3, wCore*(1-u*0.85));
            g.setStroke(Color.color(1,251/255.0,240/255.0, clamp(aCore*(1-u*0.6),0,1)));
            g.setLineWidth(wdt);
            g.strokeLine(P.get(i)[0],P.get(i)[1],P.get(i+1)[0],P.get(i+1)[1]);
        }
    }

    // ---------- unstable rings ----------
    private void drawRings(double cx,double cy,double R){
        double mid=R*0.72;
        double temp=0.5+heat*0.35;
        double[] c=fire(temp);
        double[][] defs={
            {mid*1.02, Math.PI/3,  -rotY*1.1, 1.1, 0.42},
            {mid*1.08, -Math.PI/3,  rotY*0.8, 1.0, 0.36},
            {mid*1.05, Math.PI/2,   rotY*1.6, 1.0, 0.34},
            {mid*0.99, -Math.PI/5, -rotY*1.9, 1.1, 0.38}
        };
        for (int ri=0; ri<defs.length; ri++){
            double rad0=defs[ri][0], tilt=defs[ri][1], phase=defs[ri][2], lw=defs[ri][3], alpha=defs[ri][4];
            double rf = 0.25 + heat*0.9;            // instability frequency (idle slow)
            double inst=(0.05+heat*0.20);            // amplitude (idle calmer)
            double tiltW=tilt + inst*Math.sin(t*(2.1+ri*0.7)*rf+ri) + inst*0.5*Math.sin(t*(5.3+ri)*rf);
            double phaseW=phase + inst*0.6*Math.sin(t*(3.7+ri*1.3)*rf);
            double radT=1 + (0.01+heat*0.03)*Math.sin(t*(9+ri*2)*rf+ri*2.0);
            double ringR=rad0*radT;
            double ct=Math.cos(tiltW),st=Math.sin(tiltW);
            g.setLineWidth(lw);
            for (int front=1;front>=0;front--){
                g.beginPath(); boolean started=false;
                for (int i=0;i<=160;i++){
                    double ang=Math.PI*2*i/160;
                    double vr=ringR*(1+(0.005+heat*0.02)*Math.sin(ang*5+t*7*rf+ri));
                    double x=Math.cos(ang)*vr, z=Math.sin(ang)*vr, y=0;
                    double y1=y*ct - z*st, z1=y*st + z*ct;
                    double xx=x*Math.cos(phaseW)-z1*Math.sin(phaseW);
                    double zz=x*Math.sin(phaseW)+z1*Math.cos(phaseW);
                    int isFront=zz>=0?1:0;
                    double px=cx+xx, py=cy+y1;
                    if (isFront==front){ if(!started){g.moveTo(px,py);started=true;} else g.lineTo(px,py);} else started=false;
                }
                double depth=front==1?1:0.35;
                setStroke(c, alpha*depth);
                g.stroke();
            }
        }
    }

    // ---------- outer fire shell ----------
    private void drawShell(double cx,double cy,double R,double cosY,double sinY){
        double noiseAmp=0.14+heat*0.28, noiseFreq=1.5;
        double flow=0.5+heat*0.9;
        // project into a reused array with sort by z (no per-frame allocation)
        double[][] P=shellP; // px,py,z,vert,disp,seed,aAmt
        for (int i=0;i<N;i++){
            double d=noise.fbm(ux[i]*noiseFreq+t*flow, uy[i]*noiseFreq+t*0.25*flow, uz[i]*noiseFreq+t*flow);
            double disp=1 + d*noiseAmp + Math.max(0,d)*(0.13+heat*0.35);
            // VOICE MORPH: orb bulges/ripples with voice (Siri blob)
            if (vLevelSmooth>0.01){
                double vm = Math.sin(uy[i]*4 + t*6) * Math.cos(ux[i]*4 - t*4);
                disp += vLevelSmooth * (0.18 + 0.22*vm);
            }
            // ABSORB: pull particle toward core (0) and fade/shrink; stagger per particle
            double stagger=0.5+0.5*Math.sin(seed[i]*3.1);
            double aAmt=Math.max(0,Math.min(1, absorb*1.6 - stagger*0.6));
            disp *= (1-aAmt);                          // 1 shell -> 0 vanished
            double spiralA=aAmt*3.0;
            double spx=ux[i], spz=uz[i];
            if (spiralA>0.01){ double ca=Math.cos(spiralA),sa=Math.sin(spiralA); double nx=spx*ca-spz*sa; spz=spx*sa+spz*ca; spx=nx; }
            double x=spx*disp, y=uy[i]*disp, z=spz*disp;
            double x1=x*cosY-z*sinY, z1=x*sinY+z*cosY;
            P[i][0]=cx+x1*R; P[i][1]=cy+y*R; P[i][2]=z1; P[i][3]=uy[i]; P[i][4]=d; P[i][5]=seed[i]; P[i][6]=aAmt;
        }
        Integer[] order=shellOrder;
        for (int i=0;i<N;i++) order[i]=i;
        java.util.Arrays.sort(order,(a,b)->Double.compare(P[a][2],P[b][2]));
        for (int oi=0; oi<N; oi++){
            double[] p=P[order[oi]];
            double depth=(p[2]+1)/2;
            double rim=1-Math.abs(p[2]);
            boolean isFront=p[2]>0;
            double centerFade=rim;
            double shellVis=Math.pow(centerFade, isFront?1.6:0.9);
            // cull the hollow CENTRE harder (those particles barely read) so the budget concentrates on the rim
            if (shellVis<0.14 && rnd.nextDouble()>0.40) continue;
            double bottomHot=(1-(p[3]+1)/2);
            double crest=Math.max(0,p[4]);
            double temp=bottomHot*0.42 + crest*0.5 + heat*0.5;
            double[] c=fire(temp);
            double fl=0.6+0.4*Math.sin(t*4+p[5]*6);
            double aAmt=p[6];
            // more of the brightness AND size rides on shellVis (the rim) - so the visible edge stays dense/bright
            // with fewer total particles, while the centre stays dim and hollow.
            double a=(0.03+0.92*shellVis+0.16*depth)*(0.55+0.45*fl)*(0.15+0.85*Math.pow(1-aAmt,1.5));
            double s=(0.6+1.8*depth)*(0.85+0.5*Math.max(0,crest))*(0.42+1.05*shellVis)*(0.2+0.8*(1-aAmt));
            setFill(c, Math.min(0.95,a));
            g.fillOval(p[0]-s/2,p[1]-s/2,s,s);
        }
    }

    private static double clamp(double v,double lo,double hi){ return Math.max(lo,Math.min(hi,v)); }
}
