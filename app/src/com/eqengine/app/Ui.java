package com.eqengine.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * A small Material-style (dark) look for Android 4.4, which has no Material widgets: colours,
 * rounded shapes and text styles, plus factories for cards, buttons, chips and switch rows.
 */
final class Ui {
    // colours (Material 3 dark on black, cyan accent close to the car's own UI, amber second accent)
    static final int BG = Color.BLACK;
    static final int RAIL = Color.rgb(13, 16, 20);
    static final int SURFACE = Color.rgb(24, 29, 36);
    static final int SURFACE_HI = Color.rgb(33, 39, 48);
    static final int SURFACE_TOP = Color.rgb(43, 50, 61);
    static final int OUTLINE = Color.rgb(52, 61, 73);
    static final int PRIMARY = Color.rgb(79, 195, 247);
    static final int ON_PRIMARY = Color.rgb(0, 42, 60);
    static final int PRIMARY_CONTAINER = Color.rgb(13, 61, 84);
    static final int ON_PRIMARY_CONTAINER = Color.rgb(196, 236, 255);
    static final int ON_SURFACE = Color.rgb(230, 234, 240);
    static final int ON_SURFACE_VAR = Color.rgb(156, 166, 178);
    // second accent (amber): things that show rather than control: the EQ curve, the listener
    // position, recording in progress, user presets
    static final int SECONDARY = Color.rgb(255, 183, 77);
    static final int SECONDARY_CONTAINER = Color.rgb(78, 52, 10);
    static final int ON_SECONDARY_CONTAINER = Color.rgb(255, 222, 176);
    static final int CURVE = SECONDARY;
    static final int OK = Color.rgb(108, 214, 140);
    static final int WARN = Color.rgb(255, 203, 107);
    static final int ERROR = Color.rgb(255, 138, 128);

    private Ui() {}

    static float density(Context c) {
        return c.getResources().getDisplayMetrics().density;
    }

    static int dp(Context c, float v) {
        return (int) (v * density(c) + 0.5f);
    }

    /**
     * 0.9.0: a size from side to side (a gap, the space in a card or button): v dp on a screen as wide as the 10.25
     * and 12.3 inch units' (1280 dp), less in proportion on a narrower one, but not under three quarters.
     */
    static int wdp(Context c, float v) {
        float wide = c.getResources().getDisplayMetrics().widthPixels / (1280 * density(c));
        return dp(c, v * Math.max(0.75f, Math.min(1f, wide)));
    }

    /** The width of a button that is only a sign (- or +): as wdp, but never narrower than a finger needs. */
    static int buttonW(Context c, float v) {
        return Math.max(dp(c, 48), wdp(c, v));
    }

