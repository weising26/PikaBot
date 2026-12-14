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
 * - Play: PLAY! › rub the buddy like the user: short diagonal strokes over its middle
 *   (0.46,0.58 ↔ 0.58,0.52), about 8 a second for 6 s; twice if the heart did not turn pink.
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
                pause(3500);
                if (!play) {
                    // Pet the buddy like the user: short diagonal strokes over its middle.
                    g.rubRel(0.52f, 0.55f, 0.06f, 0.03f, 48, 6000);
                    pause(2500);
                    g.rubRel(0.52f, 0.55f, 0.06f, 0.03f, 48, 6000);
                    pause(2500);
                }
                if (!snap) {
                    g.tapRel(0.50f, 0.92f); // camera
                    pause(4000);
                    g.tapRel(0.11f, 0.085f); // close the photo (top left)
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
            g.tap(label.box.centerX(), label.box.centerY() - 0.065f * r.height);
            pause(1000);
            g.swipeRel(0.55f, 0.84f, 0.60f, 0.46f, 220);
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
