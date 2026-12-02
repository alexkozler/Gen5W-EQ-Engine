package com.eqengine.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.MotionEvent;
import android.view.View;

/**
 * The Loudness page's graph: the bass and treble lift over the car's volume (0..45),
 * all of it up to the low volume, nothing from the normal one, a half cosine between (as the
 * engine works it out). The two points can be dragged sideways (whole volume steps, at least two
 * apart); the part shaded in the live view's loudness color is where the lift acts (grey while
 * loudness is off), and a dashed line marks the volume now.
 */
final class LoudGraph extends View {
    interface Listener {
        /** The low or the normal volume was dragged (done = the finger is up). */
        void onLoudRange(int low, int normal, boolean done);
    }

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final DashPathEffect dash;
    private Listener listener;
    private boolean on = true;
    private int bass = 350, treble = 150, low = 3, normal = 12, vol = -1;
    private int drag = 0; // 1 the low volume, 2 the normal one
    private float downX;
    private int downLow, downNormal;
    private boolean moved;
    private final String sVolume, sTreble, sBass;
    /** The two points' labels, for low and normal as they are now. */
    private String lowText, normalText;
    private float noteSize, legendSize;

    LoudGraph(Context c) {
        super(c);
        sVolume = L.s(R.string.lgraph_volume);
        sTreble = L.s(R.string.lgraph_treble);
        sBass = L.s(R.string.lgraph_bass);
        pointTexts();
        float d = c.getResources().getDisplayMetrics().density;
        dash = new DashPathEffect(new float[] {6 * d, 4 * d}, 0);
    }

    void setListener(Listener l) {
        listener = l;
    }

    private void pointTexts() {
        lowText = L.s(R.string.lgraph_low, String.valueOf(low));
        normalText = L.s(R.string.lgraph_normal, String.valueOf(normal));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        float d = d(), gw = px1() - px0();
        t.setFakeBoldText(true); // (all of these are drawn so)
        String max = String.valueOf(Loudness.VOL_MAX);
        // (the low point's label is centred on it, 44 dp from the view's left end at volume 0)
        noteSize = Math.min(Ui.fitSize(t, sVolume, 14 * d, gw * 0.5f), Math.min(Ui.fitSize(t, L.s(R.string.lgraph_low, max), 14 * d,
                2 * px0() - 4 * d), Ui.fitSize(t, L.s(R.string.lgraph_normal, max), 14 * d, gw * 0.4f)));
        legendSize = Math.min(Ui.fitSize(t, sTreble, 15 * d, gw * 0.25f), Ui.fitSize(t, sBass, 15 * d, gw * 0.25f));
        t.setFakeBoldText(false);
    }

    void setValues(boolean on, int bassCdb, int trebleCdb, int low, int normal, int vol) {
        if (drag != 0) {
            low = this.low;
            normal = this.normal;
        }
        if (on == this.on && bassCdb == bass && trebleCdb == treble && low == this.low && normal == this.normal && vol == this.vol) return;
        this.on = on;
        bass = bassCdb;
        treble = trebleCdb;
        this.low = low;
        this.normal = normal;
        this.vol = vol;
        pointTexts();
        invalidate();
    }

    private float d() {
        return getResources().getDisplayMetrics().density;
    }

    private float px0() {
        return 44 * d();
    }

    private float px1() {
        return getWidth() - 10 * d();
    }

    private float py0() {
        return 22 * d();
    }

    private float py1() {
        return getHeight() - 26 * d();
    }

    private int dbMax() {
        return Math.max(bass, treble) > 1200 ? 15 : 12;
    }

    private float x(double v) {
        return px0() + (px1() - px0()) * (float) (v / Loudness.VOL_MAX);
    }

    private float y(double cdb) {
        return py1() - (py1() - py0()) * (float) (cdb / 100.0 / dbMax());
    }

