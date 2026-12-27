package com.eqengine.app;

import android.content.Context;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.TypedValue;
import android.widget.TextView;

/**
 * A text that gets smaller, down to FLOOR of its size, when it has only one line and that line is
 * too narrow for it (0.8.4: another language is longer than the English; 0.9.0: in every language, for a
 * narrower screen).
 */
class FitText extends TextView {
    static final float FLOOR = 0.72f;
    /** Size changes in a row: enough to settle, and an end should a layout never do. */
    private static final int TRIES = 12;
    private static final long REST_MS = 700;

    private float base, rowScale = 1f, own = 1f;
    private boolean setting, padding;
    /** the space left and right as set, and how much of it the row leaves (FitRow) */
    private int padL, padR;
    private float space = 1f;
    /** (a chip) it may turn bold: its row makes room for that, so that choosing it changes no size */
    boolean mayBeBold;
    /** (a sign on a button, - or +) its row does not make it smaller */
    boolean keepsSize;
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
        if (getMaxLines() == 1) requestLayout();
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

    @Override
    public void setPadding(int l, int t, int r, int b) {
        if (!padding) {
            padL = l;
            padR = r;
        }
        super.setPadding(padding ? l : Math.round(l * space), t, padding ? r : Math.round(r * space), b);
    }

    /** A row that is too narrow for its texts makes the space beside them and the texts smaller, all alike (FitRow). */
    void scaleInRow(float s, float sp) {
        if (keepsSize) return;
        if (sp != space) {
            space = sp;
            padding = true;
            setPadding(Math.round(padL * sp), getPaddingTop(), Math.round(padR * sp), getPaddingBottom());
            padding = false;
        }
        if (s == rowScale) return;
        rowScale = s;
        apply();
    }

    private Paint ruler;

    /** The text's width at s times its size (measured: this Android's letters are whole pixels wide). */
    private float widthAt(CharSequence t, float s) {
        if (ruler == null) ruler = new Paint();
        ruler.set(getPaint());
        if (mayBeBold) ruler.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        ruler.setTextSize(base * Math.max(FLOOR, s));
        return ruler.measureText(t, 0, t.length());
    }

    /** The width the text needs on one line when its row scales it by s and the space beside it by sp. */
    float natural(float s, float sp) {
        return widthAt(getText(), s) + beside(sp);
    }

    /** The narrowest a text of several lines may be, its longest word, when its row scales it by s and the space beside it by sp. */
    float longestWord(float s, float sp) {
        float w = 0;
        for (String word : getText().toString().split("[ \n]")) w = Math.max(w, widthAt(word, s));
        return w + beside(sp);
    }

    /** The space beside the text (with a drawing there) when its row scales it by sp. */
    float beside(float sp) {
        return getCompoundPaddingLeft() - getPaddingLeft() + getCompoundPaddingRight() - getPaddingRight() + (padL + padR) * sp;
    }

    @Override
    protected void onMeasure(int w, int h) {
        // (measured without a limit, for a baseline, it stays as it is: the size it settles at comes with the limit)
        if (getMaxLines() == 1 && MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED) {
            float room = MeasureSpec.getSize(w) - getCompoundPaddingLeft() - getCompoundPaddingRight();
            if (room < base) { // (a layout that only tries a width out)
                super.onMeasure(w, h);
                return;
            }
            own = 1f;
            while (rowScale * own > FLOOR && widthAt(getText(), rowScale * own) > room) own -= 0.02f;
            apply();
        }
        super.onMeasure(w, h);
    }
}
