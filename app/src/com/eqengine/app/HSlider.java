package com.eqengine.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Material-style horizontal slider for where the voices come from (0.8.2): -100 the left .. 0 the
 * middle .. +100 the right. Double-tap returns them to the middle. Disabled (no thumb, no touch) while
 * no seat is chosen. The listener sets the value back as it keeps it (whole steps of the wait).
 */
final class HSlider extends View {
    interface Listener {
        void onSlide(int value, boolean done);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private int value;
    private boolean on;
    private boolean dragging;
    private long lastDown;
    private boolean centred;
    private static final int OFF = android.graphics.Color.rgb(90, 98, 110);

    HSlider(Context c) {
        super(c);
        t.setTextAlign(Paint.Align.CENTER);
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setValue(int v, boolean enabled) {
        if (v == value && enabled == on) return;
        value = v;
        on = enabled;
        if (!on) dragging = false;
        invalidate();
    }

    private float d() {
        return getResources().getDisplayMetrics().density;
    }

    private float left() {
        return 40 * d();
    }

    private float right() {
        return getWidth() - 40 * d();
    }

    private float xFor(int v) {
        return left() + (v + 100) / 200f * (right() - left());
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = d();
        float y = 22 * d;
        // track
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.SURFACE_TOP);
        c.drawRoundRect(new android.graphics.RectF(left(), y - 4 * d, right(), y + 4 * d), 4 * d, 4 * d, p);
        // ticks
        for (int v = -100; v <= 100; v += 100) {
            p.setColor(on ? Ui.ON_SURFACE_VAR : Ui.OUTLINE);
            c.drawCircle(xFor(v), y, 3 * d, p);
        }
        // thumb, in the color of the marker on the car
        if (on) {
            p.setColor(Ui.SECONDARY);
            c.drawCircle(xFor(value), y, (dragging ? 15 : 13) * d, p);
        }
        // labels
        t.setTextSize(16 * d);
        label(c, "Left", -100, y + 34 * d);
        label(c, "Voices in the middle", 0, y + 34 * d);
        label(c, "Right", 100, y + 34 * d);
    }

    private void label(Canvas c, String s, int at, float y) {
        t.setColor(!on ? OFF : value == at ? Ui.ON_SURFACE : Ui.ON_SURFACE_VAR);
        c.drawText(s, xFor(at), y, t);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!on) return false;
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            long now = e.getEventTime();
            if (now - lastDown < 350) {
                lastDown = 0;
                set(0, true);
                // (after 0.7.6) the rest of this touch is ignored: its lift used to put the slider
                // back under the finger at once, so a double tap never centred it
                centred = true;
                return true;
            }
            lastDown = now;
            centred = false;
            dragging = true;
        }
        if (centred) {
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) centred = false;
            return true;
        }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            float f = (e.getX() - left()) / (right() - left());
            int v = Math.max(-100, Math.min(100, Math.round(f * 200f - 100f)));
            boolean done = a == MotionEvent.ACTION_UP;
            if (done) dragging = false;
            set(v, done);
        }
        if (a == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            set(value, true); // (what the drag did is kept, and saved)
        }
        return true;
    }

    /** The listener puts the value back with setValue, in its own steps. */
    private void set(int v, boolean done) {
        invalidate();
        if (listener != null) listener.onSlide(v, done);
    }
}
