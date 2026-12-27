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
 * fades out at the bottom. An arrow along the dashboard shows which way the sound is moved and how far
 * (0.8.4); the speakers that wait for the others are dimmed, with how long beside them; a front seat the
 * sound is about centered for is lit, with a listener in it. The stereo width is a dimension line across
 * the windshield, from tweeter to tweeter at 100 % (grey: off, as recorded), green when changed. A
 * sideways drag moves the sound (as far as the finger moves), a tap on a front seat centers it for that
 * seat; a drag that starts on the windshield (above the dashboard) sets the width instead.
 */
final class CarView extends View {
    interface Listener {
        /** A front seat was tapped: -1 the left one, 1 the right one. */
        void onSeat(int seat);

        /** The sound was dragged: -100 the left .. 0 as recorded .. 100 the right. */
        void onMove(int v, boolean done);

        void onStereoWidth(int pct, boolean done);
    }

    /** The part of the car's length shown (fractions of the car's length): from the hood to past the rear bench. */
    private static final float YA = 0.14f, YB = 0.82f;
    /** The listener's head, over the front of the seat back, and the front seats' distance from the centre line. */
    private static final float HY = 0.47f, SX = 0.22f;
    /** The dashboard's top edge, and how far the arrow reaches from the centre line along it. */
    private static final float DASH = 0.29f, VX = 0.40f;
    /** A speaker that waits. */
    private static final int WAITS = Color.rgb(70, 80, 94);
    /** The tweeters' distance from the centre line, as a fraction of the car's width: the width line's ends at 100 %. */
    private static final float TW = 0.41f;
    private static final int BACK = Color.rgb(56, 65, 78);
    private static final int GREEN = Color.rgb(108, 214, 140);
    /** The arrow's line along the dashboard while the sound is moved. */
    private static final int RAIL = Color.rgb(92, 72, 40);

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fade = new Paint();
    private final RectF r = new RectF();
    private final Path path = new Path();
    private Listener listener;
    private int seat, move, width = 100;
    private float waitMs;
    private boolean widthDrag, moved;
    private float downX, downY;
    private int downWidth, downMove;
    // geometry of the last draw
    private float cx, top, W, H;
    private int fadeH = -1;
    // the texts in the shown language (made when what they say changes), and the size each is drawn at
    private final String sLeft, sRight;
    private String widthText, waitText = "";
    private float widthSize, sideSize, waitSize, waitRoom;
    private boolean waitTwo;
    private final String[] waitLines = {"", ""};

    CarView(Context c) {
        super(c);
        t.setTextAlign(Paint.Align.CENTER);
        sLeft = L.s(R.string.car_left);
        sRight = L.s(R.string.car_right);
        widthNow(width);
    }

    private void widthNow(int pct) {
        width = pct;
        widthText = L.s(R.string.car_width, String.valueOf(pct));
    }

    void setListener(Listener l) {
        listener = l;
    }

    /** seat: the front seat the sound is centered for (-1 left, 0 none, 1 right); move -100 left .. 100 right; waitMs = how long the other side's speakers wait */
    void setMove(int seat, int move, float waitMs) {
        if (seat == this.seat && move == this.move && waitMs == this.waitMs) return;
        this.seat = seat;
        this.move = move;
        this.waitMs = waitMs;
        if (waitMs > 0) waitText = L.s(R.string.car_waits, String.format(java.util.Locale.US, "%.1f", waitMs));
        invalidate();
    }

    /** The stereo width, percent (100 = as recorded). */
    void setWidth(int pct) {
        if (width == pct) return;
        widthNow(pct);
        invalidate();
    }

    private float d() {
        return getResources().getDisplayMetrics().density;
    }

    /** Where the car is in a view of that size. */
    private void place(float w, float h) {
        // (a narrow view: as small as the widest width line needs, and a little more of the rear shows)
        W = Math.min(h / (YB - YA) * 0.44f, w * 0.96f / (2 * TW * EqSettings.WIDTH_MAX / 100f));
        H = W / 0.44f;
        cx = w / 2f;
        top = -YA * H;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        place(w, h);
        float d = d();
        t.setFakeBoldText(true);
        widthSize = Ui.fitSize(t, L.s(R.string.car_width, String.valueOf(EqSettings.WIDTH_MAX)), 14 * d, 0.9f * W);
        t.setFakeBoldText(false);
        // beside the car: from the view's edge to the doors' speakers
        float side = w / 2f - 0.55f * W;
        sideSize = Math.min(Ui.fitSize(t, sLeft, 15 * d, side - 6 * d), Ui.fitSize(t, sRight, 15 * d, side - 6 * d));
        waitRoom = side - 10 * d;
        String s = L.s(R.string.car_waits, "2.6");
        waitSize = Ui.fitSize(t, s, 15 * d, waitRoom);
        // (too narrow for it on one line: on two, 0.9.0)
        waitTwo = waitSize < 13 * d;
        if (waitTwo) waitSize = twoLines(s, 15 * d);
    }

