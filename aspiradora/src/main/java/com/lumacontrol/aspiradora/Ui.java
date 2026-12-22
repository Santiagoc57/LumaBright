package com.lumacontrol.aspiradora;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Light, paper-and-sage look: different on purpose from the dark Luma apps. */
public final class Ui {
    static final int BG = 0xfff4f0e8, SURFACE = 0xffffffff, INK = 0xff1e1d1a, MUTED = 0xff8a8378, LINE = 0xffe6e0d5,
        SAGE = 0xff3e6b5b, SAGE_SOFT = 0xffe1eae4, CLAY = 0xffd0704a, CLAY_SOFT = 0xfff6e3da;
    static final Typeface SERIF = Typeface.create("serif", Typeface.BOLD);
    static final Typeface SANS = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface SANS_MED = Typeface.create("sans-serif-medium", Typeface.NORMAL);

    static float dens;
    static int dp(float v) { return Math.round(v * dens); }

    static GradientDrawable round(int color, float radiusDp) {
        GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(dp(radiusDp)); return g;
    }
    static GradientDrawable outline(int fill, int stroke, float radiusDp) {
        GradientDrawable g = round(fill, radiusDp); g.setStroke(dp(1), stroke); return g;
    }

    static TextView text(Context c, String s, float sp, int color, Typeface tf) {
        TextView t = new TextView(c); t.setText(s); t.setTextSize(sp); t.setTextColor(color); t.setTypeface(tf);
        return t;
    }

    static LinearLayout.LayoutParams lp(int w, int h, int top) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(w, h); l.topMargin = dp(top); return l;
    }

    /** A white card with soft corners. */
    static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(SURFACE, 26)); l.setPadding(dp(18), dp(16), dp(18), dp(18)); l.setElevation(dp(1));
        return l;
    }

    /** Small all-caps label above a group. */
    static TextView eyebrow(Context c, String s) {
        TextView t = text(c, s.toUpperCase(), 11.5f, MUTED, SANS_MED); t.setLetterSpacing(0.12f); return t;
    }

    interface Pick { void on(int index); }

    /** Pill segmented control: the chosen option rises as a white chip. */
    static LinearLayout segmented(Context c, String[] opts, int sel, Pick pick) {
        LinearLayout row = new LinearLayout(c); row.setBackground(round(BG, 22)); row.setPadding(dp(4), dp(4), dp(4), dp(4));
        for (int i = 0; i < opts.length; i++) {
            final int k = i;
            TextView t = text(c, opts[i], 13.5f, i == sel ? INK : MUTED, i == sel ? SANS_MED : SANS);
            t.setGravity(Gravity.CENTER); t.setPadding(dp(4), dp(10), dp(4), dp(10)); t.setMaxLines(2);
            if (i == sel) { t.setBackground(round(SURFACE, 18)); t.setElevation(dp(2)); }
            t.setOnClickListener(v -> { if (k != sel) pick.on(k); });
            row.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        }
        return row;
    }

    /** Round soft toggle drawn as a pill with a knob. */
    static View toggle(Context c, boolean on, View.OnClickListener l) {
        LinearLayout tr = new LinearLayout(c); tr.setBackground(round(on ? SAGE : LINE, 16));
        tr.setPadding(dp(3), dp(3), dp(3), dp(3)); tr.setGravity(on ? Gravity.END : Gravity.START);
        View knob = new View(c); knob.setBackground(round(SURFACE, 13)); knob.setElevation(dp(1));
        tr.addView(knob, new LinearLayout.LayoutParams(dp(24), dp(24)));
        tr.setOnClickListener(l);
        return tr;
    }
}
