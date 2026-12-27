package com.eqengine.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A horizontal row whose texts, and the space in its chips and buttons, all get smaller alike when they
 * would not fit next to each other (chips, buttons, a page header; 0.8.4). A row with room for them is as it is made.
 * 0.9.0: before the texts get much smaller, a label and its value (pair) go under each other.
 */
class FitRow extends LinearLayout {
    /** What is tried, in this order: the space in the chips and buttons, and the texts' size. */
    private static final float[] SPACES = {1f, 0.9f, 0.8f, 0.7f, 0.6f, 0.6f, 0.6f, 0.6f, 0.6f, 0.6f, 0.6f};
    private static final float[] SCALES = {1f, 1f, 1f, 0.98f, 0.96f, 0.92f, 0.88f, 0.84f, 0.8f, 0.76f, FitText.FLOOR};

    /** The last step with a pair side by side. */
    private static final int BESIDE = 2;

    private final java.util.ArrayList<LinearLayout> pairs = new java.util.ArrayList<LinearLayout>();
    /** The pairs' values are under their labels (while a row is being measured: what is tried). */
    private boolean under;

    FitRow(Context c) {
        super(c);
        setOrientation(HORIZONTAL);
    }

    /** Adds a label and its value, side by side where there is room for that, else the value under the label. */
    void addPair(TextView label, TextView value, LayoutParams lp) {
        LinearLayout p = new LinearLayout(getContext());
        p.setGravity(android.view.Gravity.CENTER_VERTICAL);
        p.addView(label);
        p.addView(value);
        pairs.add(p);
        addView(p, lp);
    }

    /** The first step at which everything fits, up to the last one tried. */
    private int step(int room, int last) {
        int i = 0;
        while (i < last && need(this, SCALES[i], SPACES[i]) > room) i++;
        return i;
    }

    @Override
    protected void onMeasure(int w, int h) {
        int room = MeasureSpec.getSize(w);
        // (a layout also tries widths out, no limit or next to none: the texts are scaled for real ones only)
        if (MeasureSpec.getMode(w) != MeasureSpec.UNSPECIFIED && room > Ui.dp(getContext(), 90)) {
            under = false;
            int i = step(room, pairs.isEmpty() ? SCALES.length - 1 : BESIDE + 1);
            if (!pairs.isEmpty() && i > BESIDE) {
                under = true;
                i = step(room, SCALES.length - 1);
            }
            // (only once it is known: turning them over and back would ask for a new layout every time)
            int way = under ? VERTICAL : HORIZONTAL;
            for (LinearLayout p : pairs) if (p.getOrientation() != way) p.setOrientation(way);
            scale(this, SCALES[i], SPACES[i]);
        }
        super.onMeasure(w, h);
    }

    private static void scale(ViewGroup g, float s, float sp) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View v = g.getChildAt(i);
            if (v instanceof FitText) ((FitText) v).scaleInRow(s, sp);
            else if (v instanceof ViewGroup) scale((ViewGroup) v, s, sp);
        }
    }

    /** The narrowest v can be with its texts at s and the space beside them at sp, cutting no one-line text (one that wraps needs its longest word). */
    private float need(View v, float s, float sp) {
        if (v instanceof FitText) return width((FitText) v, s, sp);
        if (v instanceof LinearLayout) {
            LinearLayout l = (LinearLayout) v;
            boolean across = pairs.contains(l) ? !under : l.getOrientation() == HORIZONTAL;
            float inner = 0, most = 0, weights = 0; // (across: children that share the room by weight each get their part of it)
            for (int i = 0; i < l.getChildCount(); i++) {
                View k = l.getChildAt(i);
                if (k.getVisibility() == GONE) continue;
                ViewGroup.LayoutParams p = k.getLayoutParams();
                float n = p != null && p.width > 0 ? p.width : need(k, s, sp);
                if (p instanceof MarginLayoutParams) n += ((MarginLayoutParams) p).leftMargin + ((MarginLayoutParams) p).rightMargin;
                float w = p instanceof LayoutParams && p.width == 0 ? ((LayoutParams) p).weight : 0;
                if (across && w > 0) {
                    most = Math.max(most, n / w);
                    weights += w;
                } else {
                    inner = across ? inner + n : Math.max(inner, n);
                }
            }
            return inner + most * weights + l.getPaddingLeft() + l.getPaddingRight();
        }
        return 0;
    }

    private static float width(FitText t, float s, float sp) {
        if (t.getMaxLines() != 1) return t.longestWord(s, sp);
        // one that is cut with dots (a page's description) may be: it is not what the row gets smaller for
        return t.getEllipsize() != null ? 0 : t.natural(s, sp);
    }
}
