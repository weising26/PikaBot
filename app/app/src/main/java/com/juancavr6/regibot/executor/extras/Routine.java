package com.juancavr6.regibot.executor.extras;

import android.graphics.Bitmap;
import android.util.Log;
import android.widget.Toast;

import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.executor.ActionLooper;
import com.juancavr6.regibot.executor.Gestures;
import com.juancavr6.regibot.ml.TextFinder;
import com.juancavr6.regibot.services.ActionService;

import java.util.Collections;

/** Shared plumbing for the extra routines. Runs on the ActionLooper worker thread. */
abstract class Routine {

    /** Thrown when the bot is paused or stopped mid-routine: stop at once, touch nothing more. */
    static class Abort extends Exception {
        Abort() {
            super("paused or stopped");
        }
    }

    protected final String tag;
    protected final ActionService service;
    protected final ActionLooper looper;
    protected final Gestures g;
    protected final TextFinder ocr;
    protected final ExtrasSettings s;

    Routine(String tag, ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        this.tag = tag;
        this.service = service;
        this.looper = looper;
        this.g = g;
        this.ocr = ocr;
        this.s = s;
    }

    protected void checkActive() throws Abort {
        if (!looper.isActive() || Thread.currentThread().isInterrupted()) throw new Abort();
    }

    /** Sleeps in small steps so a pause from the floating menu takes effect quickly. */
    protected void pause(long ms) throws Abort {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) {
            checkActive();
            try {
                Thread.sleep(Math.min(100, Math.max(1, end - System.currentTimeMillis())));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new Abort();
            }
        }
        checkActive();
    }

    protected Bitmap shot() throws Abort {
        checkActive();
        Bitmap b = g.capture();
        if (b == null) {
            Log.w(tag, "no screenshot");
            throw new Abort();
        }
        return b;
    }

    /** Reads the screen's text, first clearing any popup that is in the way (see {@link #clearPopup}). */
    protected TextFinder.Result read() throws Abort {
        return read(shot());
    }

    /** Reads this screenshot's text; if a popup was on it, clears it and reads a fresh screenshot. */
    protected TextFinder.Result read(Bitmap bmp) throws Abort {
        TextFinder.Result r = ocr.read(bmp);
        for (int i = 0; i < 3 && clearPopup(r); i++) {
            pause(1500);
            r = ocr.read(shot());
        }
        return r;
    }

    /**
     * Clears a popup that blocks the game: "You're going too fast!" (taps I'M A PASSENGER),
     * "Do you want to exit Pokémon GO?" (taps CANCEL, left by a back press on the map) and
     * similar notices listed in the "Popups" words setting. Returns true if it tapped something.
     */
    protected boolean clearPopup(TextFinder.Result r) throws Abort {
        TextFinder.Line passenger = r.findContaining(s.words(ExtrasSettings.TEXT_PASSENGER));
        if (passenger != null) {
            Log.i(tag, "going-too-fast popup: tapping " + passenger.raw);
            g.tap(passenger.box);
            return true;
        }
        if (r.contains(s.words(ExtrasSettings.TEXT_EXIT_GAME))) {
            TextFinder.Line cancel = r.findExact(s.words(ExtrasSettings.TEXT_CANCEL));
            Log.i(tag, "exit-game prompt: cancelling");
            if (cancel != null) g.tap(cancel.box);
            else g.back();
            return true;
        }
        if (isPhotoAlbum(r)) {
            Log.i(tag, "snapshot album: leaving it with the exit button (top left)");
            g.tapAt(PHOTO_EXIT_X, PHOTO_EXIT_Y);
            return true;
        }
        TextFinder.Line egg = luckyEggButton(r);
        if (egg != null) {
            Log.i(tag, "Lucky Egg popup: closing it with the X");
            g.tap(r.width * 0.5f, closeBelowEgg(egg, r.height));
            return true;
        }
        if (r.contains(java.util.Arrays.asList("REVIEW REMOTE TRADE", "REVIEW REMOTE"))) {
            // A friend's profile with a waiting remote trade first shows "Review Remote Trade
            // Request" over it (the profile, SEND GIFT included, still shows faintly behind).
            // Close it with the round X at the bottom middle (pad: 92% down, just above the
            // SEND GIFT / TRADE labels); never review or accept the trade.
            TextFinder.Line label = r.findExact(s.words(ExtrasSettings.TEXT_SEND_GIFT));
            float y = label != null ? label.box.centerY() - 0.02f * r.height : 0.921f * r.height;
            Log.i(tag, "remote trade request over the profile: closing it");
            g.tap(r.width * 0.5f, y);
            return true;
        }
        TextFinder.Line skip = r.findExact(s.words(ExtrasSettings.TEXT_POPUP_BUTTONS));
        if (skip != null) {
            Log.i(tag, "popup: tapping " + skip.raw);
            g.tap(skip.box);
            return true;
        }
        return false;
    }

    /**
     * The USE LUCKY EGG / USE A LUCKY EGG button itself (the whole line is the button text), on
     * XP popups such as a friendship level-up ("You and ... are now Ultra Friends! 75,000 XP")
     * or the raid XP screen. Never tapped: the X is just below it. The line "+75,000 XP IF YOU
     * USE A LUCKY EGG" above the button is not accepted, since the X measured from it would be
     * the button.
     */
    public static TextFinder.Line luckyEggButton(TextFinder.Result r) {
        return r.findExact(java.util.Arrays.asList("USE LUCKY EGG", "USE A LUCKY EGG"));
    }

    /** The exit button at the top left of a snapshot and the snapshot album (measured on the phone). */
    public static final float PHOTO_EXIT_X = 0.11f, PHOTO_EXIT_Y = 0.085f;

    /**
     * The snapshot album (a photo with SHARE, and the FEATURED / RECENT / FLAIR / MESSAGES tabs
     * below): back does not leave it, only the exit button at the top left does.
     */
    public static boolean isPhotoAlbum(TextFinder.Result r) {
        return r.findExact(java.util.Collections.singletonList("SHARE")) != null
                && r.contains(java.util.Arrays.asList("RECENTLY RECEIVED", "FEATURED", "FLAIR"));
    }

    /** The round X under the Lucky Egg button (F7: button 85.5% down, X 94%; raid XP screen: 84.3% and 93.8%). */
    public static float closeBelowEgg(TextFinder.Line egg, int height) {
        return Math.min(0.97f * height, egg.box.centerY() + 0.088f * height);
    }

    protected void tapSpot(ExtrasSettings.Anchor a) throws Abort {
        checkActive();
        ExtrasSettings.Spot sp = s.spot(a);
        if (!sp.marked) Log.i(tag, a.name() + " not marked yet, using the default spot");
        g.tapRel(sp.x, sp.y);
    }

    /** True if text naming this friend (or other profile text) is on screen. */
    protected static boolean shows(TextFinder.Result r, String text) {
        return text != null && !text.isEmpty() && r.findContaining(Collections.singletonList(text)) != null;
    }

    /** Presses back until the classifier sees the map again, clearing popups on the way. */
    protected boolean exitToMap() throws Abort {
        for (int i = 0; i < 8; i++) {
            Bitmap b = shot();
            if ("mapScreen".equals(looper.classifyScreen(b))) return true;
            if (clearPopup(ocr.read(b))) {
                pause(1500);
                continue;
            }
            g.back();
            pause(1500);
        }
        Log.w(tag, "could not get back to the map");
        return false;
    }

    protected void toast(final String text) {
        Log.i(tag, text);
        service.mainHandler.post(() -> Toast.makeText(service, text, Toast.LENGTH_SHORT).show());
    }

    // ---- Berries (gym feed screen and catch screen share the same berry list) ----

    protected static final String BERRIES = "BERRIES";
    protected static final String GOLDEN = "GOLDEN";
    protected static final String SILVER = "SILVER";

    /** A step that can be cut short by a pause. */
    protected interface Step {
        void run() throws Abort;
    }

    /** True if a Golden / Silver label sits on the same row as this line, or just above it. */
    protected static boolean nextToSpecial(TextFinder.Result r, TextFinder.Line l) {
        for (TextFinder.Line o : r.lines) {
            if (o == l || !(o.text.contains(GOLDEN) || o.text.contains(SILVER))) continue;
            float dy = (l.box.centerY() - o.box.centerY()) / r.height;
            boolean overlapX = o.box.right > l.box.left - 0.05f * r.width && o.box.left < l.box.right + 0.05f * r.width;
            if (overlapX && dy > -0.02f && dy < 0.05f) return true;
        }
        return false;
    }

    /** The number under the selected berry: a 1-4 digit line, x 0.55-0.75, y between cy0 and cy1; -1 if not read. */
    protected static int bottomCountIn(TextFinder.Result r, float cy0, float cy1) {
        // The band was measured on the phone; move it for this screen's shape.
        cy0 = com.juancavr6.regibot.utils.ScreenShape.adaptY(cy0, r.width, r.height) - 0.01f;
        cy1 = com.juancavr6.regibot.utils.ScreenShape.adaptY(cy1, r.width, r.height) + 0.01f;
        for (TextFinder.Line l : r.lines) {
            float cx = l.box.centerX() / r.width, cy = l.box.centerY() / r.height;
            if (cx < 0.55f || cx > 0.75f || cy < cy0 || cy > cy1) continue;
            if (l.text.matches("\\d{1,4}")) return Integer.parseInt(l.text);
        }
        return -1;
    }

    /**
     * Like {@link #bottomCountIn}, but when the full-screen read misses the number (single digits
     * on the small dark pill often are), zooms into the pill on a fresh screenshot and reads again.
     */
    protected int countUnderBerry(TextFinder.Result r, float cy0, float cy1) throws Abort {
        int n = bottomCountIn(r, cy0, cy1);
        if (n >= 0) return n;
        Bitmap bmp = shot();
        int w = bmp.getWidth(), h = bmp.getHeight();
        float y0 = com.juancavr6.regibot.utils.ScreenShape.adaptY(cy0, w, h) - 0.015f;
        float y1 = com.juancavr6.regibot.utils.ScreenShape.adaptY(cy1, w, h) + 0.015f;
        int x = (int) (0.52f * w), y = Math.max(0, (int) (y0 * h));
        int cw = (int) (0.26f * w), ch = Math.min(h - y, (int) ((y1 - y0) * h));
        if (cw <= 0 || ch <= 0) return -1;
        Bitmap crop = Bitmap.createBitmap(bmp, x, y, cw, ch);
        Bitmap big = Bitmap.createScaledBitmap(crop, cw * 3, ch * 3, true);
        TextFinder.Result z = ocr.read(big);
        for (TextFinder.Line l : z.lines) {
            String t = l.text.replace(" ", "");
            if (t.matches("\\d{1,4}")) {
                Log.d(tag, "count read zoomed in: " + t);
                return Integer.parseInt(t);
            }
        }
        return -1;
    }

    /**
     * Opens the berry list and taps the picture of this berry. Returns its count, confirmed:
     * the "xN" badge in the list must equal the number under the selected berry (read between
     * cy0 and cy1) once the list has closed. -1 if anything does not match, in which case
     * nothing is fed. Golden Razz and Silver Pinap are never picked.
     */
    /** Set by {@link #pickBerry}: true when the list opened but this berry was not in it (run out). */
    protected boolean lastPickNotListed;

    protected int pickBerry(String name, Step openList, float cy0, float cy1) throws Abort {
        lastPickNotListed = false;
        String want = TextFinder.normalise(name);
        if (want.isEmpty() || want.contains(GOLDEN) || want.contains(SILVER)) return -1;
        openList.run();
        pause(2000);
        TextFinder.Result r = read();
        if (r.findExact(Collections.singletonList(BERRIES)) == null) {
            Log.w(tag, "berry list did not open");
            return -1;
        }
        // Long names wrap ("GOLDEN RAZZ / BERRY"): match the line the name starts with.
        TextFinder.Line best = null;
        for (TextFinder.Line l : r.lines) {
            if (l.box.centerY() < 0.6f * r.height || l.text.length() < 4) continue;
            if (l.text.contains(GOLDEN) || l.text.contains(SILVER)) continue;
            if (!want.startsWith(l.text)) continue;
            if (nextToSpecial(r, l)) continue; // e.g. "PINAP" split off "SILVER PINAP"
            if (best == null || l.text.length() > best.text.length()) best = l;
        }
        if (best == null) {
            Log.i(tag, name + " not in the berry list");
            lastPickNotListed = true;
            g.back();
            pause(1000);
            return -1;
        }
        // The "x33" badge sits above-left of the name, at the picture's top-left corner.
        int listed = -1;
        for (TextFinder.Line l : r.lines) {
            if (!l.text.matches("X ?\\d{1,4}")) continue;
            float dx = Math.abs(l.box.centerX() - best.box.centerX()) / r.width;
            float dy = (best.box.top - l.box.centerY()) / r.height;
            if (dx < 0.15f && dy > 0f && dy < 0.09f) {
                listed = Integer.parseInt(l.text.replaceAll("\\D", ""));
                break;
            }
        }
        if (listed < 0) {
            Log.w(tag, "count of " + best.text + " not read; feeding nothing");
            g.back();
            pause(1000);
            return -1;
        }
        // Tap the picture (above the name), not the name.
        g.tap(best.box.centerX(), best.box.top - g.k() * 0.05f * r.height);
        pause(1800);
        TextFinder.Result after = read();
        if (after.findExact(Collections.singletonList(BERRIES)) != null) {
            Log.w(tag, "berry list still open; feeding nothing");
            g.back();
            pause(1000);
            return -1;
        }
        int shown = countUnderBerry(after, cy0, cy1);
        if (shown != listed) {
            Log.w(tag, "selected berry shows " + shown + ", " + best.text + " has " + listed + "; feeding nothing");
            return -1;
        }
        Log.i(tag, best.text + " selected (" + listed + ")");
        return listed;
    }

    /**
     * From the map: opens Research (binoculars) and its TODAY tab. The screen remembers the last
     * top tab, so it can open on GO PASS: then the RESEARCH tab at the top is tapped (or the
     * screen swiped across to it) first. True once TODAY has been tapped.
     */
    protected boolean openResearchToday() throws Abort {
        for (int i = 0; i < 6; i++) {
            Bitmap shot = shot();
            if ("mapScreen".equals(looper.classifyScreen(shot))) {
                tapSpot(ExtrasSettings.Anchor.RESEARCH);
                pause(2500);
                continue;
            }
            TextFinder.Result r = read(shot); // also clears "You're going too fast!" and the like
            TextFinder.Line today = r.findExact(s.words(ExtrasSettings.TEXT_TODAY));
            if (today != null && today.box.centerY() < 0.3f * r.height) {
                g.tap(today.box);
                pause(1500);
                return true;
            }
            // On the GO PASS tab: tap RESEARCH in the top tab row, else swipe right-to-left.
            TextFinder.Line research = null, goPass = null;
            for (TextFinder.Line l : r.lines) {
                if (l.box.centerY() > 0.15f * r.height) continue;
                for (String w : s.words(ExtrasSettings.TEXT_RESEARCH_TAB)) {
                    if (l.text.equals(TextFinder.normalise(w))) research = l;
                }
                if (l.text.equals("GO PASS")) goPass = l;
            }
            if (research != null) {
                Log.i(tag, "on GO Pass: tapping the RESEARCH tab");
                g.tap(research.box);
            } else if (goPass != null) {
                Log.i(tag, "on GO Pass: swiping across to Research");
                g.swipeAt(0.85f, 0.5f, 0.15f, 0.5f, 350);
            } else {
                Log.i(tag, "not on the map or Research yet; waiting");
            }
            pause(1800);
        }
        Log.w(tag, "Research › TODAY not found");
        return false;
    }
}
