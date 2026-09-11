

/** Compact 3D simplex noise (public-domain style, after Stefan Gustavson / Ashima). */
public final class SimplexNoise {
    private static final int[][] GRAD3 = {
        {1,1,0},{-1,1,0},{1,-1,0},{-1,-1,0},{1,0,1},{-1,0,1},
        {1,0,-1},{-1,0,-1},{0,1,1},{0,-1,1},{0,1,-1},{0,-1,-1}
    };
    private final short[] perm = new short[512];

    public SimplexNoise(long seed) {
        short[] p = new short[256];
        for (int i = 0; i < 256; i++) p[i] = (short) i;
        java.util.Random r = new java.util.Random(seed);
        for (int i = 255; i > 0; i--) {
            int n = r.nextInt(i + 1);
            short t = p[i]; p[i] = p[n]; p[n] = t;
        }
        for (int i = 0; i < 512; i++) perm[i] = p[i & 255];
    }

    private static double dot(int[] g, double x, double y, double z) {
        return g[0]*x + g[1]*y + g[2]*z;
    }

    public double noise(double x, double y, double z) {
        final double F3 = 1.0/3.0, G3 = 1.0/6.0;
        double s = (x+y+z)*F3;
        int i = fastfloor(x+s), j = fastfloor(y+s), k = fastfloor(z+s);
        double t = (i+j+k)*G3;
        double X0=i-t, Y0=j-t, Z0=k-t;
        double x0=x-X0, y0=y-Y0, z0=z-Z0;
        int i1,j1,k1,i2,j2,k2;
        if (x0>=y0){
            if (y0>=z0){i1=1;j1=0;k1=0;i2=1;j2=1;k2=0;}
            else if (x0>=z0){i1=1;j1=0;k1=0;i2=1;j2=0;k2=1;}
            else {i1=0;j1=0;k1=1;i2=1;j2=0;k2=1;}
        } else {
            if (y0<z0){i1=0;j1=0;k1=1;i2=0;j2=1;k2=1;}
            else if (x0<z0){i1=0;j1=1;k1=0;i2=0;j2=1;k2=1;}
            else {i1=0;j1=1;k1=0;i2=1;j2=1;k2=0;}
        }
        double x1=x0-i1+G3, y1=y0-j1+G3, z1=z0-k1+G3;
        double x2=x0-i2+2*G3, y2=y0-j2+2*G3, z2=z0-k2+2*G3;
        double x3=x0-1+3*G3, y3=y0-1+3*G3, z3=z0-1+3*G3;
        int ii=i&255, jj=j&255, kk=k&255;
        double n0=0,n1=0,n2=0,n3=0;
        double t0=0.6-x0*x0-y0*y0-z0*z0;
        if (t0>=0){ t0*=t0; n0=t0*t0*dot(GRAD3[perm[ii+perm[jj+perm[kk]]]%12],x0,y0,z0); }
        double t1=0.6-x1*x1-y1*y1-z1*z1;
        if (t1>=0){ t1*=t1; n1=t1*t1*dot(GRAD3[perm[ii+i1+perm[jj+j1+perm[kk+k1]]]%12],x1,y1,z1); }
        double t2=0.6-x2*x2-y2*y2-z2*z2;
        if (t2>=0){ t2*=t2; n2=t2*t2*dot(GRAD3[perm[ii+i2+perm[jj+j2+perm[kk+k2]]]%12],x2,y2,z2); }
        double t3=0.6-x3*x3-y3*y3-z3*z3;
        if (t3>=0){ t3*=t3; n3=t3*t3*dot(GRAD3[perm[ii+1+perm[jj+1+perm[kk+1]]]%12],x3,y3,z3); }
        return 32.0*(n0+n1+n2+n3);
    }

    /** fractal Brownian motion - 4 octaves. */
    public double fbm(double x, double y, double z) {
        double v=0, a=0.5, f=1;
        for (int o=0;o<4;o++){ v+=a*noise(x*f,y*f,z*f); f*=2; a*=0.5; }
        return v;
    }

    private static int fastfloor(double x){ int xi=(int)x; return x<xi?xi-1:xi; }
}
