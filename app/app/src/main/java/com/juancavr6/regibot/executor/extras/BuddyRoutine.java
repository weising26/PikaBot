package com.juancavr6.regibot.executor.extras;

import android.graphics.Bitmap;
import android.util.Log;
import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.controller.ExtrasSettings.Anchor;
import com.juancavr6.regibot.executor.ActionLooper;
import com.juancavr6.regibot.executor.Gestures;
import com.juancavr6.regibot.ml.TextFinder;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.utils.CrashLogger;
import java.util.Collections;

/**
 * Buddy hearts, from the user's recorded demo (Xiaomi 1280x2772):
 * map › tap the buddy next to the avatar › buddy menu with PLAY!, QUICK TREAT and Today's
 * activities (a row of hearts each: pink = earned).
 * - Treat: QUICK TREAT › berry list (same layout as the catch screen) › tap the berry's
 *   picture › flick it up to the buddy (the user's swipe 0.55,0.84 → 0.60,0.46). The list comes
 *   back about 5 s after the buddy eats; repeated while the berry count drops, up to the set
 *   number. Golden Razz / Silver Pinap never.
 * - Play: PLAY! › find the buddy on the green play screen (everything that isn't the green
 *   background) and rub its upper body like the user: short diagonal strokes, about 8 a
 *   second, in 3 s bursts, watching for the big red heart that pops up above the buddy for a
 *   second or two; up to 6 bursts, moving a little up and down between them.
 * - Snapshot: in play, the camera button (0.50, 0.92) › photo › close it at the top left.
 * Each part is skipped when its heart in Today's activities is already pink.
 */
public class BuddyRoutine extends Routine {

    private long lastRun = 0;

