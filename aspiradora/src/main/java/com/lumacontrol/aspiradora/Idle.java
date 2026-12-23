package com.lumacontrol.aspiradora;

/**
 * The robot standing still away from its dock, spending battery: after a while it's time to send it home (it can't be
 * switched off remotely). If it is still out some time after that, say so once.
 */
public class Idle {
    static final int NOTHING = 0, GO_HOME = 1, NOT_BACK = 2;
    /** Longer than this without news, nobody knows how long it has been still. Checks come every ~15 min. */
    private static final long GAP = 40 * 60000;

    private long since, last;
    private int told; // 0 nothing yet, 1 sent home, 2 said it's still out

    int step(Robot.Status s, long now, int minutes) {
        if (now - last > GAP) since = 0;
        last = now;
        if (s.cleaning() || atDock(s)) { since = 0; told = 0; return NOTHING; }
        boolean trouble = s.error > 0 && s.error < 2000 && s.error != 502; // stuck: it needs hands, and that has its own notice
        if (minutes <= 0 || trouble || !(s.state == 0 || s.state == 1 || s.paused())) { since = 0; return NOTHING; }
        if (since == 0) since = now;
        if (told == 2 || now - since < minutes * 60000L) return NOTHING;
        since = now;
        return ++told == 1 ? GO_HOME : NOT_BACK;
    }

    /** «Ready» (1) doesn't say where it is: charging or full, take it as the dock. */
    private static boolean atDock(Robot.Status s) { return s.docked() || s.state == 1 && (s.charge == 0 || s.battery >= 100); }

    /** The order didn't get through: try again on the next look. */
    void notSent(int minutes) { told = 0; since -= minutes * 60000L; }
    /** Still, and something is left to do about it. */
    boolean waiting() { return since > 0 && told < 2; }

    String save() { return since + "," + last + "," + told; }
    static Idle read(String t) {
        Idle i = new Idle();
        try { String[] p = t.split(","); i.since = Long.parseLong(p[0]); i.last = Long.parseLong(p[1]); i.told = Integer.parseInt(p[2]); } catch (Exception e) { return new Idle(); }
        return i;
    }
}
