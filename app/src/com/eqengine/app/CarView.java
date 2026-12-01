package com.eqengine.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;

/**
 * Overhead view of a car's cabin (front at the top, the car's left on the left) with its six speakers.
 * The view shows the cabin only (0.7.8): the hood runs off the top (the card's top edge) and the trunk
 * fades out at the bottom. The chosen front seat is lit, with the listener in it; a marker on the
 * dashboard is where the voices come from (0.8.2: before, a dot across the front row was the listener,
 * which read as where the sound goes); the speakers that wait for the others are dimmed, with how long
 * beside them. The stereo width is a dimension line across the windshield, from tweeter to tweeter at
 * 100 % (grey: off, as recorded), green when changed. A tap on a front seat chooses it, a sideways drag
 * moves the voices (as far as the finger moves; nothing while no seat is chosen); a drag that starts on
 * the windshield (above the dashboard) sets the width instead.
 */
final class CarView extends View {
    interface Listener {
        /** A front seat was tapped: -1 the left one, 1 the right one. */
        void onSeat(int seat);

        /** The voices were dragged: -100 the left .. 100 the right. */
        void onVoice(int v, boolean done);

        void onStereoWidth(int pct, boolean done);
    }

    /** The part of the car's length shown (fractions of the car's length): from the hood to past the rear bench. */
    private static final float YA = 0.14f, YB = 0.82f;
    /** The listener's head, over the front of the seat back, and the front seats' distance from the centre line. */
    private static final float HY = 0.47f, SX = 0.22f;
    /** The dashboard's top edge, and how far the voices' marker goes from the centre line along it. */
    private static final float DASH = 0.29f, VX = 0.40f;
    /** A speaker that waits. */
    private static final int WAITS = Color.rgb(70, 80, 94);
    /** The tweeters' distance from the centre line, as a fraction of the car's width: the width line's ends at 100 %. */
    private static final float TW = 0.41f;
    private static final int BACK = Color.rgb(56, 65, 78);
    private static final int GREEN = Color.rgb(108, 214, 140);
    /** The voices' line along the dashboard and the marker's waves. */
    private static final int RAIL = Color.rgb(92, 72, 40), WAVE = Color.rgb(200, 145, 65);

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fade = new Paint();
    private final RectF r = new RectF();
    private final Path path = new Path();
    private Listener listener;
    private int seat, voice, width = 100;
    private float waitMs;
    private boolean widthDrag, moved;
    private float downX, downY;
    private int downWidth, downVoice;
    // geometry of the last draw
    private float cx, top, W, H;
    private int fadeH = -1;

    CarView(Context c) {
        super(c);
        t.setTextAlign(Paint.Align.CENTER);
    }

    void setListener(Listener l) {
        listener = l;
    }

    /** seat -1 the left front seat, 0 none, 1 the right one; voice -100 .. 100; waitMs = how long that side's speakers wait */
    void setSeat(int seat, int voice, float waitMs) {
        if (seat == this.seat && voice == this.voice && waitMs == this.waitMs) return;
        this.seat = seat;
        this.voice = voice;
        this.waitMs = waitMs;
        invalidate();
    }

    /** The stereo width, percent (100 = as recorded). */
    void setWidth(int pct) {
        if (width == pct) return;
        width = pct;
        invalidate();
    }

