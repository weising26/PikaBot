package com.juancavr6.regibot.utils;

/**
 * PikaBot's fixed positions were measured on a 1280x2772 phone. Pokémon GO sizes its UI by the
 * screen width and pins it to the top, bottom or middle of the screen, so on a screen of another
 * shape (a tablet such as the Redmi Pad, 800x1340) a position keeps its distance from that edge,
 * scaled by the width, and a height-based offset is scaled the same way.
 */
public final class ScreenShape {
    private ScreenShape() {}

    /** The phone's height at this width, as a share of this screen's height (1 on the phone). */
    public static float k(int w, int h) {
        if (w <= 0 || h <= 0) return 1f;
        float phoneH = 2772f * Math.min(w, h) / 1280f;
        float r = phoneH / Math.max(w, h);
        return Math.abs(r - 1f) < 0.03f ? 1f : r;
    }

    /** A phone-measured height share (0..1) moved to this screen. */
    public static float adaptY(float y, int w, int h) {
        float k = k(w, h);
        if (k == 1f) return y;
        float py;
        if (y < 0.40f) py = y * k;                       // pinned to the top
        else if (y > 0.62f) py = 1f - (1f - y) * k;      // pinned to the bottom
        else py = 0.5f + (y - 0.5f) * k;                 // centred
        return Math.max(0.01f, Math.min(0.99f, py));
    }
}