    @Override
    protected void onDraw(Canvas c) {
        float d = d();
        float x0 = px0(), x1 = px1(), y0 = py0(), y1 = py1();
        t.setTextSize(14 * d);
        // the range where it acts, while loudness is off (the tint of the live view's strip when on, below)
        p.setStyle(Paint.Style.FILL);
        if (!on) {
            p.setColor(0xff1c222a);
            c.drawRect(x0, y0, x(normal), y1, p);
        }
        // grid and scales
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1, d));
        t.setColor(Ui.ON_SURFACE_VAR);
        t.setTextAlign(Paint.Align.RIGHT);
        for (int db = 0; db <= dbMax(); db += 3) {
            float yy = y(db * 100);
            p.setColor(db == 0 ? Ui.OUTLINE : 0xff242a33);
            c.drawLine(x0, yy, x1, yy, p);
            c.drawText(db == 0 ? "0" : "+" + db, x0 - 8 * d, yy + 5 * d, t);
        }
        c.drawText("dB", x0 - 8 * d, y0 - 8 * d, t);
        t.setTextAlign(Paint.Align.CENTER);
        for (int v = 0; v <= Loudness.VOL_MAX; v += 5) {
            if (v % 10 != 0 && v != Loudness.VOL_MAX) continue;
            float xx = x(v);
            p.setColor(0xff242a33);
            c.drawLine(xx, y0, xx, y1, p);
            c.drawText(String.valueOf(v), xx, y1 + 20 * d, t);
        }
        // (the tint over the grid, so its lines show through)
        if (on) {
            p.setStyle(Paint.Style.FILL);
            p.setColor((LiveLayer.LOUD_COLOR & 0x00ffffff) | 0x38000000);
            c.drawRect(x0, y0, x(normal), y1, p);
            p.setStyle(Paint.Style.STROKE);
        }
        // the volume axis's name inside the graph, above its right end (not a label of the steppers below)
        t.setTextAlign(Paint.Align.RIGHT);
        t.setFakeBoldText(true);
        t.setTextSize(noteSize);
        // (one line higher where the normal volume's own label reaches it)
        boolean meet = x(normal) + 25 * d + t.measureText(normalText) > x1 - 6 * d - t.measureText(sVolume);
        c.drawText(sVolume, x1 - 6 * d, y1 - (meet ? 36 : 8) * d, t);
        // the two lift curves
        int cb = on ? Ui.CURVE : 0xff6e5a3c, ct = on ? Ui.PRIMARY : 0xff3c5a6e;
        p.setStrokeWidth(2.5f * d);
        drawCurve(c, bass, cb);
        drawCurve(c, treble, ct);
        // legend
        t.setTextSize(legendSize);
        float lx = x1 - 6 * d;
        t.setColor(ct);
        c.drawText(sTreble, lx, y0 + 18 * d, t);
        lx -= t.measureText(sTreble) + 16 * d;
        t.setColor(cb);
        c.drawText(sBass, lx, y0 + 18 * d, t);
        // the volume now
        if (vol >= 0) {
            float xv = x(Math.min(vol, Loudness.VOL_MAX));
            p.setColor(Ui.ON_SURFACE_VAR);
            p.setStrokeWidth(2 * d);
            p.setPathEffect(dash);
            // (a path: Android 4.4's hardware drawing ignores the dashes of a line)
            path.reset();
            path.moveTo(xv, y0);
            path.lineTo(xv, y1);
            c.drawPath(path, p);
            p.setPathEffect(null);
            p.setStyle(Paint.Style.FILL);
            double a = Loudness.amount(Math.min(vol, Loudness.VOL_MAX), low, normal);
            p.setColor(cb);
            c.drawCircle(xv, y(bass * a), 6 * d, p);
            p.setColor(ct);
            c.drawCircle(xv, y(treble * a), 6 * d, p);
        }
        // the points to drag: the low volume (on the bass line) and the normal one
        t.setTextSize(noteSize);
        t.setColor(Ui.ON_SURFACE);
        dot(c, x(low), y(bass), drag == 1, lowText, true);
        dot(c, x(normal), y(0), drag == 2, normalText, false);
        t.setFakeBoldText(false);
    }

    private void drawCurve(Canvas c, int cdb, int color) {
        p.setStyle(Paint.Style.STROKE);
        p.setColor(color);
        path.reset();
        for (int k = 0; k <= 450; k++) {
            double v = k / 10.0;
            float xx = x(v), yy = y(cdb * Loudness.amount(v, low, normal));
            if (k == 0) path.moveTo(xx, yy);
            else path.lineTo(xx, yy);
        }
        c.drawPath(path, p);
    }

    private void dot(Canvas c, float xx, float yy, boolean held, String label, boolean above) {
        float d = d(), r = (held ? 12 : 9) * d;
        p.setStyle(Paint.Style.FILL);
        p.setColor(held ? Ui.PRIMARY_CONTAINER : Ui.SURFACE_TOP);
        c.drawCircle(xx, yy, r, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        p.setColor(Ui.ON_SURFACE);
        c.drawCircle(xx, yy, r, p);
        if (above) {
            t.setTextAlign(Paint.Align.CENTER);
            c.drawText(label, xx, yy - r - 8 * d, t);
        } else if (xx + r + 8 * d + t.measureText(label) > getWidth()) {
            // no room to the right of it (a normal volume near the end of the scale)
            t.setTextAlign(Paint.Align.RIGHT);
            c.drawText(label, getWidth() - 2 * d, yy - r - 8 * d, t);
        } else {
            t.setTextAlign(Paint.Align.LEFT);
            c.drawText(label, xx + r + 8 * d, yy - r - 8 * d, t);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float d = d();
        switch (e.getActionMasked()) {
        case MotionEvent.ACTION_DOWN: {
            float ex = e.getX(), ey = e.getY();
            double df = Math.hypot(ex - x(low), ey - y(bass)), dn = Math.hypot(ex - x(normal), ey - y(0));
            float reach = 36 * d;
            drag = df <= reach && df <= dn ? 1 : dn <= reach ? 2 : 0;
            if (drag == 0) return false;
            downX = ex;
            downLow = low;
            downNormal = normal;
            moved = false;
            getParent().requestDisallowInterceptTouchEvent(true);
            invalidate();
            return true;
        }
        case MotionEvent.ACTION_MOVE: {
            if (drag == 0) return false;
            int dv = Math.round((e.getX() - downX) / (px1() - px0()) * Loudness.VOL_MAX);
            int f = low, n = normal;
            if (drag == 1) f = Math.max(0, Math.min(downLow + dv, normal - Loudness.MIN_SPAN));
            else n = Math.min(Loudness.VOL_MAX, Math.max(downNormal + dv, low + Loudness.MIN_SPAN));
            if (f != low || n != normal) {
                low = f;
                normal = n;
                pointTexts();
                moved = true;
                invalidate();
                if (listener != null) listener.onLoudRange(low, normal, false);
            }
            return true;
        }
        case MotionEvent.ACTION_UP:
        case MotionEvent.ACTION_CANCEL: {
            if (drag == 0) return false;
            drag = 0;
            invalidate();
            if (moved && listener != null) listener.onLoudRange(low, normal, true);
            return true;
        }
        default:
            return drag != 0;
        }
    }
}
