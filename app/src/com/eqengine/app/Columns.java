package com.eqengine.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/**
 * Cards side by side, on any width of screen (0.9.0). Each gets its share of the room, but not less than it
 * needs: the others then give up some of theirs. On a page that scrolls, the last cards go under each other
 * when there is not room for all of them in a row.
 */
final class Columns extends ViewGroup {
    private final int gap;
    private final boolean stacks;
    private float[] share = new float[0];
    private int[] min = new int[0], fixed = new int[0];
    private int cols;

    /** gap: between two cards (px). stacks: cards that do not fit beside the others go under them (a page that scrolls). */
    Columns(Context c, int gap, boolean stacks) {
        super(c);
        this.gap = gap;
        this.stacks = stacks;
    }

    /** A card with a share of the room (as a LinearLayout's weight), at least minPx wide. */
    void add(View card, float share, int minPx) {
        add(card, share, minPx, 0);
    }

    /** A card widthPx wide, down to minPx where another needs the room. */
    void addFixed(View card, int widthPx, int minPx) {
        add(card, 0, minPx, widthPx);
    }

    private void add(View card, float s, int m, int f) {
        int n = share.length;
        share = java.util.Arrays.copyOf(share, n + 1);
        min = java.util.Arrays.copyOf(min, n + 1);
        fixed = java.util.Arrays.copyOf(fixed, n + 1);
        share[n] = s;
        min[n] = m;
        fixed[n] = f;
        addView(card, new LayoutParams(LayoutParams.MATCH_PARENT, stacks ? LayoutParams.WRAP_CONTENT : LayoutParams.MATCH_PARENT));
    }

    /** The column card i is in: its own, or the last one. */
    private int col(int i) {
        return Math.min(i, cols - 1);
    }

    /** The narrowest column k may be, with the cards it holds. */
    private int least(int k) {
        int m = 0;
        for (int i = 0; i < min.length; i++) if (col(i) == k) m = Math.max(m, min[i]);
        return m;
    }

    private int allLeast() {
        int sum = 0;
        for (int k = 0; k < cols; k++) sum += least(k);
        return sum;
    }

    /** The columns' widths in room px (without the gaps); sets cols. */
    private int[] widths(int width) {
        cols = share.length;
        while (stacks && cols > 1 && allLeast() + (cols - 1) * gap > width) cols--;
        int room = width - (cols - 1) * gap, left = room;
        int[] w = new int[cols];
        float sum = 0;
        for (int k = 0; k < cols; k++) {
            sum += share[k];
            left -= fixed[k];
        }
        for (int k = 0; k < cols; k++) {
            w[k] = fixed[k];
            if (share[k] > 0) {
                int x = (int) (share[k] * left / sum);
                sum -= share[k];
                left -= x;
                w[k] = x;
            }
        }
        // what a column lacks comes from those with room to spare, in proportion to it
        int lack = 0, spare = 0;
        for (int k = 0; k < cols; k++) {
            lack += Math.max(0, least(k) - w[k]);
            spare += Math.max(0, w[k] - least(k));
        }
        if (lack == 0) return w;
        if (lack >= spare) { // (no room for all they need: alike in proportion)
            int need = Math.max(1, allLeast()), used = 0;
            for (int k = 0; k < cols; k++) {
                w[k] = k == cols - 1 ? room - used : (int) ((long) room * least(k) / need);
                used += w[k];
            }
            return w;
        }
        for (int k = 0; k < cols; k++) {
            int over = w[k] - least(k);
            if (over <= 0) {
                w[k] = least(k);
            } else {
                int give = (int) Math.ceil(lack * (double) over / spare);
                w[k] -= Math.min(give, lack);
                lack -= Math.min(give, lack);
                spare -= over;
            }
        }
        return w;
    }

    @Override
    protected void onMeasure(int ws, int hs) {
        int width = MeasureSpec.getSize(ws), pv = getPaddingTop() + getPaddingBottom();
        int[] w = widths(Math.max(0, width - getPaddingLeft() - getPaddingRight()));
        int mode = MeasureSpec.getMode(hs), room = Math.max(0, MeasureSpec.getSize(hs) - pv);
        int[] high = new int[Math.max(1, cols)];
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            int k = col(i);
            v.measure(MeasureSpec.makeMeasureSpec(w[k], MeasureSpec.EXACTLY), stacks || mode == MeasureSpec.UNSPECIFIED
                    ? MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED) : MeasureSpec.makeMeasureSpec(room, MeasureSpec.EXACTLY));
            high[k] += (high[k] > 0 ? gap : 0) + v.getMeasuredHeight();
        }
        int h = 0;
        for (int x : high) h = Math.max(h, x);
        setMeasuredDimension(width, mode == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hs) : h + pv);
    }

    /** (its cards do not scroll under a finger: buttons in them light up at once, as in a LinearLayout) */
    @Override
    public boolean shouldDelayChildPressedState() {
        return false;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x = getPaddingLeft(), y = getPaddingTop();
        for (int i = 0; i < getChildCount(); i++) {
            View v = getChildAt(i);
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
            if (i + 1 < cols) x += v.getMeasuredWidth() + gap;
            else y += v.getMeasuredHeight() + gap;
        }
    }
}
