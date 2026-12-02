package com.eqengine.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A horizontal row whose texts all get smaller alike when they would not fit next to each other
 * (chips, buttons, a page header; 0.8.4). In English a row is what it always was.
 */
class FitRow extends LinearLayout {
    private static final float[] SCALES = {1f, 0.96f, 0.92f, 0.88f, 0.84f, 0.8f, 0.76f, FitText.FLOOR};

    FitRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
    }

    @Override
    protected void onMeasure(int w, int h) {
        int room = MeasureSpec.getSize(w);
        // (a layout also tries widths out, no limit or next to none: the texts are scaled for real ones only)
        if (L.longer() && MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED && room > Ui.dp(getContext(), 90)) {
            float s = FitText.FLOOR;
            for (float k : SCALES)
                if (need(this, k) <= room) {
                    s = k;
                    break;
                }
            scale(this, s);
        }
        super.onMeasure(w, h);
    }

    private static void scale(ViewGroup g, float s) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof FitText) ((FitText) v).scaleInRow(s);
            else if (v instanceof ViewGroup && !(v instanceof FitRow)) scale((ViewGroup) v, s); // (a row inside sees to itself)
        }
    }

    /** The narrowest v can be at scale s without cutting a one-line text (one that wraps needs its longest word). */
    private static float need(View v, float s) {
        if (v instanceof TextView) return width((TextView) v, s);
        if (v instanceof LinearLayout) {
            LinearLayout l = (LinearLayout) v;
            boolean across = l.getOrientation() == HORIZONTAL;
            float inner = 0;
            for (int i = 0; i < l.getChildCount(); i++) {
                View k = l.getChildAt(i);
                if (k.getVisibility() == GONE) continue;
                ViewGroup.LayoutParams p = k.getLayoutParams();
                float n = p != null && p.width > 0 ? p.width : need(k, k instanceof FitRow ? FitText.FLOOR : s);
                if (p instanceof MarginLayoutParams) n += ((MarginLayoutParams) p).leftMargin + ((MarginLayoutParams) p).rightMargin;
                inner = across ? inner + n : Math.max(inner, n);
            }
            return inner + l.getPaddingLeft() + l.getPaddingRight();
        }
        return 0;
    }

    private static float width(TextView t, float s) {
        FitText f = t instanceof FitText ? (FitText) t : null;
        if (t.getMaxLines() == 1) {
            if (f == null) return t.getPaint().measureText(t.getText().toString()) + t.getCompoundPaddingLeft() + t.getCompoundPaddingRight();
            // one that is cut with dots (a page's description) may be: it is not what the row gets smaller for
            return f.getEllipsize() != null ? 0 : f.natural(s);
        }
        float longest = 0;
        for (String word : t.getText().toString().split("[ \n]")) longest = Math.max(longest, t.getPaint().measureText(word));
        return longest + t.getCompoundPaddingLeft() + t.getCompoundPaddingRight();
    }
}
