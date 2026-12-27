package com.eqengine.app;

/**
 * One finger on a slider that is dragged from where it is (0.9.0): the drag starts once the finger has gone
 * SLOP_DP, and is counted from there, so a tap or a slip changes nothing. A double tap is two touches of the same
 * slider, neither of which went that far in any direction: two quick flicks are two drags.
 * (No Android classes in here: private tests run it on a PC.)
 */
final class SlideTouch {
    static final float SLOP_DP = 8;
    private static final long DOUBLE_MS = 350;
    private static final int NONE = -1;

    private float slop, at, acrossAt;
    private long tapAt;
    private int tapOn = NONE;
    private boolean second, dragging;

    /** The finger down on slider what (0 or more), at along (the way it slides) and across; time in ms. */
    void down(int what, float along, float across, long time, float density) {
        slop = SLOP_DP * density;
        second = what == tapOn && time - tapAt < DOUBLE_MS;
        tapOn = what;
        tapAt = time;
        at = along;
        acrossAt = across;
        dragging = false;
    }

    /** The finger is here now: how far it has dragged the slider (px), 0 until the drag has started. */
    float moved(float along, float across) {
        if (Math.abs(across - acrossAt) > slop) forget();
        if (!dragging) {
            float by = along - at;
            if (Math.abs(by) <= slop) return 0;
            forget();
            dragging = true;
            at += by > 0 ? slop : -slop;
        }
        return along - at;
    }

    boolean dragging() {
        return dragging;
    }

    /** The finger lifted: whether that was the second tap of a double tap. */
    boolean doubleTap() {
        if (!second) return false;
        forget();
        return true;
    }

    /** This touch is no tap (and starts no double tap). */
    void forget() {
        tapOn = NONE;
        second = false;
    }
}
