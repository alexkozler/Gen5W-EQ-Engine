package com.eqengine.app;

import android.content.Context;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.TypedValue;
import android.widget.TextView;

/**
 * A text that gets smaller, down to FLOOR of its size, when it has only one line and that line is
 * too narrow for it (0.8.4). The layouts were made for English, and other languages are longer; in
 * English every text keeps its size.
 */
class FitText extends TextView {
    static final float FLOOR = 0.72f;
    /** Size changes in a row: enough to settle, and an end should a layout never do. */
    private static final int TRIES = 12;
    private static final long REST_MS = 700;

    private float base, rowScale = 1f, own = 1f;
    private boolean setting;
    private int tries;
    private long changedAt;

    FitText(Context c) {
        super(c);
        base = getTextSize();
    }

    @Override
    public void setTextSize(int unit, float size) {
        super.setTextSize(unit, size);
        if (!setting) {
            base = getTextSize();
            own = 1f;
            apply();
        }
    }

    @Override
    protected void onTextChanged(CharSequence t, int start, int before, int after) {
        super.onTextChanged(t, start, before, after);
        tries = 0;
        // (a one-line text as wide as its row is not measured again for another text by itself)
        if (L.longer() && getMaxLines() == 1) requestLayout();
    }

    private void apply() {
        float px = base * Math.max(FLOOR, rowScale * own);
        if (Math.abs(px - getTextSize()) < 0.05f) return;
        long now = SystemClock.uptimeMillis();
        if (now - changedAt > REST_MS) tries = 0;
        if (tries >= TRIES) return;
        tries++;
        changedAt = now;
        setting = true;
        super.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        setting = false;
    }

    /** A row that is too narrow for its texts makes them all smaller alike (FitRow). */
    void scaleInRow(float s) {
        if (s == rowScale) return;
        rowScale = s;
        apply();
    }

    private Paint ruler;

    /** The text's width at s times its size (measured: this Android's letters are whole pixels wide). */
    private float widthAt(float s) {
        if (ruler == null) ruler = new Paint();
        ruler.set(getPaint());
        ruler.setTextSize(base * Math.max(FLOOR, s));
        CharSequence t = getText();
        return ruler.measureText(t, 0, t.length());
    }

    /** The width the text needs on one line when its row scales it by s. */
    float natural(float s) {
        return widthAt(s) + getCompoundPaddingLeft() + getCompoundPaddingRight();
    }

    @Override
    protected void onMeasure(int w, int h) {
        // (measured without a limit, for a baseline, it stays as it is: the size it settles at comes with the limit)
        if (L.longer() && getMaxLines() == 1 && MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) {
            float room = MeasureSpec.getSize(w) - getCompoundPaddingLeft() - getCompoundPaddingRight();
            if (room < base) { // (a layout that only tries a width out)
                super.onMeasure(w, h);
                return;
            }
            own = 1f;
            while (rowScale * own > FLOOR && widthAt(rowScale * own) > room) own -= 0.02f;
            apply();
        }
        super.onMeasure(w, h);
    }
}
