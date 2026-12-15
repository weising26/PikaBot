package com.juancavr6.regibot.executor.extras;

import android.graphics.Bitmap;
import android.util.Log;

import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.executor.ActionLooper;
import com.juancavr6.regibot.executor.Gestures;
import com.juancavr6.regibot.ml.TextFinder;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.utils.CrashLogger;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Reward catching, started from the battle button (never on its own): claims the rewards on
 * screen (CLAIM ALL, e.g. the GO Pass list) and then, on every encounter, feeds a berry before
 * each throw - Pinap first, then Razz, then Nanab; never Golden Razz or Silver Pinap. The normal
 * loop does the throwing. Ends after a while with no encounter, or from "Stop battle".
 */
public class RewardCatchRoutine extends Routine {

    /** Berry order for reward encounters (Pinap gives double candy). */
    private static final List<String> BERRY_ORDER = Arrays.asList("Pinap Berry", "Razz Berry", "Nanab Berry");
    /** Ends the mode after this long without an encounter screen. */
    private static final long IDLE_END_MS = 90_000;

    /** Berry button on the catch screen (bottom left) and where the selected berry's count sits. */
    private static final float BERRY_BTN_X = 0.125f, BERRY_BTN_Y = 0.904f;
    private static final float COUNT_Y0 = 0.935f, COUNT_Y1 = 0.995f;
    private static final float FEED_X = 0.5f, FEED_Y = 0.93f; // the user taps 0.42-0.45, 0.96-0.97

    private volatile boolean active;
    private long lastEncounter;
    /** Reward Pokémon still waiting after the current one (from the card's "You have N Pokémon left"); -1 = unknown. */
    private int leftAfterThis = -1;
    private boolean fedForThisThrow;
    /** Berries in BERRY_ORDER found missing this run, by index; skipped from then on. */
    private final boolean[] outOf = new boolean[BERRY_ORDER.size()];
    private int caughtThrows, fed;

    RewardCatchRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("RewardCatch", service, looper, g, ocr, s);
    }

    public boolean isActive() {
        return active;
    }

    public void stop() {
        if (active) toast("PikaBot: reward catching stopped (" + fed + " berries fed)");
        active = false;
        researchMode = false;
    }

    /** Today's research: claim every CLAIM REWARD on Research › TODAY and catch what appears. */
    private volatile boolean researchMode;
    private long lastReopen;
    private int emptyTodayReads;

    /** Opens Research › TODAY (from the map, switching off GO PASS if needed) and starts claiming. */
    public void startResearch() {
        Arrays.fill(outOf, false);
        fed = 0;
        caughtThrows = 0;
        fedForThisThrow = false;
        leftAfterThis = -1;
        emptyTodayReads = 0;
        lastEncounter = System.currentTimeMillis();
        lastReopen = System.currentTimeMillis();
        researchMode = true;
        active = true;
        toast("PikaBot: Today's research (Pinap first)");
        try {
            if (!openResearchToday()) {
                stop();
                return;
            }
            onScreen(shot());
        } catch (Abort a) {
            active = false;
            researchMode = false;
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    /** One catch that is already on screen (a gift's medal): Pinap first, ends after it. */
    public void startSingle() {
        Arrays.fill(outOf, false);
        fed = 0;
        caughtThrows = 0;
        fedForThisThrow = false;
        lastEncounter = System.currentTimeMillis();
        leftAfterThis = 0;
        researchMode = false;
        active = true;
        Log.i(tag, "catching one Pokémon (Pinap first)");
    }

    /** Claims what is on screen and switches the mode on. */
    public void start() {
        Arrays.fill(outOf, false);
        fed = 0;
        caughtThrows = 0;
        fedForThisThrow = false;
        lastEncounter = System.currentTimeMillis();
        leftAfterThis = -1;
        active = true;
        toast("PikaBot: catching rewards (Pinap first)");
        try {
            TextFinder.Result r = read();
            TextFinder.Line claim = r.findExact(s.words(ExtrasSettings.TEXT_CLAIM_ALL));
            if (claim == null) claim = r.findContaining(s.words(ExtrasSettings.TEXT_CLAIM_ALL));
            if (claim != null) {
                Log.i(tag, "tapping " + claim.raw);
                g.tap(claim.box);
                pause(2500);
            } else {
                Log.i(tag, "no CLAIM ALL on screen; waiting for encounters");
            }
        } catch (Abort a) {
            active = false;
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    /** On the catch screen, before the loop's throw: feeds one berry if none is on yet. */
    public void beforeThrow() {
        if (!active) return;
        lastEncounter = System.currentTimeMillis();
        if (fedForThisThrow) return;
        fedForThisThrow = true; // one try per throw, whatever happens
        try {
            for (int i = 0; i < BERRY_ORDER.size(); i++) {
                if (outOf[i]) continue;
                int count = pickBerry(BERRY_ORDER.get(i), () -> g.tapAt(BERRY_BTN_X, BERRY_BTN_Y), COUNT_Y0, COUNT_Y1);
                if (count < 0) {
                    // Make sure the list is closed whatever went wrong.
                    if (read().findExact(Collections.singletonList(BERRIES)) != null) {
                        g.back();
                        pause(1000);
                    }
                    if (lastPickNotListed) {
                        outOf[i] = true; // this berry has run out: try the next one
                        continue;
                    }
                    // The list did not open or the pick did not take: a missed throw leaves the
                    // berry on, and then no other can be fed. Throw with the one that is on.
                    Log.i(tag, "no berry picked (one is probably still on); throwing");
                    return;
                }
                g.tapAt(FEED_X, FEED_Y);
                pause(2200);
                int now = countUnderBerry(read(), COUNT_Y0, COUNT_Y1);
                // After a feed the ball comes back and its own count shows in the same spot.
                if (now != count) {
                    fed++;
                    Log.i(tag, BERRY_ORDER.get(i) + " fed (" + count + " -> " + now + ")");
                    if (count <= 1) outOf[i] = true;
                } else {
                    Log.w(tag, BERRY_ORDER.get(i) + " count did not change; not fed");
                }
                return;
            }
            Log.i(tag, "no Pinap, Razz or Nanab Berry left; throwing without a berry");
        } catch (Abort a) {
            // paused: the loop stops too
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "feeding failed", e);
        }
    }

    /** Called after the loop threw a ball: the next throw gets a new berry. */
    public void afterThrow() {
        if (!active) return;
        caughtThrows++;
        fedForThisThrow = false;
    }

    /** On the map while active: ends the mode after a while with no encounter. True = skip the map tasks. */
    public boolean onMap() {
        if (!active) return false;
        if (researchMode && System.currentTimeMillis() - lastReopen > 4000) {
            // A catch from Research can land back on the map: go back to TODAY for the next claim.
            lastReopen = System.currentTimeMillis();
            try {
                if (!openResearchToday()) stop();
            } catch (Abort a) {
                return true;
            }
            return true;
        }
        if (System.currentTimeMillis() - lastEncounter > IDLE_END_MS) {
            active = false;
            toast("PikaBot: no more reward encounters; " + fed + " berries fed, " + caughtThrows + " throws");
            return false;
        }
        return true;
    }

    /**
     * On any screen but the catch screen while active: taps START ENCOUNTER on the "A Pokémon
     * has appeared!" card (never LATER), or a continue button (CLAIM ALL, the XP screen's OK...).
     * True if it tapped something; the loop then skips its own action for this screenshot.
     */
    public boolean onScreen(Bitmap bmp) {
        if (!active) return false;
        try {
            TextFinder.Result r = read(bmp);
            TextFinder.Line start = r.findExact(s.words(ExtrasSettings.TEXT_START_ENCOUNTER));
            if (start == null) start = r.findContaining(s.words(ExtrasSettings.TEXT_START_ENCOUNTER));
            if (start != null) {
                int left = leftOnCard(r);
                leftAfterThis = left > 0 ? left - 1 : -1;
                Log.i(tag, "next reward Pokémon (" + left + " left): tapping " + start.raw);
                g.tap(start.box);
                lastEncounter = System.currentTimeMillis();
                fedForThisThrow = false;
                pause(3000);
                return true;
            }
            TextFinder.Line b = null;
            if (researchMode) {
                // The field research slots, top to bottom, above DAILY ACTIVITIES. The first
                // ones are rewards the player saves: skip that many, claim from the next one.
                float limit = r.height;
                TextFinder.Line daily = r.findContaining(s.words(ExtrasSettings.TEXT_DAILY_ACTIVITIES));
                if (daily != null) limit = daily.box.top;
                List<TextFinder.Line> claims = new java.util.ArrayList<>();
                for (String w : s.words(ExtrasSettings.TEXT_CLAIM_REWARD)) {
                    for (TextFinder.Line l : r.lines) {
                        if (l.text.equals(TextFinder.normalise(w)) && l.box.top < limit) claims.add(l);
                    }
                }
                claims.sort((x, y) -> Float.compare(x.box.top, y.box.top));
                int keep = s.researchKeep();
                boolean onToday = r.findExact(s.words(ExtrasSettings.TEXT_TODAY)) != null;
                if (onToday && claims.size() > keep) b = claims.get(keep);
                else if (!onToday && !claims.isEmpty()) b = claims.get(0); // e.g. a popup's own claim
                if (b != null) {
                    emptyTodayReads = 0;
                    lastEncounter = System.currentTimeMillis();
                    fedForThisThrow = false;
                    leftAfterThis = -1;
                } else {
                    TextFinder.Line today = r.findExact(s.words(ExtrasSettings.TEXT_TODAY));
                    if (today != null && today.box.centerY() < 0.3f * r.height
                            && r.findExact(s.words(ExtrasSettings.TEXT_DISMISS)) == null) {
                        // On TODAY with nothing to claim: done after two reads in a row.
                        if (++emptyTodayReads >= 2) {
                            active = false;
                            researchMode = false;
                            toast("PikaBot: Today's research claimed; " + fed + " berries fed, " + caughtThrows + " throws");
                            g.back();
                            return true;
                        }
                        pause(1500);
                        return true;
                    }
                }
            } else {
                b = r.findExact(s.words(ExtrasSettings.TEXT_CLAIM_ALL));
            }
            if (b == null) b = r.findExact(s.words(ExtrasSettings.TEXT_DISMISS));
            if (b == null) return false;
            Log.i(tag, "tapping " + b.raw);
            g.tap(b.box);
            pause(1500);
            // The XP screen's OK after the last reward Pokémon: nothing more to catch.
            if (leftAfterThis == 0 && r.contains(Collections.singletonList("XP"))) {
                active = false;
                toast("PikaBot: all reward Pokémon caught; " + fed + " berries fed, " + caughtThrows + " throws");
            }
            return true;
        } catch (Abort a) {
            return true;
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            return false;
        }
    }

    /** N from "You have N Pokémon left to catch." on the card; -1 if not read. */
    private static int leftOnCard(TextFinder.Result r) {
        java.util.regex.Pattern p = java.util.regex.Pattern.compile("HAVE (\\d+)");
        for (TextFinder.Line l : r.lines) {
            java.util.regex.Matcher m = p.matcher(l.text);
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        return -1;
    }
}