    private float d() {
        return getResources().getDisplayMetrics().density;
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = d();
        float w = getWidth(), h = getHeight();
        H = h / (YB - YA);
        W = H * 0.44f;
        float slack = 0;
        if (W > w * 0.8f) {
            W = w * 0.8f;
            H = W / 0.44f;
            slack = (h - (YB - YA) * H) / 2f;
        }
        cx = w / 2f;
        top = -YA * H + slack;

        // mirrors
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.SURFACE_TOP);
        r.set(cx - W / 2 - 0.09f * W, top + 0.25f * H, cx - W / 2 + 0.02f * W, top + 0.29f * H);
        c.drawRoundRect(r, 4 * d, 4 * d, p);
        r.set(cx + W / 2 - 0.02f * W, top + 0.25f * H, cx + W / 2 + 0.09f * W, top + 0.29f * H);
        c.drawRoundRect(r, 4 * d, 4 * d, p);
        // body
        r.set(cx - W / 2, top, cx + W / 2, top + H);
        p.setColor(Ui.SURFACE_HI);
        c.drawRoundRect(r, 0.22f * W, 0.22f * W, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * d);
        p.setColor(Ui.OUTLINE);
        c.drawRoundRect(r, 0.22f * W, 0.22f * W, p);
        // windshield and rear window
        p.setStyle(Paint.Style.FILL);
        p.setColor(Ui.SURFACE_TOP);
        trapezoid(c, 0.19f, 0.29f, 0.66f, 0.84f);
        trapezoid(c, 0.84f, 0.91f, 0.82f, 0.66f);
        // dashboard and console
        p.setColor(Color.rgb(28, 33, 41));
        r.set(cx - 0.44f * W, top + 0.29f * H, cx + 0.44f * W, top + 0.33f * H);
        c.drawRoundRect(r, 3 * d, 3 * d, p);
        r.set(cx - 0.055f * W, top + 0.36f * H, cx + 0.055f * W, top + 0.56f * H);
        c.drawRoundRect(r, 4 * d, 4 * d, p);
        // seats from above: the cushion, then the seat back (about 30 % of the seat's length), a little lighter
        for (int k = -1; k <= 1; k += 2) {
            float sx = k * SX;
            p.setColor(seat == k ? Ui.PRIMARY_CONTAINER : Ui.SURFACE_TOP);
            box(c, sx - 0.15f, 0.37f, sx + 0.15f, 0.483f, 0.05f);
            p.setColor(seat == k ? Ui.PRIMARY_CONTAINER : BACK);
            box(c, sx - 0.15f, 0.489f, sx + 0.15f, 0.54f, 0.04f);
        }
        p.setColor(Ui.SURFACE_TOP);
        box(c, -0.40f, 0.63f, 0.40f, 0.728f, 0.05f);
        p.setColor(BACK);
        box(c, -0.40f, 0.734f, 0.40f, 0.78f, 0.04f);