    /** The text broken at the space that makes its longer line shortest (into waitLines), and the size at which that fits. */
    private float twoLines(String s, float size) {
        t.setTextSize(size);
        float best = Float.MAX_VALUE;
        waitLines[0] = s;
        waitLines[1] = "";
        for (int i = s.indexOf(' '); i > 0; i = s.indexOf(' ', i + 1)) {
            String a = s.substring(0, i), b = s.substring(i + 1);
            float w = Math.max(t.measureText(a), t.measureText(b));
            if (w < best) {
                best = w;
                waitLines[0] = a;
                waitLines[1] = b;
            }
        }
        return Math.min(Ui.fitSize(t, waitLines[0], size, waitRoom), Ui.fitSize(t, waitLines[1], size, waitRoom));
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = d();
        float w = getWidth(), h = getHeight();
        place(w, h);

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
        t.setTextSize(widthSize);
        t.setFakeBoldText(true);
        t.setColor(col);
        c.drawText(widthText, cx, ys - 11 * d, t);
        t.setFakeBoldText(false);

        // LEFT and RIGHT at the sides, on the listener's row
        float rowY = top + 0.44f * H + 5 * d;
        t.setTextSize(sideSize);
        t.setColor(Ui.ON_SURFACE_VAR);
        t.setTextAlign(Paint.Align.LEFT);
        c.drawText(sLeft, 0, rowY, t);
        t.setTextAlign(Paint.Align.RIGHT);
        c.drawText(sRight, w, rowY, t);
        t.setTextAlign(Paint.Align.CENTER);

        // speakers: tweeters, front doors, rear doors (left then right)
        float[][] spk = {{-TW, 0.285f, 0.035f}, {-0.49f, 0.44f, 0.06f}, {-0.49f, 0.69f, 0.05f},
                {TW, 0.285f, 0.035f}, {0.49f, 0.44f, 0.06f}, {0.49f, 0.69f, 0.05f}};
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < spk.length; i++) {
            boolean waits = waitMs > 0 && (i < 3) == (move > 0);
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
        }
        // how long the speakers on the other side wait, beside the rear door's
        if (waitMs > 0) {
            int k = move > 0 ? -1 : 1;
            t.setTextSize(waitSize);
            t.setColor(Ui.ON_SURFACE_VAR);
            t.setTextAlign(k < 0 ? Paint.Align.RIGHT : Paint.Align.LEFT);
            float wx = cx + k * (0.55f * W + 10 * d), wy = top + 0.69f * H + 5 * d;
            if (waitTwo) {
                twoLines(waitText, waitSize);
                t.setTextSize(waitSize);
                c.drawText(waitLines[0], wx, wy - 0.6f * waitSize, t);
                c.drawText(waitLines[1], wx, wy + 0.6f * waitSize, t);
            } else {
                c.drawText(waitText, wx, wy, t);
            }
            t.setTextAlign(Paint.Align.CENTER);
        }
        // which way the sound is moved, and how far: an arrow along the dashboard from the middle
        float my = top + 0.31f * H;
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2 * d);
        p.setColor(move != 0 ? RAIL : Ui.OUTLINE);
        c.drawLine(cx - VX * W, my, cx + VX * W, my, p);
        if (move != 0) {
            float k = move > 0 ? 1 : -1, tip = cx + move / 100f * VX * W + k * 3 * d, back = tip - k * 11 * d;
            p.setColor(Ui.SECONDARY);
            p.setStrokeWidth(4 * d);
            // (a short move is the head alone)
            if ((back - cx) * k > 0) c.drawLine(cx, my, back, my, p);
            p.setStyle(Paint.Style.FILL);
            path.reset();
            path.moveTo(tip, my);
            path.lineTo(back, my - 7.5f * d);
            path.lineTo(back, my + 7.5f * d);
            path.close();
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        p.setColor(move != 0 ? Ui.SECONDARY : Ui.ON_SURFACE_VAR);
        c.drawCircle(cx, my, 4 * d, p);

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
            // a touch on the windshield (above the dashboard) sets the width; anywhere else, the sound
            widthDrag = W > 0 && e.getY() < top + DASH * H;
            downX = e.getX();
            downY = e.getY();
            downWidth = width;
            downMove = move;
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
                    widthNow(v);
                    invalidate();
                    if (listener != null) listener.onStereoWidth(v, done);
                }
                return true;
            }
            // the sound moves as far as the finger does (from a first few dp, so a tap moves nothing)
            float dx = e.getX() - downX;
            if (!moved && Math.abs(dx) > 8 * d()) moved = true;
            if (moved) {
                int v = Math.max(-100, Math.min(100, Math.round(downMove + dx / (VX * W) * 100f)));
                if (listener != null) listener.onMove(v, done);
            } else if (done && Math.abs(e.getY() - downY) < 8 * d()) {
                int k = seatAt(downX, downY);
                if (k != 0 && listener != null) listener.onSeat(k);
            }
        }
        // (the touch was taken away in the middle of a drag: what it did is kept, and saved)
        if (a == MotionEvent.ACTION_CANCEL && listener != null) {
            if (widthDrag) listener.onStereoWidth(width, true);
            else if (moved) listener.onMove(move, true);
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
