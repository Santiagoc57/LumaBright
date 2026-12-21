package com.lumacontrol.via;

/** Are we really driving towards this camera? Pure maths, one per camera, fed on every GPS fix. */
class Approach {
    float min = Float.MAX_VALUE;   // closest we have been
    int closing;                   // fixes in a row getting closer
    private float last = -1;

    /** Street cameras need a straight approach (parallel streets are close); mountain roads bend, so they get more room. */
    void fix(float d, float step, boolean road) {
        if (last >= 0 && step > 3) closing = last - d >= (road && d > 500 ? 0.35f : 0.65f) * step ? closing + 1 : 0;
        last = d; if (d < min) min = d;
    }
    boolean passed(float d) { return min < 120 && d > min + 60; }

    /** {@code off}: degrees between our heading and the camera; {@code wrongWay}: degrees between our heading and the one it watches (-1 unknown). */
    static boolean ahead(float d, float off, float wrongWay, boolean road, boolean onRoute) {
        boolean bends = road && d > 500;
        if (wrongWay >= 0 && wrongWay >= (bends ? 100 : 60)) return false;
        if (d < 60) return true;
        if (off >= (bends ? 65 : onRoute ? 60 : 50)) return false;
        double side = d * Math.sin(Math.toRadians(off));   // how far to the side of our line of travel it sits
        return bends || side < (onRoute ? Math.max(80, d * 0.25) : Math.max(50, d * 0.18));
    }
    /** Distance it will be at when the voice starts: GPS and speech together run about 1.5 s late. */
    static float soon(float d, float metersPerSecond) { return Math.max(0, d - metersPerSecond * 1.5f); }

    static float angle(float a, float b) { float x = Math.abs(((a - b) % 360 + 360) % 360); return x > 180 ? 360 - x : x; }
    static String distText(float d) {
        if (d >= 950) {
            int half = Math.round(d / 500f), km = half / 2;
            return km + (km == 1 ? " kilómetro" : " kilómetros") + (half % 2 == 1 ? " y medio" : "");
        }
        if (d >= 100) return (Math.round(d / 50f) * 50) + " metros";
        return "unos metros";
    }
}