        // the stereo width: a dimension line across the windshield with its value above
        int col = width == 100 ? Ui.ON_SURFACE_VAR : GREEN;
        float ys = top + 0.235f * H, hs = TW * W * width / 100f, tk = 7 * d;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * d);
        p.setColor(col);
        if (hs > 0) c.drawLine(cx - hs, ys, cx + hs, ys, p);
        c.drawLine(cx - hs, ys - tk, cx - hs, ys + tk, p);
        if (hs > 0) c.drawLine(cx + hs, ys - tk, cx + hs, ys + tk, p);
        t.setTextSize(14 * d);
        t.setFakeBoldText(true);
        t.setColor(col);
        c.drawText("Width " + width + "%", cx, ys - 11 * d, t);
        t.setFakeBoldText(false);

        // LEFT and RIGHT at the sides, on the listener's row
        float rowY = top + 0.44f * H + 5 * d;
        t.setTextSize(15 * d);
        t.setColor(Ui.ON_SURFACE_VAR);
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText("LEFT", 0, rowY, t);
        t.setTextAlign(Paint.Align.RIGHT);
        c.drawText("RIGHT", w, rowY, t);
        t.setTextAlign(Paint.Align.CENTER);

        // speakers: tweeters, front doors, rear doors (left then right)
        float[][] spk = {{-TW, 0.285f, 0.035f}, {-0.49f, 0.44f, 0.06f}, {-0.49f, 0.69f, 0.05f},
                {TW, 0.285f, 0.035f}, {0.49f, 0.44f, 0.06f}, {0.49f, 0.69f, 0.05f}};
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < spk.length; i++) {
            boolean waits = waitMs > 0 && seat == (i < 3 ? -1 : 1);
            float sx = cx + spk[i][0] * W, sy = top + spk[i][1] * H;
            p.setColor(waits ? WAITS : Ui.PRIMARY);
            c.drawCircle(sx, sy, spk[i][2] * W, p);
            p.setColor(Ui.SURFACE_HI);
            c.drawCircle(sx, sy, spk[i][2] * W * 0.45f, p);
        }
        if (seat != 0) {
            // the listener's head
            p.setColor(Ui.ON_SURFACE);
            c.drawCircle(cx + seat * SX * W, top + HY * H, 0.07f * W, p);
            // how long that side's speakers wait, beside the rear door's
            if (waitMs > 0) {
                t.setTextSize(15 * d);
                t.setColor(Ui.ON_SURFACE_VAR);
                float edge = 0.55f * W + 10 * d;
                t.setTextAlign(seat < 0 ? Paint.Align.RIGHT : Paint.Align.LEFT);
                c.drawText(String.format(java.util.Locale.US, "waits %.1f ms", waitMs), cx + seat * edge, top + 0.69f * H + 5 * d, t);
                t.setTextAlign(Paint.Align.CENTER);
            }
            // where the voices come from: a marker on the dashboard, with waves toward the seats
            float vx = cx + voice / 100f * VX * W, vy = top + 0.31f * H;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2 * d);
            p.setColor(RAIL);
            c.drawLine(cx - VX * W, vy, cx + VX * W, vy, p);
            p.setStrokeWidth(2.5f * d);
            p.setColor(WAVE);
            for (int k = 0; k < 2; k++) {
                float rr = (k == 0 ? 0.10f : 0.155f) * W;
                r.set(vx - rr, vy - rr, vx + rr, vy + rr);
                c.drawArc(r, 35, 110, false, p);
            }
            p.setStyle(Paint.Style.FILL);
            p.setColor(Ui.SECONDARY);
            c.drawCircle(vx, vy, 0.05f * W, p);
        }

        // the cut-off rear fades into the card over the last 36 dp
        int fh = Math.round(36 * d);
        if (fh != fadeH) {
            fadeH = fh;
            fade.setShader(new LinearGradient(0, 0, 0, fh, Color.argb(0, Color.red(Ui.SURFACE), Color.green(Ui.SURFACE),
                    Color.blue(Ui.SURFACE)), Ui.SURFACE, Shader.TileMode.CLAMP));
        }
        c.save();
        c.translate(0, h - fh);
        c.drawRect(0, 0, w, fh, fade);
        c.restore();
    }

    private void trapezoid(Canvas c, float y0, float y1, float w0, float w1) {
        path.reset();
        path.moveTo(cx - w0 * W / 2, top + y0 * H);
        path.lineTo(cx + w0 * W / 2, top + y0 * H);
        path.lineTo(cx + w1 * W / 2, top + y1 * H);
        path.lineTo(cx - w1 * W / 2, top + y1 * H);
        path.close();
        c.drawPath(path, p);
    }

    private void box(Canvas c, float x0, float y0, float x1, float y1, float rad) {
        r.set(cx + x0 * W, top + y0 * H, cx + x1 * W, top + y1 * H);
        c.drawRoundRect(r, rad * W, rad * W, p);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            // a touch on the windshield (above the dashboard) sets the width; anywhere else, the voices
            widthDrag = W > 0 && e.getY() < top + DASH * H;
            downX = e.getX();
            downY = e.getY();
            downWidth = width;
            downVoice = voice;
            moved = false;
        }
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE || a == MotionEvent.ACTION_UP) {
            if (W <= 0) return true;
            boolean done = a == MotionEvent.ACTION_UP;
            if (widthDrag) {
                // relative to where the finger went down, so a tap changes nothing: moving away from the
                // centre line widens, toward it narrows (grabbing an end of the line moves that end)
                float span = downWidth / 100f * TW * W + Math.abs(e.getX() - cx) - Math.abs(downX - cx);
                int v = Math.round(span / (TW * W) * 100f / EqSettings.WIDTH_STEP) * EqSettings.WIDTH_STEP;
                v = Math.max(EqSettings.WIDTH_MIN, Math.min(EqSettings.WIDTH_MAX, v));
                if (v != width || done) {
                    width = v;
                    invalidate();
                    if (listener != null) listener.onStereoWidth(v, done);
                }
                return true;
            }
            // the voices move as far as the finger does (from a first few dp, so a tap moves nothing)
            float dx = e.getX() - downX;
            if (!moved && Math.abs(dx) > 8 * d()) moved = true;
            if (moved) {
                int v = Math.max(-100, Math.min(100, Math.round(downVoice + dx / (VX * W) * 100f)));
                if (seat != 0 && listener != null) listener.onVoice(v, done);
            } else if (done && Math.abs(e.getY() - downY) < 8 * d()) {
                int k = seatAt(downX, downY);
                if (k != 0 && listener != null) listener.onSeat(k);
            }
        }
        // (the touch was taken away in the middle of a drag: what it did is kept, and saved)
        if (a == MotionEvent.ACTION_CANCEL && listener != null) {
            if (widthDrag) listener.onStereoWidth(width, true);
            else if (moved && seat != 0) listener.onVoice(voice, true);
        }
        return true;
    }

    /** The front seat at a point of the view: -1 the left, 1 the right, 0 none. */
    private int seatAt(float x, float y) {
        if (y < top + 0.35f * H || y > top + 0.57f * H) return 0;
        for (int k = -1; k <= 1; k += 2)
            if (Math.abs(x - (cx + k * SX * W)) <= 0.18f * W) return k;
        return 0;
    }
}
