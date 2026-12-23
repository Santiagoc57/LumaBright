package com.lumacontrol.aspiradora;

import android.animation.ValueAnimator;
import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import static com.lumacontrol.aspiradora.Ui.*;

/**
 * A panel stuck to the bottom of the map. Drag it anywhere to open or close it; once open, its content scrolls.
 * It never moves the map behind it. `head` is always visible, `body` appears when it opens.
 */
public class Sheet extends LinearLayout {
    public final LinearLayout head, body;
    /** Called when it stops moving. */
    public Runnable idle;
    private final ScrollView scroll;
    private final int slop, below;
    private float frac;               // 0 closed, 1 open
    private float downX, downY, startFrac, lastY, speed; private long lastT;
    private boolean dragging; private ValueAnimator anim;

    /** @param below room kept under the head when closed (the tab bar floats there). */
    public Sheet(Context c, int below) {
        super(c); this.below = below; slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setOrientation(VERTICAL); setElevation(dp(6));
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        float r = dp(26); g.setColor(BG); g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); setBackground(g);
        LinearLayout grip = new LinearLayout(c); grip.setGravity(Gravity.CENTER); grip.setContentDescription("Abrir o cerrar el panel");
        View line = new View(c); line.setBackground(round(0xffc9c3b7, 3)); grip.addView(line, new LayoutParams(dp(44), dp(5)));
        addView(grip, new LayoutParams(-1, dp(26)));
        head = new LinearLayout(c); head.setOrientation(VERTICAL); head.setPadding(dp(14), 0, dp(14), dp(12)); addView(head, new LayoutParams(-1, -2));
        body = new LinearLayout(c); body.setOrientation(VERTICAL); body.setPadding(dp(14), 0, dp(14), below + dp(8));
        scroll = new ScrollView(c); scroll.setOverScrollMode(OVER_SCROLL_NEVER); scroll.addView(body); addView(scroll, new LayoutParams(-1, -2));
        grip.setOnClickListener(v -> settle(frac < 0.5f));
    }

    public boolean busy() { return dragging || anim != null && anim.isRunning(); }
    public boolean isOpen() { return frac > 0.5f; }
    public void close() { if (frac > 0) settle(false); }
    public int peek() { return head.getBottom() + below; }
    private float travel() { return Math.max(1, getHeight() - peek()); }
    private void place() { setTranslationY((1 - frac) * travel()); }

    @Override protected void onLayout(boolean ch, int l, int t, int r, int b) { super.onLayout(ch, l, t, r, b); place(); }

    private void settle(boolean open) {
        if (anim != null) anim.cancel();
        if (!open) scroll.smoothScrollTo(0, 0);
        anim = ValueAnimator.ofFloat(frac, open ? 1 : 0); anim.setDuration(220); anim.setInterpolator(new DecelerateInterpolator());
        anim.addUpdateListener(a -> { frac = (float) a.getAnimatedValue(); place(); });
        anim.addListener(new android.animation.AnimatorListenerAdapter() { @Override public void onAnimationEnd(android.animation.Animator a) { if (idle != null) post(idle); } });
        anim.start();
    }

    private void down(MotionEvent e) {
        if (anim != null) anim.cancel();
        dragging = false; downX = e.getRawX(); downY = lastY = e.getRawY(); lastT = e.getEventTime(); speed = 0; startFrac = frac;
    }
    /** The drag is ours unless the open content still has something to scroll. */
    private boolean mine(MotionEvent e) {
        float dy = e.getRawY() - downY, dx = e.getRawX() - downX;
        if (Math.abs(dy) < slop || Math.abs(dy) < Math.abs(dx)) return false;
        return frac < 1 || dy > 0 && scroll.getScrollY() == 0;
    }
    private void begin(MotionEvent e) { dragging = true; downY = e.getRawY(); startFrac = frac; }

    // raw coordinates: the view itself moves under the finger
    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: down(e); return false;
            case MotionEvent.ACTION_MOVE: if (mine(e)) { begin(e); return true; } return false;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: if (frac > 0 && frac < 1) settle(frac > 0.5f); return false;
        }
        return false;
    }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: return true;
            case MotionEvent.ACTION_MOVE: {
                if (!dragging) { if (!mine(e)) return true; begin(e); }
                float y = e.getRawY(); long t = e.getEventTime();
                if (t > lastT) { speed = 0.4f * speed + 0.6f * (y - lastY) / (t - lastT); lastY = y; lastT = t; }
                frac = Math.max(0, Math.min(1, startFrac - (y - downY) / travel())); place();
                return true;
            }
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                float v = speed / dens; // dp per ms
                boolean was = dragging; dragging = false;
                if (was || frac > 0 && frac < 1) settle(v < -0.35f || v <= 0.35f && frac > 0.5f);
                return true;
            }
        }
        return true;
    }
}