    static GradientDrawable round(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    static GradientDrawable outlined(int fill, int stroke, int strokePx, float radiusPx) {
        GradientDrawable g = round(fill, radiusPx);
        g.setStroke(strokePx, stroke);
        return g;
    }

    /** normal / pressed / selected (or checked) / disabled backgrounds */
    static Drawable states(Drawable normal, Drawable pressed, Drawable selected, Drawable disabled) {
        StateListDrawable s = new StateListDrawable();
        if (disabled != null) s.addState(new int[] {-android.R.attr.state_enabled}, disabled);
        s.addState(new int[] {android.R.attr.state_pressed}, pressed);
        if (selected != null) s.addState(new int[] {android.R.attr.state_selected}, selected);
        s.addState(new int[] {}, normal);
        return s;
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new FitText(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setIncludeFontPadding(false);
        return t;
    }

    /**
     * 0.8.4: for the texts a view draws itself (a translation may be longer than the English): the largest
     * size up to sizePx at which the text fits the room, not under 0.6 of sizePx. p keeps its own size.
     */
    static float fitSize(Paint p, String text, float sizePx, float roomPx) {
        float was = p.getTextSize(), size = sizePx, min = 0.6f * sizePx;
        p.setTextSize(size);
        float w = p.measureText(text);
        while (w > roomPx && size > min) {
            size = Math.max(min, size * Math.min(0.995f, roomPx / w));
            p.setTextSize(size);
            w = p.measureText(text);
        }
        p.setTextSize(was);
        return size;
    }

    static final int FILLED = 0, TONAL = 1, OUTLINED = 2, TEXT = 3;

    /** A Material-style button (a TextView with a rounded background). */
    static TextView button(Context c, String label, int style, View.OnClickListener l) {
        TextView b = text(c, label, 18, Ui.ON_SURFACE, true);
        float r = dp(c, 20);
        int sw = dp(c, 1.5f);
        Drawable n, p, d;
        switch (style) {
        case FILLED:
            n = round(PRIMARY, r);
            p = round(Color.rgb(130, 214, 250), r);
            d = round(SURFACE_TOP, r);
            b.setTextColor(ON_PRIMARY);
            break;
        case TONAL:
            n = round(PRIMARY_CONTAINER, r);
            p = round(Color.rgb(22, 86, 116), r);
            d = round(SURFACE_HI, r);
            b.setTextColor(ON_PRIMARY_CONTAINER);
            break;
        case OUTLINED:
            n = outlined(Color.TRANSPARENT, OUTLINE, sw, r);
            p = outlined(SURFACE_HI, OUTLINE, sw, r);
            d = outlined(Color.TRANSPARENT, SURFACE_HI, sw, r);
            b.setTextColor(PRIMARY);
            break;
        default:
            n = round(Color.TRANSPARENT, r);
            p = round(SURFACE_HI, r);
            d = round(Color.TRANSPARENT, r);
            b.setTextColor(PRIMARY);
            break;
        }
        b.setBackground(states(n, p, null, d));
        b.setGravity(Gravity.CENTER);
        b.setPadding(wdp(c, 20), 0, wdp(c, 20), 0);
        b.setSingleLine(true); // (then it gets smaller instead of wrapping; before the height, which it would drop)
        b.setMinHeight(dp(c, 46));
        b.setClickable(true);
        b.setOnClickListener(l);
        return b;
    }

    /** A filter-chip: outlined, or filled with the tonal colour when selected (setSelected). */
    static TextView chip(Context c, String label, View.OnClickListener l) {
        return chip(c, label, l, false);
    }

    /** secondary = selected in the second accent (used for the User presets). */
    static TextView chip(Context c, String label, View.OnClickListener l, boolean secondary) {
        TextView t = text(c, label, 17, ON_SURFACE, false);
        float r = dp(c, 10);
        int sw = dp(c, 1);
        t.setTag(secondary ? "secondary" : null);
        t.setBackground(states(outlined(Color.TRANSPARENT, OUTLINE, sw, r), outlined(SURFACE_HI, OUTLINE, sw, r),
                round(secondary ? SECONDARY_CONTAINER : PRIMARY_CONTAINER, r), null));
        t.setGravity(Gravity.CENTER);
        t.setPadding(wdp(c, 16), 0, wdp(c, 16), 0);
        ((FitText) t).mayBeBold = true;
        t.setSingleLine(true);
        t.setMinHeight(dp(c, 42));
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    static void chipSelected(TextView chip, boolean sel) {
        chip.setSelected(sel);
        boolean secondary = "secondary".equals(chip.getTag());
        chip.setTextColor(sel ? (secondary ? ON_SECONDARY_CONTAINER : ON_PRIMARY_CONTAINER) : ON_SURFACE);
        chip.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    /** A card: rounded surface with an optional title. Children go into the returned layout. */
    static LinearLayout card(Context c, String title) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(round(SURFACE, dp(c, 16)));
        l.setPadding(wdp(c, 18), dp(c, 14), wdp(c, 18), dp(c, 12));
        if (title != null) {
            TextView t = text(c, title, 19, ON_SURFACE, true);
            t.setPadding(0, 0, 0, dp(c, 8));
            l.addView(t);
        }
        return l;
    }

    /** Title + subtitle on the left, an MSwitch on the right; tapping the row toggles. */
    static LinearLayout switchRow(Context c, String title, String sub, MSwitch sw) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 62));
        row.setPadding(0, dp(c, 4), 0, dp(c, 4));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(c, title, 18, ON_SURFACE, false);
        texts.addView(t);
        if (sub != null) {
            TextView s = text(c, sub, 15, ON_SURFACE_VAR, false);
            s.setPadding(0, dp(c, 4), dp(c, 12), 0);
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(sw, new LinearLayout.LayoutParams(dp(c, 56), dp(c, 36)));
        row.setBackground(states(round(Color.TRANSPARENT, dp(c, 10)), round(SURFACE_HI, dp(c, 10)), null, null));
        row.setClickable(true);
        final MSwitch fsw = sw;
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                fsw.performClick();
            }
        });
        return row;
    }

    /** Title + subtitle on the left, a button on the right. */
    static LinearLayout actionRow(Context c, String title, String sub, View button) {
        LinearLayout row = new FitRow(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(c, 56));
        // room between rows whose text wraps to several lines
        row.setPadding(0, dp(c, 6), 0, dp(c, 6));
        LinearLayout texts = new LinearLayout(c);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(text(c, title, 18, ON_SURFACE, false));
        if (sub != null) {
            TextView s = text(c, sub, 15, ON_SURFACE_VAR, false);
            s.setPadding(0, dp(c, 4), dp(c, 12), 0);
            texts.addView(s);
        }
        row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(button, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(c, 46)));
        return row;
    }

    /** Options in one outlined pill, the chosen one filled with the tonal colour (the EQ page's Easy | Expert). */
    static final class Seg extends LinearLayout {
        interface Listener {
            void onPick(int i);
        }

        private final TextView[] opts;

        Seg(Context c, String[] labels, final Listener l) {
            super(c);
            setOrientation(HORIZONTAL);
            setBackground(outlined(Color.TRANSPARENT, OUTLINE, dp(c, 1.5f), dp(c, 23)));
            setPadding(dp(c, 2), dp(c, 2), dp(c, 2), dp(c, 2));
            opts = new TextView[labels.length];
            float r = dp(c, 21);
            for (int i = 0; i < labels.length; i++) {
                TextView t = text(c, labels[i], 18, ON_SURFACE, true);
                t.setGravity(Gravity.CENTER);
                t.setSingleLine(true);
                t.setPadding(wdp(c, 20), 0, wdp(c, 20), 0);
                t.setBackground(states(round(Color.TRANSPARENT, r), round(SURFACE_HI, r), round(PRIMARY_CONTAINER, r), null));
                t.setClickable(true);
                final int k = i;
                t.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        l.onPick(k);
                    }
                });
                opts[i] = t;
                addView(t, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT));
            }
        }

        void select(int i) {
            for (int k = 0; k < opts.length; k++) {
                opts[k].setSelected(k == i);
                opts[k].setTextColor(k == i ? ON_PRIMARY_CONTAINER : ON_SURFACE);
            }
        }
    }

    /** A small arrow pointing down, drawn (the car's font may not have the character): Settings' language button. */
    static final class DownIcon extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path h = new android.graphics.Path();

        DownIcon(int color) {
            p.setColor(color);
            p.setStyle(android.graphics.Paint.Style.FILL);
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            float w = b.width(), cx = b.exactCenterX(), cy = b.exactCenterY();
            h.reset();
            h.moveTo(cx - w * 0.5f, cy - w * 0.3f);
            h.lineTo(cx + w * 0.5f, cy - w * 0.3f);
            h.lineTo(cx, cy + w * 0.3f);
            h.close();
            c.drawPath(h, p);
        }

        @Override
        public void setAlpha(int a) {
            p.setAlpha(a);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
            p.setColorFilter(f);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    /** A trash can, drawn (no image files): the Expert page's Delete band. */
    static final class TrashIcon extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        TrashIcon(int color, float strokePx) {
            p.setColor(color);
            p.setStyle(android.graphics.Paint.Style.STROKE);
            p.setStrokeWidth(strokePx);
            p.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            p.setStrokeJoin(android.graphics.Paint.Join.ROUND);
        }

        @Override
        public void draw(android.graphics.Canvas c) {
            android.graphics.Rect b = getBounds();
            float s = b.height(), cx = b.exactCenterX(), cy = b.exactCenterY();
            c.drawLine(cx - s * 0.42f, cy - s * 0.30f, cx + s * 0.42f, cy - s * 0.30f, p);
            android.graphics.Path h = new android.graphics.Path();
            h.moveTo(cx - s * 0.14f, cy - s * 0.30f);
            h.lineTo(cx - s * 0.14f, cy - s * 0.46f);
            h.lineTo(cx + s * 0.14f, cy - s * 0.46f);
            h.lineTo(cx + s * 0.14f, cy - s * 0.30f);
            c.drawPath(h, p);
            android.graphics.Path body = new android.graphics.Path();
            body.moveTo(cx - s * 0.32f, cy - s * 0.22f);
            body.lineTo(cx - s * 0.26f, cy + s * 0.46f);
            body.lineTo(cx + s * 0.26f, cy + s * 0.46f);
            body.lineTo(cx + s * 0.32f, cy - s * 0.22f);
            c.drawPath(body, p);
            c.drawLine(cx - s * 0.1f, cy - s * 0.1f, cx - s * 0.1f, cy + s * 0.32f, p);
            c.drawLine(cx + s * 0.1f, cy - s * 0.1f, cx + s * 0.1f, cy + s * 0.32f, p);
        }

        @Override
        public void setAlpha(int a) {
            p.setAlpha(a);
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {
            p.setColorFilter(f);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }

    static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(OUTLINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 1))));
        return v;
    }
}