    public BuddyRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("BuddyRoutine", service, looper, g, ocr, s);
    }

    public boolean isDue() {
        return s.buddyEnabled() && (lastRun == 0 || System.currentTimeMillis() - lastRun >= s.buddyIntervalMs());
    }

    public void run() {
        lastRun = System.currentTimeMillis();
        try {
            hearts();
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    private void hearts() throws Abort {
        toast("PikaBot: buddy hearts");
        if (!exitToMap()) return;
        Bitmap menu = openBuddy();
        if (menu == null) return;
        TextFinder.Result r = read(menu);
        boolean treat = earned(menu, r, "GIVE YOUR BUDDY A TREAT", true);
        boolean play = earned(menu, r, "PLAY TOGETHER", false);
        boolean snap = earned(menu, r, "TAKE A SNAPSHOT", false);
        Log.i(tag, "hearts earned: treat " + treat + ", play " + play + ", snapshot " + snap);

        int fed = 0;
        if (!treat && s.buddyTreats() > 0) {
            TextFinder.Line quick = r.findContaining(Collections.singletonList("QUICK TREAT"));
            if (quick != null) {
                g.tap(quick.box);
                pause(2200);
                fed = feed();
            }
            exitToMap();
            if (!play || !snap) {
                menu = openBuddy();
                if (menu == null) return;
                r = read(menu);
            }
        }

        if (!play || !snap) {
            TextFinder.Line playBtn = null;
            for (TextFinder.Line l : r.lines) {
                if (l.text.startsWith("PLAY") && l.box.centerY() < 0.6f * r.height) { playBtn = l; break; }
            }
            if (playBtn == null) {
                Log.w(tag, "PLAY! not found");
            } else {
                g.tap(playBtn.box);
                pause(2000);
                if (!play) {
                    boolean hearted = rub();
                    if (!hearted) toast("PikaBot: buddy didn't react to rubbing");
                    pause(1500);
                }
                if (!snap) {
                    if (play) { waitForBuddy(); pause(500); }
                    g.tapAt(0.50f, 0.92f); // camera
                    pause(4000);
                    g.tapAt(0.11f, 0.085f); // close the photo (top left)
                    pause(2000);
                }
            }
        }
        exitToMap();
        toast("PikaBot: buddy done (" + fed + " treat(s)" + (play ? "" : ", played") + (snap ? "" : ", snapshot") + ")");
    }

    /** Taps the buddy on the map; returns the buddy menu screenshot, or null if it did not open. */
    private Bitmap openBuddy() throws Abort {
        tapSpot(Anchor.BUDDY);
        pause(2500);
        for (int i = 0; i < 3; i++) {
            Bitmap b = shot();
            TextFinder.Result r = read(b);
            if (r.findContaining(Collections.singletonList("QUICK TREAT")) != null) return b;
            pause(1200);
        }
        Log.w(tag, "buddy menu did not open; mark the Buddy spot if your buddy icon is elsewhere");
        exitToMap();
        return null;
    }

    /** True if the heart(s) after this activity are pink (for a treat: the last of its three). */
    private static boolean earned(Bitmap b, TextFinder.Result r, String row, boolean three) {
        TextFinder.Line l = r.findContaining(Collections.singletonList(row));
        if (l == null) return false;
        int w = b.getWidth(), h = b.getHeight();
        float x0 = three ? 0.86f : 0.70f, x1 = three ? 0.92f : 0.76f;
        int cy = (int) l.box.centerY(), dy = (int) (0.009f * h);
        int pink = 0, n = 0;
        for (int y = Math.max(0, cy - dy); y < Math.min(h, cy + dy); y += 2) {
            for (int x = (int) (x0 * w); x < (int) (x1 * w); x += 2) {
                int p = b.getPixel(x, y);
                int rr = (p >> 16) & 0xff, gg = (p >> 8) & 0xff, bb = p & 0xff;
                n++;
                if (rr > 200 && gg < 120 && bb < 160) pink++;
            }
        }
        return n > 0 && pink > 0.12f * n;
    }

    /** The play screen takes a few seconds to show the buddy: waits (up to ~10 s) until it's there. */
    private Bitmap waitForBuddy() throws Abort {
        Bitmap b = shot();
        float[] box = findBuddy(b);
        for (int i = 0; i < 12 && (box == null || box[2] - box[1] < 0.05f); i++) {
            pause(800);
            b = shot();
            box = findBuddy(b);
        }
        if (box == null || box[2] - box[1] < 0.05f) Log.w(tag, "buddy did not show on the play screen");
        return b;
    }

    /** Rubs the buddy in short bursts until the big red heart shows; true if it did. */
    private boolean rub() throws Abort {
        Bitmap b = waitForBuddy();
        float[] box = findBuddy(b);
        int base = redHeart(b);
        float cx = 0.5f, cy = 0.56f, dx = 0.06f, dy = 0.03f;
        if (box != null) {
            float top = box[1], bottom = box[2], height = bottom - top;
            cx = box[0];
            cy = height < 0.08f ? bottom - 0.10f : top + 0.3f * height;
            if (height < 0.15f) { dx = 0.04f; dy = 0.02f; }
            Log.i(tag, String.format("buddy at x %.2f, y %.2f-%.2f; rubbing at %.2f,%.2f", cx, top, bottom, cx, cy));
        } else {
            Log.w(tag, "buddy not found on the play screen; rubbing the middle");
        }
        // Buddies stand in different places and the finder can be fooled (wide arms, another
        // background), so after the found spot it also rubs the middle and around it.
        float[][] spots = {
                {cx, cy}, {cx, cy + 0.05f}, {0.50f, 0.55f}, {0.50f, 0.47f}, {0.50f, 0.63f},
                {0.38f, 0.55f}, {0.62f, 0.55f}, {cx, cy - 0.05f}};
        for (int i = 0; i < spots.length; i++) {
            float x = Math.max(0.20f, Math.min(0.80f, spots[i][0]));
            float y = Math.max(0.35f, Math.min(0.78f, spots[i][1]));
            float rx = i < 2 ? dx : 0.08f, ry = i < 2 ? dy : 0.04f;
            // The heart only shows for a second or two, so watch the screen while rubbing.
            g.rubRelAsync(x, y, rx, ry, 24, 3000);
            long end = System.currentTimeMillis() + 4000;
            int most = 0;
            while (System.currentTimeMillis() < end) {
                int red = redHeart(shot());
                most = Math.max(most, red);
                if (red > base + 25) {
                    Log.i(tag, "rub " + (i + 1) + String.format(" at %.2f,%.2f", x, y) + ": buddy heart shown");
                    pause(Math.max(0, end - System.currentTimeMillis()));
                    return true;
                }
                pause(250);
            }
            Log.i(tag, "rub " + (i + 1) + String.format(" at %.2f,%.2f", x, y) + ": no heart (red " + base + " -> " + most + ")");
        }
        return false;
    }

    /**
     * The buddy on the play screen: the rows between 30% and 82% down whose pixels aren't the
     * light green background. Returns {centre x, top, bottom} as screen fractions, or null.
     */
    private static float[] findBuddy(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), step = Math.max(4, w / 160);
        int y0 = (int) (0.30f * h), y1 = (int) (0.82f * h), rows = (y1 - y0) / step + 1;
        int[] minX = new int[rows], maxX = new int[rows], cnt = new int[rows];
        float[] hsv = new float[3];
        for (int i = 0; i < rows; i++) {
            int y = Math.min(h - 1, y0 + i * step);
            minX[i] = w; maxX[i] = -1;
            for (int x = (int) (0.15f * w); x < (int) (0.85f * w); x += step) {
                android.graphics.Color.colorToHSV(b.getPixel(x, y), hsv);
                boolean bg = hsv[0] > 54 && hsv[0] < 144 && hsv[2] > 0.70f && hsv[1] < 0.65f;
                if (!bg) { cnt[i]++; minX[i] = Math.min(minX[i], x); maxX[i] = Math.max(maxX[i], x); }
            }
        }
        // Longest run of rows with something in them (a gap of up to 2 rows is allowed).
        int bestS = -1, bestE = -1, runS = -1, lastHit = -10;
        for (int i = 0; i < rows; i++) {
            if (cnt[i] < 3) continue;
            if (i - lastHit > 3) runS = i;
            lastHit = i;
            if (bestS < 0 || i - runS > bestE - bestS) { bestS = runS; bestE = i; }
        }
        if (bestS < 0) return null;
        int at = Math.min(bestE, bestS + (int) (0.3f * (bestE - bestS)));
        while (at < bestE && cnt[at] < 3) at++;
        float cx = (minX[at] + maxX[at]) / 2f / w;
        return new float[]{Math.max(0.3f, Math.min(0.7f, cx)), (y0 + bestS * step) / (float) h, (y0 + bestE * step) / (float) h};
    }

    /** Bright red pixels where the buddy's heart pops up (above it). */
    private static int redHeart(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), n = 0;
        for (int y = (int) (0.15f * h); y < (int) (0.48f * h); y += 6) {
            for (int x = (int) (0.30f * w); x < (int) (0.76f * w); x += 6) {
                int p = b.getPixel(x, y);
                int rr = (p >> 16) & 0xff, gg = (p >> 8) & 0xff, bb = p & 0xff;
                if (rr > 200 && gg < 110 && bb < 140 && rr - gg > 120) n++;
            }
        }
        return n;
    }

    /** Feeds the chosen berry up to the set number; stops when its count stops dropping. */
    private int feed() throws Abort {
        String want = TextFinder.normalise(s.buddyBerry());
        if (want.contains(GOLDEN) || want.contains(SILVER) || want.isEmpty()) {
            toast("PikaBot: buddy berry not allowed (" + s.buddyBerry() + ")");
            return 0;
        }
        int fed = 0, last = -1;
        for (int i = 0; i < s.buddyTreats() + 1; i++) {
            // After a berry the buddy eats for a few seconds; the berry list comes back after ~5 s.
            TextFinder.Result r = null;
            TextFinder.Line label = null;
            for (int wait = 0; wait < 6 && label == null; wait++) {
                if (wait > 0) pause(1500);
                r = read();
                for (TextFinder.Line l : r.lines) {
                    if (l.text.equals(want) && !nextToSpecial(r, l)) label = l;
                }
            }
            if (label == null) {
                Log.w(tag, s.buddyBerry() + " not in the berry list");
                break;
            }
            int count = badgeAbove(r, label);
            if (last >= 0 && count >= last) {
                Log.i(tag, "count did not drop (" + last + " -> " + count + "): buddy is full");
                fed--;
                break;
            }
            last = count;
            if (fed >= s.buddyTreats()) break;
            g.tap(label.box.centerX(), label.box.centerY() - g.k() * 0.065f * r.height);
            pause(1000);
            g.swipeAt(0.55f, 0.84f, 0.60f, 0.46f, 220);
            pause(3000);
            fed++;
        }
        fed = Math.max(fed, 0);
        Log.i(tag, "fed " + fed + " " + s.buddyBerry());
        return fed;
    }

    /** The "x104" badge just above a berry label; -1 if not read. */
    private static int badgeAbove(TextFinder.Result r, TextFinder.Line label) {
        for (TextFinder.Line l : r.lines) {
            String t = l.text.replace(" ", "");
            if (!t.matches("X?\\d{1,4}")) continue;
            float dy = (label.box.centerY() - l.box.centerY()) / r.height;
            float dx = Math.abs(l.box.centerX() - label.box.centerX()) / r.width;
            if (dy > 0.01f && dy < 0.06f && dx < 0.2f) return Integer.parseInt(t.replace("X", ""));
        }
        return -1;
    }
}
