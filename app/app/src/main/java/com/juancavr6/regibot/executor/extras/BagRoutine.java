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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Bag cleanup: discards items above the "keep" number set for them ("Potion=0, Great Ball=100").
 * Items not in the list are never touched.
 *
 * Seen on the phone: main menu → round ITEMS button (just below the word ITEMS) → a grid of
 * three columns. Each item shows its name, its count "x17" above the name on the left, and a
 * trash icon above the name on the right. The trash icon opens "Discard Potion?" with −, the
 * number and +: the number starts at 1, and one tap on "−" wraps it to the full count. So the
 * bot taps "−" once (full count N), then "−" keep more times (N − keep), reads the number to
 * check it is N − keep, and only then taps YES. If anything does not match, it taps NO.
 */
public class BagRoutine extends Routine {

    private long lastRun = 0;

    public BagRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("BagRoutine", service, looper, g, ocr, s);
    }

    public boolean isDue() {
        return s.bagEnabled() && !s.bagRules().isEmpty()
                && (lastRun == 0 || System.currentTimeMillis() - lastRun >= s.bagIntervalMs());
    }

    public void run() {
        lastRun = System.currentTimeMillis();
        try {
            clean();
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    private void clean() throws Abort {
        toast("RegiBot: bag cleanup");
        tapSpot(Anchor.MAIN_MENU);
        pause(1500);
        TextFinder.Result menu = read();
        TextFinder.Line items = menu.findExact(s.words(ExtrasSettings.TEXT_ITEMS));
        if (items != null) {
            // The word is a label; the button is the round icon below it.
            g.tap(items.box.centerX(), items.box.centerY() + 0.058f * menu.height);
        } else {
            tapSpot(Anchor.ITEMS_BUTTON);
        }
        pause(2000);

        Map<String, Integer> rules = s.bagRules();
        Set<String> done = new HashSet<>();
        int discarded = 0;
        String previousPage = null;
        for (int page = 0; page < 25 && done.size() < rules.size(); page++) {
            TextFinder.Result r = read();
            boolean acted = false;
            for (Map.Entry<String, Integer> rule : rules.entrySet()) {
                if (done.contains(rule.getKey())) continue;
                TextFinder.Line name = r.findExact(Collections.singletonList(rule.getKey()));
                if (name == null) continue;
                // Names near the top or bottom edge may have their count or trash icon cut off.
                float cy = name.box.centerY() / r.height;
                if (cy < 0.20f || cy > 0.88f) continue;
                done.add(rule.getKey());
                int count = countAbove(r, name);
                if (count >= 0 && count <= rule.getValue()) continue; // nothing over the limit
                if (discard(r, name, rule.getKey(), rule.getValue(), count)) discarded++;
                acted = true;
                break; // the grid moves after a discard: read the page again
            }
            if (acted) continue;

            String signature = r.lines.toString();
            if (signature.equals(previousPage)) break; // end of the list
            previousPage = signature;
            g.swipeAt(0.5f, 0.75f, 0.5f, 0.40f, 600);
            pause(1200);
        }

        exitToMap();
        toast("RegiBot: cleaned " + discarded + " item type(s)");
    }

    /** The count "x17" shown above the item name, to its left; -1 if none is read. */
    private static int countAbove(TextFinder.Result r, TextFinder.Line name) {
        int best = -1;
        float bestDist = Float.MAX_VALUE;
        for (TextFinder.Line l : r.lines) {
            String t = l.text.replace(" ", "");
            if (!t.matches("X?\\d{1,4}")) continue;
            float dy = (name.box.centerY() - l.box.centerY()) / r.height;
            float dx = Math.abs(l.box.centerX() - name.box.centerX()) / r.width;
            if (dy < 0.02f || dy > 0.08f || dx > 0.15f) continue;
            if (dy + dx < bestDist) {
                bestDist = dy + dx;
                best = Integer.parseInt(t.replace("X", ""));
            }
        }
        return best;
    }

    private boolean discard(TextFinder.Result r, TextFinder.Line name, String item, int keep, int count)
            throws Abort {
        // Trash icon: above the name, to its right.
        g.tap(name.box.centerX() + 0.10f * r.width, name.box.centerY() - g.k() * 0.118f * r.height);
        pause(1500);

        TextFinder.Result dialog = read();
        String title = TextFinder.normalise(firstWord(ExtrasSettings.TEXT_DISCARD_TITLE) + " " + item);
        boolean right = false;
        for (TextFinder.Line l : dialog.lines) if (l.text.equals(title)) right = true;
        if (!right) {
            // e.g. "Discard Super Potion?" when "Potion" was meant: never confirm another item.
            Log.w(tag, "discard window is not for " + item);
            cancel(dialog);
            return false;
        }

        int toDiscard;
        if (count > 0 && count - keep <= count / 2) {
            // A small amount (e.g. 3 of 205): count up from 1 with "+", not down from the top.
            toDiscard = count - keep;
            if (toDiscard <= 0) {
                cancel(read());
                return false;
            }
            for (int i = 1; i < toDiscard; i++) {
                tapSpot(Anchor.DISCARD_PLUS);
                pause(60);
            }
        } else {
            // From 1, one "−" wraps to the full count; then step down by the number to keep.
            tapSpot(Anchor.DISCARD_MINUS);
            pause(400);
            int full = readNumber(read());
            if (full <= 0 || (count > 0 && full != count)) {
                Log.w(tag, item + ": full count not read (" + full + ", bag shows " + count + ")");
                cancel(read());
                return false;
            }
            toDiscard = full - keep;
            if (toDiscard <= 0) {
                cancel(read());
                return false;
            }
            for (int i = 0; i < keep; i++) {
                tapSpot(Anchor.DISCARD_MINUS);
                pause(60);
            }
        }
        pause(500);

        TextFinder.Result check = read();
        int shown = readNumber(check);
        TextFinder.Line yes = check.findExact(s.words(ExtrasSettings.TEXT_DISCARD_CONFIRM));
        if (shown != toDiscard || yes == null) {
            Log.w(tag, item + ": window shows " + shown + ", expected " + toDiscard + "; not discarding");
            cancel(check);
            return false;
        }
        g.tap(yes.box);
        pause(1800);
        Log.i(tag, "discarded " + toDiscard + " " + item + ", kept " + keep);
        return true;
    }

    /** The number in the discard window (between − and +, just below the title). */
    private static int readNumber(TextFinder.Result r) {
        for (TextFinder.Line l : r.lines) {
            float cy = l.box.centerY() / r.height, cx = l.box.centerX() / r.width;
            if (cy < 0.40f || cy > 0.52f || cx < 0.35f || cx > 0.65f) continue;
            String t = l.text.replace(" ", "");
            if (t.matches("\\d{1,4}")) return Integer.parseInt(t);
        }
        return -1;
    }

    private void cancel(TextFinder.Result r) throws Abort {
        TextFinder.Line no = r.findExact(s.words(ExtrasSettings.TEXT_DISCARD_CANCEL));
        if (no != null) g.tap(no.box);
        else g.back();
        pause(1200);
    }

    private String firstWord(String key) {
        java.util.List<String> w = s.words(key);
        return w.isEmpty() ? "" : w.get(0);
    }
}
