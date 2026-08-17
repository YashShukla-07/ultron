

import java.util.ArrayList;
import java.util.List;

/**
 * OrbBehavior - the "living status display" brain, kept SEPARATE from the orb's
 * visual rendering (Orb.java). This holds all animated state that depicts what
 * Vyom is doing, and advances it over time. Orb.java reads these values to draw.
 *
 * Wiring: the app calls a trigger (e.g. modelUnload(), modelDownload(), error(),
 * searching(), thinking(), idle()), and this controller animates the shared
 * state. Orb.java queries getHeat(), getAbsorb(), getErrorWaves(), etc. each frame.
 *
 * To add a NEW process signature: add a trigger method + advance its state in step().
 */
public class OrbBehavior {

    public enum Process { IDLE, THINKING, SPEAKING, SEARCHING, UNLOAD, DOWNLOAD, ERROR }

    private volatile Process process = Process.IDLE;

    // ---- heat (fire temperature): idle red -> extreme white ----
    private double heat = 0.0, heatTarget = 0.0, heatVel = 0.0;

    // ---- absorb: 0 = full shell, 1 = shell absorbed into core (unload) ----
    private double absorb = 0.0, absorbTarget = 0.0;

    // ---- download rebuild progress 0..1 ----
    private double downloadProg = 0.0;

    // ---- searching scan sweep ----
    private double scanAngle = 0.0;
    private boolean scanActive = false;

    // ---- error nuke shockwaves ----
    public static class Wave { public double r; public double born; }
    private final List<Wave> errorWaves = new ArrayList<>();
    private boolean errorActive = false;
    private double errorTimer = 0.0;

    private double procTime = 0.0;   // time within current process

    // ---------- triggers (called by the app / engine) ----------
    public void idle()      { process = Process.IDLE;      procTime=0; heatTarget=0.0; absorbTarget=0.0; scanActive=false; }
    public void thinking()  { process = Process.THINKING;  procTime=0; heatTarget=0.55; absorbTarget=0.12; }
    public void speaking()  { process = Process.SPEAKING;  procTime=0; heatTarget=1.0; absorbTarget=0.0; }
    public void searching() { process = Process.SEARCHING; procTime=0; scanActive=true; absorbTarget=0.0; }
    public void modelUnload(){ process = Process.UNLOAD;   procTime=0; absorbTarget=1.0; }
    public void modelDownload(){ process = Process.DOWNLOAD; procTime=0; absorb=1.0; absorbTarget=0.0; downloadProg=0.0; }
    public void error()     { process = Process.ERROR;     procTime=0; errorActive=true; errorTimer=0; errorWaves.clear(); }

    public Process getProcess(){ return process; }

    // ---------- per-frame advance (fixed timestep to match tuning) ----------
    public void step() {
        final double DT = 0.016;
        procTime += DT;

        // heat spring easing - gentle so state changes glide instead of snapping
        double k=0.006, damp=0.86;
        heatVel += (heatTarget-heat)*k; heatVel*=damp; heat+=heatVel;
        if (heat<0) heat=0; if (heat>1) heat=1;

        // absorb easing (unload slower) - eased down for a smooth, slow transition
        double arate = (process==Process.UNLOAD)?0.012 : 0.03;
        absorb += (absorbTarget-absorb)*arate;

        // download: shell reforms as it downloads
        if (process==Process.DOWNLOAD) {
            downloadProg = Math.min(1.0, procTime/2.5);
            absorbTarget = 1.0 - downloadProg;
            if (downloadProg>=1.0 && absorb<0.03) idle();
        }

        // searching scan sweep
        if (scanActive) scanAngle += 0.05;

        // error nuke waves
        if (errorActive) {
            errorTimer += DT;
            if (errorWaves.isEmpty() ||
                errorTimer - errorWaves.get(errorWaves.size()-1).born > 0.45) {
                Wave w = new Wave(); w.r = 0.0; w.born = errorTimer; errorWaves.add(w);
            }
            if (errorTimer > 2.2) errorActive = false;
        }
        // advance + cull waves (r is in "fraction of R" units; Orb scales it)
        for (int i=errorWaves.size()-1; i>=0; i--) {
            errorWaves.get(i).r += 0.022;   // fraction-of-R per frame
            if (errorWaves.get(i).r > 2.0) errorWaves.remove(i);
        }
    }

    // ---------- getters for Orb.java to render ----------
    public double getHeat()        { return heat; }
    public double getAbsorb()      { return absorb; }
    public double getScanAngle()   { return scanAngle; }
    public boolean isScanActive()  { return scanActive || process==Process.SEARCHING; }
    public boolean isErrorActive() { return errorActive; }
    public double getErrorTimer()  { return errorTimer; }
    public List<Wave> getErrorWaves() { return errorWaves; }
    public double getProcTime()    { return procTime; }
}
