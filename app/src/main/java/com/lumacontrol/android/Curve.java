package com.lumacontrol.android;

/** Pure Java: maps ambient lux into a configured percentage. */
public final class Curve {
    private static final double[] LUX = {0, 5, 30, 100, 300, 1000, 5000, 20000};
    private static final double[] FRACTION = {0, .06, .16, .30, .44, .62, .84, 1};
    public static double target(double lux, int min, int max, int bias) {
        lux = Math.max(0, lux);
        double f = 1;
        for (int i=1; i<LUX.length; i++) {
            if (lux <= LUX[i]) {
                double t = (Math.log1p(lux)-Math.log1p(LUX[i-1]))/(Math.log1p(LUX[i])-Math.log1p(LUX[i-1]));
                f = FRACTION[i-1] + t*(FRACTION[i]-FRACTION[i-1]); break;
            }
        }
        return Math.max(min, Math.min(max, min + (max-min)*f + bias));
    }
    public static int toSystem(double percent) { return Math.max(1, Math.min(255, (int)Math.round(255*percent/100.0))); }
    /** True if hour h is inside [from,to), wrapping past midnight. */
    public static boolean inWindow(int h, int from, int to) { if (from==to) return false; return from<to ? h>=from && h<to : h>=from || h<to; }
    public static int toPercent(int system) { return (int)Math.round(system*100.0/255); }
}
