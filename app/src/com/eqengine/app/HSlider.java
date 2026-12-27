package com.eqengine.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

/**
 * Material-style horizontal slider for where the sound is moved to: -100 the left .. 0 as recorded ..
 * +100 the right (0.8.4), filled from the middle. The dots half way are about where it is centered for a
 * front seat. It is dragged from where it is (0.9.0: a tap moves nothing), and a double tap puts it back as
 * recorded. The listener sets the value back as it keeps it (whole steps).
 */
final class HSlider extends View {
    interface Listener {
        void onSlide(int value, boolean done);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Listener listener;
    private int value;
    private final SlideTouch touch = new SlideTouch();
    private int downValue;
    private boolean held, changed; // a finger is on it; this drag has changed it
    private final String sLeft, sOff, sRight;
    private float labelSize;

    HSlider(Context c) {
        super(c);
        t.setTextAlign(Paint.Align.CENTER);
        sLeft = L.s(R.string.hslider_left);
        sOff = L.s(R.string.hslider_off);
        sRight = L.s(R.string.hslider_right);
    }

    void setListener(Listener l) {
        listener = l;
    }

    void setValue(int v) {
        if (v == value) return;
        value = v;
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
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        // the end labels are centred 40 dp from the view's ends
        float d = d(), base = 16 * d, end = 2 * left() - 4 * d;
        labelSize = Math.min(Ui.fitSize(t, sOff, base, right() - left() - 2 * end),
                Math.min(Ui.fitSize(t, sLeft, base, end), Ui.fitSize(t, sRight, base, end)));
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = d();
        float y = 22 * d;
        // track
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.SURFACE_TOP);
        c.drawRoundRect(new android.graphics.RectF(left(), y - 4 * d, right(), y + 4 * d), 4 * d, 4 * d, p);
        // the move, from the middle
        if (value != 0) {
            p.setColor(Ui.SECONDARY);
            c.drawRoundRect(new android.graphics.RectF(Math.min(xFor(0), xFor(value)), y - 4 * d, Math.max(xFor(0), xFor(value)), y + 4 * d),
                    4 * d, 4 * d, p);
        }
        // ticks
        p.setColor(Ui.ON_SURFACE_VAR);
        for (int v = -100; v <= 100; v += 50) c.drawCircle(xFor(v), y, 3 * d, p);
        // thumb, in the color of the arrow on the car
        p.setColor(value != 0 ? Ui.SECONDARY : Ui.ON_SURFACE_VAR);
        c.drawCircle(xFor(value), y, (held ? 15 : 13) * d, p);
        // labels
        t.setTextSize(labelSize);
        label(c, sLeft, -100, y + 34 * d);
        label(c, sOff, 0, y + 34 * d);
        label(c, sRight, 100, y + 34 * d);
    }

    private void label(Canvas c, String s, int at, float y) {
        t.setColor(value == at ? Ui.ON_SURFACE : Ui.ON_SURFACE_VAR);
        c.drawText(s, xFor(at), y, t);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            touch.down(0, e.getX(), e.getY(), e.getEventTime(), d());
            downValue = value;
            held = true;
            changed = false;
            invalidate();
            return true;
        }
        if (!held) return true;
        if (a == MotionEvent.ACTION_CANCEL) {
            // (Android gives a cancelled touch another place than the finger's: what the drag did is kept, and saved)
            if (changed) set(value, true);
            touch.forget();
            held = false;
            invalidate();
            return true;
        }
        boolean up = a == MotionEvent.ACTION_UP;
        if (!up && a != MotionEvent.ACTION_MOVE) return true;
        float by = touch.moved(e.getX(), e.getY());
        if (touch.dragging()) {
            int v = Math.max(-100, Math.min(100, Math.round(downValue + by / (right() - left()) * 200f)));
            if (v != downValue) changed = true;
            if (changed) set(v, up);
        }
        if (up) {
            if (touch.doubleTap() && value != 0) set(0, true);
            held = false;
            invalidate();
        }
        return true;
    }

    /** The listener puts the value back with setValue, in its own steps. */
    private void set(int v, boolean done) {
        invalidate();
        if (listener != null) listener.onSlide(v, done);
    }
}
