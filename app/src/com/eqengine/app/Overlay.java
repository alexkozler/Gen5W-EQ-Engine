package com.eqengine.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.os.Handler;
import android.os.SystemClock;
import android.text.InputType;
import android.text.method.DigitsKeyListener;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedList;

/**
 * Sits above the screen: messages that slide in at the bottom right (one at a time, queued), a card for
 * each operation that is running (it stays until it ends), and a Material-style confirmation dialog for actions that interrupt audio or change EQ Engine.
 */
final class Overlay extends FrameLayout {
    static final int INFO = 0, OK = 1, WARN = 2, ERROR = 3;

    private final Handler h = new Handler();
    private final LinkedList<Object[]> queue = new LinkedList<Object[]>();
    /** The cards: a message on top, then (0.8.4) one for each operation that is still running. */
    private final LinearLayout stack;
    private final ArrayList<Card> working = new ArrayList<Card>();
    private Card toast;
    private View dialog;
    private boolean showing;
    /** The typing dialog (Expert's frequency and Q) while it is open, and when the last one closed: its keyboard may
     *  still be going away for a moment after. */
    private View typing;
    private long typedAt = -10000;

    /** One card. op: the operation it belongs to (null: a plain message). */
    private static final class Card {
        LinearLayout view;
        TextView text;
        View bar, spinner;
        Object op;
        Runnable onSwiped, timer;
        boolean leaving;
    }

