package com.juancavr6.regibot.executor.extras;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.util.Log;

import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.ml.TextFinder;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Raid with two accounts in split screen (one game window above the other), as recorded on the
 * user's POCO F4: both windows show the whole battle screen, only smaller.
 *
 * The windows are found from the screenshot: Android draws a solid dark grey band between them.
 * Every position below is a share of one window's width and height (measured in both windows):
 * charged moves at 87% down (left 33%, middle 50%, right 67%); with three charged moves the
 * middle one sits higher, at 80%; the Purified Gem at the far left, 85% down.
 *
 * Fight: one finger in each window at the same moment (like the user's two thumbs), walking
 * over the charged move buttons. A tap on a button that is not ready is a fast attack, so the
 * taps both charge the moves and fire them when ready; the move marked SUPER EFFECTIVE gets
 * every other tap. The Purified Gem is tapped while that window shows ENRAGED.
 *
 * Each window is read on its own every couple of seconds: lobby and team screens get no taps,
 * REJOIN is tapped, and after the battle its readable buttons (and Giovanni's speech) are tapped
 * until the catch screen. Catching is left to the player for now.
 */
class SplitRaid {

    private static final String TAG = "SplitRaid";

    private static final float CHARGED_Y = 0.869f, CHARGED_MID_HIGH_Y = 0.80f;
    private static final float LEFT_X = 0.33f, MID_X = 0.50f, RIGHT_X = 0.67f;
    private static final float GEM_X = 0.06f, GEM_Y = 0.85f;

    /** One game window: top and bottom edge in screen pixels, and what it is doing. */
    private static class Pane {
        final String name;
        final int top, bottom, width;
        boolean waiting, over, done, enraged;
        float preferX = -1f, preferY = CHARGED_Y;
        int quiet; // reads after the battle with nothing to tap

        Pane(String name, int top, int bottom, int width) {
            this.name = name;
            this.top = top;
            this.bottom = bottom;
            this.width = width;
        }

        float x(float rx) { return rx * width; }
        float y(float ry) { return top + ry * (bottom - top); }
        boolean fighting() { return !waiting && !over && !done; }
    }

    private final BattleRoutine r;
    private Tapper tapper;

    SplitRaid(BattleRoutine r) {
        this.r = r;
    }

    void fight() throws Routine.Abort {
        tapper = new Tapper(r.g, r.looper, 50);
        try {
            fightPanes();
        } finally {
            tapper.stop();
        }
    }

    /**
     * Taps go to the two windows in turn, one finger at a time, without a break while the
     * windows are read. (One two-finger touch, a finger in each window, only reached the top
     * window on the user's POCO F4.)
     */
    private void fightPanes() throws Routine.Abort {
        // The same band in two screenshots (a dark game scene can look like it once).
        Bitmap first = null;
        int[] gap = null, seen = null;
        for (int i = 0; i < 6 && gap == null; i++) {
            if (i > 0) r.pause(300);
            first = r.shot();
            int[] g = findGap(first);
            if (g != null && seen != null && g[0] == seen[0] && g[1] == seen[1]) gap = g;
            if (g != null) seen = g;
        }
        if (gap == null) {
            r.toast("PikaBot: no split screen found");
            Log.i(TAG, "no divider found");
            return;
        }
        Pane[] panes = {
                new Pane("top", 0, gap[0], first.getWidth()),
                new Pane("bottom", gap[1], first.getHeight(), first.getWidth())};
        Log.i(TAG, "windows: top 0-" + gap[0] + ", bottom " + gap[1] + "-" + first.getHeight());
        r.toast("PikaBot: split-screen raid");

        long end = System.currentTimeMillis() + r.s.battleMaxMs();
        float sw = first.getWidth(), sh = first.getHeight();
        while (System.currentTimeMillis() < end) {
            Bitmap bmp = r.shot();
            for (Pane p : panes) if (!p.done) look(bmp, p);
            if (panes[0].done && panes[1].done) {
                tapper.hold();
                r.toast("PikaBot: both raids over, catch screens reached");
                return;
            }
            // One round of taps (12 steps covers every pattern below), the windows in turn.
            java.util.List<Float> xy = new java.util.ArrayList<>();
            for (int step = 0; step < 12; step++) {
                for (Pane p : panes) {
                    if (!p.fighting()) continue;
                    float[] a = attackSpot(p, step);
                    xy.add(p.x(a[0]) / sw);
                    xy.add(p.y(a[1]) / sh);
                }
            }
            if (xy.isEmpty()) {
                tapper.hold();
                r.pause(1200);
                continue;
            }
            float[] spots = new float[xy.size()];
            for (int i = 0; i < spots.length; i++) spots[i] = xy.get(i);
            tapper.setSpots(spots);
            tapper.tap();
            r.pause(300);
        }
        tapper.hold();
        r.toast("PikaBot: battle time limit reached");
    }

    /** Where the next tap in this window goes: the charged move buttons in turn, the gem when enraged. */
    private float[] attackSpot(Pane p, int step) {
        if (p.enraged && r.s.battleGem() && step % 6 == 5) return new float[]{GEM_X, GEM_Y};
        if (p.preferX >= 0 && step % 2 == 0) {
            return new float[]{p.preferX, Math.abs(p.preferX - MID_X) < 0.05f ? p.preferY : CHARGED_Y};
        }
        switch (step % 4) {
            case 0: return new float[]{MID_X, CHARGED_Y};
            case 1: return new float[]{LEFT_X, CHARGED_Y};
            case 2: return new float[]{MID_X, CHARGED_MID_HIGH_Y};
            default: return new float[]{RIGHT_X, CHARGED_Y};
        }
    }

    /** Reads one window and decides what it needs. */
    private void look(Bitmap bmp, Pane p) throws Routine.Abort {
        Bitmap crop = Bitmap.createBitmap(bmp, 0, p.top, p.width, p.bottom - p.top);
        TextFinder.Result t = r.ocr.read(crop);
        List<String> end = r.s.words(ExtrasSettings.TEXT_BATTLE_END);
        boolean ended = t.contains(end) || t.contains(Arrays.asList("GIOVANNI", "TEAM GO ROCKET WILL"));

        p.waiting = !ended && t.contains(r.s.words(ExtrasSettings.TEXT_LOBBY));
        p.enraged = t.contains(Collections.singletonList("ENRAGED"));

        TextFinder.Line rejoin = t.findContaining(r.s.words(ExtrasSettings.TEXT_REJOIN));
        if (rejoin != null) {
            Log.i(TAG, p.name + ": team fainted, rejoining");
            tap(p, rejoin);
            return;
        }

        if (!p.over && ended) {
            Log.i(TAG, p.name + ": battle over");
            p.over = true;
        }
        if (p.over) {
            afterBattle(p, t, crop.getHeight());
            return;
        }

        // The move marked SUPER EFFECTIVE (written under its button) gets every other tap.
        p.preferX = -1f;
        TextFinder.Line se = t.findContaining(Collections.singletonList("SUPER EFFECTIVE"));
        if (se != null && se.box.centerY() / crop.getHeight() > 0.7f) {
            float sx = se.box.centerX() / crop.getWidth();
            p.preferX = sx < 0.42f ? LEFT_X : sx > 0.58f ? RIGHT_X : MID_X;
            // A middle button with SUPER EFFECTIVE at about 87% belongs to the raised middle
            // button of a three-move Pokémon; under the single middle button it is lower.
            p.preferY = se.box.centerY() / crop.getHeight() < 0.90f ? CHARGED_MID_HIGH_Y : CHARGED_Y;
        }

        if (r.s.battleDodge() && t.contains(r.s.words(ExtrasSettings.TEXT_DODGE))) {
            Log.i(TAG, p.name + ": attack incoming, dodging");
            tapper.hold();
            r.g.swipe(p.x(0.80f), p.y(0.60f), p.x(0.20f), p.y(0.60f), 120);
        }
    }

    /** After the win: only buttons it can read, Giovanni's speech, never USE A LUCKY EGG. */
    private void afterBattle(Pane p, TextFinder.Result t, int h) throws Routine.Abort {
        TextFinder.Line egg = t.findContaining(r.s.words(ExtrasSettings.TEXT_LUCKY_EGG));
        if (egg != null) {
            float y = Math.min(0.97f, egg.box.centerY() / h + 0.095f);
            Log.i(TAG, p.name + ": XP screen, closing with the X");
            tapper.hold();
            r.g.tap(p.x(0.5f), p.y(y));
            p.quiet = 0;
            return;
        }
        TextFinder.Line d = t.findExact(r.s.words(ExtrasSettings.TEXT_DISMISS));
        if (d != null) {
            Log.i(TAG, p.name + ": tapping " + d.raw);
            tap(p, d);
            p.quiet = 0;
            return;
        }
        if (t.contains(Arrays.asList("GIOVANNI", "TEAM GO ROCKET WILL", "GAVE YOU THE"))) {
            Log.i(TAG, p.name + ": Giovanni speech");
            tapper.hold();
            r.g.tap(p.x(0.5f), p.y(0.45f));
            p.quiet = 0;
            return;
        }
        // Nothing to tap: after a few quiet reads this window is on the catch screen.
        if (++p.quiet >= 3) {
            Log.i(TAG, p.name + ": done (catch screen)");
            p.done = true;
        }
    }

    private void tap(Pane p, TextFinder.Line line) {
        tapper.hold();
        r.g.tap(line.box.centerX(), p.top + line.box.centerY());
    }

    /**
     * Finds the band between the two windows: 12 to 80 rows in the middle part of the screen
     * where the whole width is one and the same dark grey (measured: 36,38,40 for 28 rows on the
     * POCO F4). Dark game scenery next to it has another shade, so it does not join the band.
     * Returns {first row of the band, first row after it}, or null.
     */
    static int[] findGap(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int y0 = (int) (h * 0.3f), y1 = (int) (h * 0.7f);
        int[] best = null;
        int runStart = -1, runColor = 0;
        for (int y = y0; y <= y1; y++) {
            int c = y < y1 ? bandColor(bmp, w, y) : -1;
            if (runStart >= 0 && (c == -1 || !same(c, runColor, 4))) {
                int len = y - runStart;
                if (len >= 12 && len <= 80 && hasHandle(bmp, w, runStart, y)) {
                    int mid = runStart + len / 2;
                    if (best == null || Math.abs(mid - h / 2) < Math.abs((best[0] + best[1]) / 2 - h / 2)) {
                        best = new int[]{runStart, y};
                    }
                }
                runStart = -1;
            }
            if (c != -1 && runStart < 0) {
                runStart = y;
                runColor = c;
            }
        }
        return best;
    }

    /** The row's colour if the whole width (drag handle aside) is one dark colour, else -1. */
    private static int bandColor(Bitmap bmp, int w, int y) {
        int first = bmp.getPixel(Math.round(w * 0.02f), y) | 0xFF000000;
        if (Math.max(Color.red(first), Math.max(Color.green(first), Color.blue(first))) > 80) return -1;
        for (int i = 2; i <= 98; i += 3) {
            if (i > 30 && i < 70) continue; // the drag handle is in the middle
            if (!same(bmp.getPixel(Math.round(w * i / 100f), y), first, 6)) return -1;
        }
        return first;
    }

    /** The white drag handle sits in the middle of the band. */
    private static boolean hasHandle(Bitmap bmp, int w, int from, int to) {
        for (int y = from; y < to; y++) {
            int c = bmp.getPixel(w / 2, y);
            if (Math.min(Color.red(c), Math.min(Color.green(c), Color.blue(c))) > 200) return true;
        }
        return false;
    }

    private static boolean same(int a, int b, int tol) {
        return Math.abs(Color.red(a) - Color.red(b)) <= tol && Math.abs(Color.green(a) - Color.green(b)) <= tol
                && Math.abs(Color.blue(a) - Color.blue(b)) <= tol;
    }
}