    Overlay(Context c) {
        super(c);
        setClickable(false);
        stack = new LinearLayout(c);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setGravity(Gravity.RIGHT);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.RIGHT);
        lp.setMargins(dp(140), 0, dp(20), dp(20));
        addView(stack, lp);
    }

    /** A dialog's width: v dp, or the screen's with a margin on both sides (0.9.0). */
    private int cardW(float v) {
        return Math.min(dp(v), getResources().getDisplayMetrics().widthPixels - 2 * dp(16));
    }

    private int dp(float v) {
        return Ui.dp(getContext(), v);
    }

    /** The keyboard may be up: the typing dialog is open, or closed less than a second ago. */
    boolean keysMaybeUp() {
        return typing != null || SystemClock.uptimeMillis() - typedAt < 1000;
    }

    /**
     * The screen's root: the pages and this overlay. With the keyboard up, Android lays the window out again in the room
     * above it (adjustResize in the manifest). Meanwhile the pages keep the height they had (the keyboard and the
     * dialog's dim cover the rest), so only this overlay takes the new height and the typing dialog slides up.
     */
    static final class Root extends FrameLayout {
        private final Overlay overlay;
        private int full;

        Root(Context c, Overlay overlay) {
            super(c);
            this.overlay = overlay;
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
            if (h >= full || !overlay.keysMaybeUp()) full = h;
            for (int i = 0; i < getChildCount(); i++) {
                View v = getChildAt(i);
                if (v.getVisibility() == GONE) continue;
                v.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(v == overlay ? h : full, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(w, h);
        }
    }

    /**
     * The typing dialog's dim. Its card is centred in the room it has (all of the screen until the keyboard comes up,
     * then the room above the keyboard); where it does not fit there, its bottom (the field and the buttons) stays just
     * above the keyboard. When that place changes the card slides to it.
     */
    private final class TypingScrim extends FrameLayout {
        private int lastTop = Integer.MIN_VALUE;

        TypingScrim(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws);
            View card = getChildAt(0);
            card.measure(MeasureSpec.makeMeasureSpec(Math.min(card.getLayoutParams().width, w), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            setMeasuredDimension(w, MeasureSpec.getSize(hs));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            View card = getChildAt(0);
            int cw = card.getMeasuredWidth(), ch = card.getMeasuredHeight(), room = b - t, m = dp(8);
            int top = ch + 2 * m <= room ? (room - ch) / 2 : room - m - ch;
            int left = (r - l - cw) / 2;
            card.layout(left, top, left + cw, top + ch);
            if (lastTop != Integer.MIN_VALUE && top != lastTop) {
                card.setTranslationY(card.getTranslationY() + lastTop - top);
                card.animate().translationY(0).setDuration(200).start();
            }
            lastTop = top;
        }
    }

    private static int accent(int kind) {
        return kind == OK ? Ui.OK : kind == WARN ? Ui.WARN : kind == ERROR ? Ui.ERROR : Ui.PRIMARY;
    }

    private static long stay(int kind) {
        return kind == ERROR ? 8000 : kind == WARN ? 6000 : 4000;
    }

    /** Shows a message in the bottom-right corner for a few seconds. */
    void show(String msg, int kind) {
        // the same message again replaces nothing; drop exact repeats waiting in the queue
        for (Object[] q : queue) if (msg.equals(q[0])) return;
        queue.add(new Object[] {msg, kind});
        if (!showing) next();
    }

    private void next() {
        final Object[] m = queue.poll();
        if (m == null) {
            showing = false;
            return;
        }
        showing = true;
        int kind = (Integer) m[1];
        toast = card((String) m[0], accent(kind), false);
        enter(toast, 0);
        leaveAfter(toast, stay(kind));
    }

    /**
     * 0.8.4: an operation that takes a while has started: its card stays, with a spinner, until
     * finish or drop (or until it is swiped away: onSwiped, and the result then comes as a message).
     */
    void progress(Object op, String msg, Runnable onSwiped) {
        if (of(op) != null) return;
        Card c = card(msg, Ui.PRIMARY, true);
        c.op = op;
        c.onSwiped = onSwiped;
        working.add(c);
        enter(c, stack.getChildCount());
    }

    /** The operation's result, in its card's place (or as a message when the card is gone). */
    void finish(Object op, String msg, int kind) {
        Card c = of(op);
        if (c == null) {
            show(msg, kind);
            return;
        }
        c.op = null;
        c.onSwiped = null;
        c.text.setText(msg);
        c.spinner.setVisibility(GONE);
        c.bar.setBackground(Ui.round(accent(kind), dp(2)));
        c.bar.setVisibility(VISIBLE);
        stack.bringToFront();
        leaveAfter(c, stay(kind));
    }

    /** The operation ended with nothing to say. */
    void drop(Object op) {
        Card c = of(op);
        if (c != null) leave(c, 0);
    }

    private Card of(Object op) {
        for (Card c : working) if (c.op == op) return c;
        return null;
    }

    private Card card(String msg, int accent, boolean busy) {
        final Card c = new Card();
        c.view = new LinearLayout(getContext());
        c.view.setOrientation(LinearLayout.HORIZONTAL);
        c.view.setGravity(Gravity.CENTER_VERTICAL);
        c.view.setBackground(Ui.outlined(Ui.SURFACE_TOP, Ui.OUTLINE, dp(1), dp(12)));
        c.view.setPadding(dp(14), dp(12), dp(18), dp(12));
        c.bar = new View(getContext());
        c.bar.setBackground(Ui.round(accent, dp(2)));
        c.bar.setVisibility(busy ? GONE : VISIBLE);
        c.view.addView(c.bar, new LinearLayout.LayoutParams(dp(4), dp(34)));
        ProgressBar p = new ProgressBar(getContext(), null, android.R.attr.progressBarStyleSmall);
        p.setIndeterminate(true);
        if (p.getIndeterminateDrawable() != null) p.getIndeterminateDrawable().setColorFilter(Ui.PRIMARY, PorterDuff.Mode.SRC_IN);
        p.setVisibility(busy ? VISIBLE : GONE);
        c.spinner = p;
        c.view.addView(p, new LinearLayout.LayoutParams(dp(26), dp(34)));
        c.text = Ui.text(getContext(), msg, 18, Ui.ON_SURFACE, false);
        c.text.setPadding(dp(12), 0, 0, 0);
        c.text.setMaxLines(6);
        c.text.setMaxWidth(dp(600));
        c.view.addView(c.text, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        c.view.setMinimumWidth(dp(320));
        c.view.setClickable(true);
        c.view.setOnTouchListener(new Swipe(c));
        return c;
    }

    private void enter(Card c, int at) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        stack.addView(c.view, at, lp);
        stack.bringToFront();
        c.view.setAlpha(0f);
        c.view.setTranslationY(dp(24));
        c.view.animate().alpha(1f).translationY(0).setDuration(180).start();
    }

    private void leaveAfter(final Card c, long ms) {
        c.timer = new Runnable() {
            public void run() {
                leave(c, 0);
            }
        };
        h.postDelayed(c.timer, ms);
    }

    /** to: where a swipe takes it (0: it fades where it is). */
    private void leave(final Card c, int to) {
        if (c.leaving) return;
        c.leaving = true;
        if (c.timer != null) h.removeCallbacks(c.timer);
        working.remove(c);
        c.view.animate().alpha(0f).translationX(to).translationY(to == 0 ? dp(24) : 0).setDuration(160).withEndAction(new Runnable() {
            public void run() {
                stack.removeView(c.view);
                if (toast == c) {
                    toast = null;
                    next();
                }
            }
        }).start();
    }

    /** A card goes when it is tapped or swiped sideways; a running operation goes on without it. */
    private final class Swipe implements OnTouchListener {
        private final Card c;
        private float downX;
        private boolean dragging;

        Swipe(Card c) {
            this.c = c;
        }

        public boolean onTouch(View v, MotionEvent e) {
            if (c.leaving) return true;
            float dx = e.getRawX() - downX;
            switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getRawX();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && Math.abs(dx) > ViewConfiguration.get(getContext()).getScaledTouchSlop()) dragging = true;
                if (dragging) {
                    v.setTranslationX(dx);
                    v.setAlpha(Math.max(0.2f, 1f - Math.abs(dx) / Math.max(1, v.getWidth())));
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (!dragging || Math.abs(dx) > Math.min(v.getWidth() / 3f, dp(120))) {
                    Runnable r = c.onSwiped;
                    leave(c, dragging ? (dx > 0 ? 1 : -1) * v.getWidth() : 0);
                    if (r != null) r.run();
                } else {
                    back(v);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                back(v);
                return true;
            default:
                return true;
            }
        }

        private void back(View v) {
            v.animate().translationX(0).alpha(1f).setDuration(120).start();
        }
    }

    /** A modal confirmation: title, text, Cancel and the action button. */
    void confirm(String title, String body, String action, final Runnable onYes) {
        confirm(title, body, null, null, action, onYes);
    }

    /** With a second, lower-key action (altAction / onAlt) between Cancel and the main one. */
    void confirm(String title, String body, String altAction, final Runnable onAlt, String action, final Runnable onYes) {
        replaceDialog();
        final FrameLayout scrim = new FrameLayout(getContext());
        scrim.setBackgroundColor(Color.argb(150, 0, 0, 0));
        scrim.setClickable(true);
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.SURFACE_HI, dp(24)));
        card.setPadding(dp(24), dp(22), dp(16), dp(14));
        card.setClickable(true);
        card.addView(Ui.text(getContext(), title, 24, Ui.ON_SURFACE, true));
        TextView b = Ui.text(getContext(), body, 18, Ui.ON_SURFACE_VAR, false);
        b.setPadding(0, dp(14), dp(8), dp(18));
        b.setLineSpacing(0, 1.15f);
        // a longer text than the screen is high scrolls (the buttons stay where they are)
        card.addView(scrolling(b, 150));
        LinearLayout buttons = new FitRow(getContext());
        buttons.setGravity(Gravity.RIGHT);
        buttons.addView(Ui.button(getContext(), L.s(R.string.dlg_common_cancel), Ui.TEXT, new OnClickListener() {
            public void onClick(View v) {
                closeDialog(scrim);
            }
        }));
        View gap = new View(getContext());
        buttons.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        if (altAction != null) {
            buttons.addView(Ui.button(getContext(), altAction, Ui.TONAL, new OnClickListener() {
                public void onClick(View v) {
                    closeDialog(scrim);
                    onAlt.run();
                }
            }));
            View gap2 = new View(getContext());
            buttons.addView(gap2, new LinearLayout.LayoutParams(dp(8), 1));
        }
        buttons.addView(Ui.button(getContext(), action, Ui.FILLED, new OnClickListener() {
            public void onClick(View v) {
                closeDialog(scrim);
                onYes.run();
            }
        }));
        card.addView(buttons);
        // a long text gets a wider card, so that its end (often the part about being parked) is in sight
        int wide = b.getPaint().measureText(body) > 9 * dp(540) ? cardW(860) : cardW(600);
        scrim.addView(card, new LayoutParams(wide, LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        scrim.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                closeDialog(scrim);
            }
        });
        scrim.setAlpha(0f);
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        dialog = scrim;
        scrim.animate().alpha(1f).setDuration(150).start();
    }

    /** A dialog's content that scrolls when it does not fit beside the dialog's other parts (restDp high). */
    private ScrollView scrolling(View content, final int restDp) {
        ScrollView sv = new ScrollView(getContext()) {
            @Override
            protected void onMeasure(int w, int h) {
                int high = Overlay.this.getHeight() > 0 ? Overlay.this.getHeight() : dp(420);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.max(dp(80), high - dp(restDp)), MeasureSpec.AT_MOST));
            }
        };
        sv.setScrollbarFadingEnabled(false); // (a bar shows that there is more)
        sv.setOverScrollMode(OVER_SCROLL_NEVER);
        sv.addView(content);
        return sv;
    }

    interface Choice {
        /** The row picked, or -1 (closed without picking). */
        void chosen(int i);
    }

    private Runnable onClosed;

    /** 0.8.4: a list to pick one from (the language). */
    void choose(String title, String[] labels, int now, final Choice then) {
        replaceDialog();
        final FrameLayout scrim = new FrameLayout(getContext());
        scrim.setBackgroundColor(Color.argb(150, 0, 0, 0));
        scrim.setClickable(true);
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.SURFACE_HI, dp(24)));
        card.setPadding(dp(24), dp(20), dp(24), dp(20));
        card.setClickable(true);
        TextView t = Ui.text(getContext(), title, 22, Ui.ON_SURFACE, true);
        t.setPadding(0, 0, 0, dp(8));
        card.addView(t);
        LinearLayout list = new LinearLayout(getContext());
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, dp(10), 0); // (the scroll bar's room)
        View picked = null;
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView b = Ui.chip(getContext(), labels[i], new OnClickListener() {
                public void onClick(View v) {
                    onClosed = null;
                    closeDialog(scrim);
                    then.chosen(k);
                }
            });
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
            Ui.chipSelected(b, i == now);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(52));
            lp.topMargin = dp(8);
            list.addView(b, lp);
            if (i == now) picked = b;
        }
        final ScrollView sv = scrolling(list, 100);
        card.addView(sv);
        // a longer list than fits opens at the one in use
        final View at = picked;
        if (at != null) sv.post(new Runnable() {
            public void run() {
                sv.scrollTo(0, Math.max(0, at.getTop() - dp(60)));
            }
        });
        scrim.addView(card, new LayoutParams(cardW(490), LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        scrim.setOnClickListener(new OnClickListener() {
            public void onClick(View v) {
                closeDialog(scrim);
            }
        });
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        dialog = scrim;
        onClosed = new Runnable() {
            public void run() {
                then.chosen(-1);
            }
        };
    }

    interface Answer {
        void answer(String text);
    }

    /** A modal question with a number field (Expert's frequency and Q): Cancel and the action button. textKeys: the
     *  text keyboard instead of the number pad, for a value that needs a decimal point (the car's number pad has none;
     *  both Expert dialogs ask for it from 0.8.7); the field takes only digits, a point and a comma either way. */
    void prompt(String title, String body, String initial, String action, boolean textKeys, final Answer onAnswer) {
        replaceDialog();
        final FrameLayout scrim = new TypingScrim(getContext());
        scrim.setBackgroundColor(Color.argb(150, 0, 0, 0));
        scrim.setClickable(true);
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Ui.round(Ui.SURFACE_HI, dp(24)));
        // (kept low: above the car's number pad there are about 169 dp)
        card.setPadding(dp(24), dp(18), dp(16), dp(12));
        card.setClickable(true);
        card.addView(Ui.text(getContext(), title, 24, Ui.ON_SURFACE, true));
        if (body != null) {
            TextView b = Ui.text(getContext(), body, 18, Ui.ON_SURFACE_VAR, false);
            b.setPadding(0, dp(8), dp(8), 0);
            card.addView(b);
        }
        final EditText field = new EditText(getContext());
        field.setText(initial);
        field.setSelectAllOnFocus(true);
        field.setSingleLine(true);
        // digits and a decimal point or comma (French shows numbers with a comma, and the answers read either)
        field.setKeyListener(DigitsKeyListener.getInstance("0123456789.,"));
        if (textKeys) {
            // the car shows a phone-style pad (0-9, *, #) for a number field, with no point: ask for the text keyboard,
            // without suggestions and not in full screen over the dialog; letters typed are left out
            field.setRawInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_FULLSCREEN
                    | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        } else {
            field.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        }
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        field.setTextColor(Ui.ON_SURFACE);
        field.setBackground(Ui.outlined(Ui.SURFACE, Ui.PRIMARY, dp(2), dp(10)));
        field.setPadding(dp(14), dp(10), dp(14), dp(10));
        // the field with Cancel and the action button on its row, at the card's bottom: where the card does not fit above
        // the keyboard, that row is what stays in sight (the car's number pad covered buttons under the field)
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(field, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final Runnable done = new Runnable() {
            public void run() {
                hideKeyboard(field);
                closeDialog(scrim);
                onAnswer.answer(field.getText().toString());
            }
        };
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            public boolean onEditorAction(TextView v, int id, KeyEvent ev) {
                if (id == EditorInfo.IME_ACTION_DONE || (ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                    done.run();
                    return true;
                }
                return false;
            }
        });
        LinearLayout buttons = new FitRow(getContext());
        buttons.setGravity(Gravity.CENTER_VERTICAL);
        buttons.addView(Ui.button(getContext(), L.s(R.string.dlg_common_cancel), Ui.TEXT, new OnClickListener() {
            public void onClick(View v) {
                hideKeyboard(field);
                closeDialog(scrim);
            }
        }));
        View gap = new View(getContext());
        buttons.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
        buttons.addView(Ui.button(getContext(), action, Ui.FILLED, new OnClickListener() {
            public void onClick(View v) {
                done.run();
            }
        }));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        bl.leftMargin = dp(12);
        row.addView(buttons, bl);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        rl.setMargins(0, dp(12), dp(8), dp(4));
        card.addView(row, rl);
        scrim.addView(card, new LayoutParams(cardW(560), LayoutParams.WRAP_CONTENT));
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        dialog = scrim;
        typing = scrim;
        field.requestFocus();
        field.postDelayed(new Runnable() {
            public void run() {
                InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                if (im != null) im.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
            }
        }, 150);
    }

    private void hideKeyboard(View v) {
        InputMethodManager im = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }

    /** Another dialog takes its place: it was not answered (the language is asked again at the next start). */
    private void replaceDialog() {
        onClosed = null;
        if (dialog != null) closeDialog(dialog);
    }

    private void closeDialog(View scrim) {
        if (typing == scrim) {
            typing = null;
            typedAt = SystemClock.uptimeMillis();
        }
        if (dialog == scrim) {
            dialog = null;
            Runnable r = onClosed;
            onClosed = null;
            if (r != null) r.run();
        }
        removeView(scrim);
    }

    /** Back closes an open dialog first. */
    boolean handleBack() {
        if (dialog == null) return false;
        closeDialog(dialog);
        return true;
    }
}
