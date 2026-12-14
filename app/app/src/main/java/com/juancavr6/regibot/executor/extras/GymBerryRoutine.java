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
import com.juancavr6.regibot.utils.ScreenColors;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Feeds berries to your gym defenders, wherever the gyms are, at most once per interval.
 *
 * Seen on the phone: map → Research (binoculars) → TODAY → scroll to "Pokémon in Gyms", which
 * lists your defenders by name, each with a heart (pink = motivated, dark = needs berries).
 * Tapping a name opens that gym remotely; tapping a Pokémon there opens the feed screen, with
 * the Pokémon's name at the top, its heart under the CP and a berry ready at the bottom.
 * Swiping sideways moves through all the gym's defenders (other players' too): the bot feeds
 * each one up to the set number of berries, then swipes to the next, until the first comes
 * round again. The berry list (bottom left) names each berry; the bot picks Razz, then Pinap,
 * then Nanab, and taps the berry to feed it. Back returns to the top of Today, so it scrolls down again.
 *
 * A gym with a raid on can't be fed: tapping the defender then opens its own page ("Raid in
 * progress!"), so the bot goes back and tries the next defender in the list.
 *
 * Game limits (from the user): a Pokémon takes at most 10 berries, and at most 10 Pokémon can
 * be fed, in any 30 minutes. The bot never feeds Golden Razz Berries: it only feeds the berry
 * chosen by name, and stops if that berry is not in the list.
 */
public class GymBerryRoutine extends Routine {

    private static final long WINDOW_MS = 30 * 60_000L;
    private static final int MAX_POKEMON_PER_WINDOW = 10, MAX_BERRIES_PER_POKEMON = 10;

    private long lastRun = 0;
    /** When each Pokémon was fed, and when each berry was given, within the last 30 minutes. */
    private final List<Long> fedTimes = new ArrayList<>();
    private final Map<String, List<Long>> berryTimes = new HashMap<>();
    private boolean berryMissing;

    public GymBerryRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("GymBerryRoutine", service, looper, g, ocr, s);
    }

    public boolean isDue() {
        return s.gymEnabled() && (lastRun == 0 || System.currentTimeMillis() - lastRun >= s.gymIntervalMs());
    }

    public void run() {
        lastRun = System.currentTimeMillis();
        try {
            feedAll();
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    /**
     * From the red battle button, with a gym open (its overview or a defender's feed screen):
     * up to 10 berries to each defender, swiping to the next, up to 6 (a full gym), like the
     * user's own run. The berry is picked from the user's list (Razz, Pinap, Nanab) and
     * confirmed first, so a Golden Razz or Silver Pinap is never tapped.
     */
    public void runHere() {
        try {
            feedThisGym();
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    private void feedThisGym() throws Abort {
        if (s.gymBerryList().isEmpty()) {
            toast("PikaBot: no gym berries set (Golden Razz and Silver Pinap are never used)");
            return;
        }
        berryMissing = false;
        TextFinder.Result r = read();
        if (shows(r, "RAID IN PROGRESS") || shows(r, "ONCE THE RAID IS OVER")) {
            toast("PikaBot: this gym has a raid on; it can't be fed now");
            return;
        }
        if (r.topLineIn(0.045f, 0.08f) == null || bottomCount(r) < 0 && !hasBerryButton(r)) {
            // The gym overview: open the first defender (just under its CP label).
            TextFinder.Line cp = null;
            for (TextFinder.Line l : r.lines) {
                if (l.text.matches("CP ?\\d{2,5}")) {
                    cp = l;
                    break;
                }
            }
            if (cp == null) {
                toast("PikaBot: open a gym first, then start Feed berries in this gym");
                return;
            }
            g.tap(cp.box.centerX(), cp.box.centerY() + g.k() * 0.07f * r.height);
            pause(2500);
        }
        toast("PikaBot: feeding this gym");
        String first = null;
        int fed = 0, count = -1;
        for (int i = 0; i < 6 && !berryMissing; i++) {
            TextFinder.Result now = read();
            TextFinder.Line title = now.topLineIn(0.045f, 0.08f);
            if (title == null) {
                Log.w(tag, "no defender name on the feed screen");
                break;
            }
            if (first == null) first = title.text;
            else if (sameName(title.text, first)) break; // back at the first defender
            int[] left = {count};
            if (feedFast(title.text, 10, left) > 0) fed++;
            count = left[0];
            if (i < 5) {
                // Swipe line from the user's Automate flow (72%,56% to 12%,61%).
                g.swipeAt(0.721f, 0.559f, 0.12f, 0.607f, 300);
                pause(1500);
            }
        }
        toast(berryMissing ? "PikaBot: gym berries ran out or were not confirmed; fed " + fed
                : "PikaBot: fed " + fed + " defender(s) in this gym");
    }

    /** The berry button (bottom left) of a feed screen: its number under the berry, or the X. */
    private boolean hasBerryButton(TextFinder.Result r) throws Abort {
        return countUnderBerry(r, 0.80f, 0.95f) >= 0;
    }

    /**
     * Feeds the defender on screen, about one berry every 1.7 s like the user: tap, read the
     * number under the berry, tap again. {@code count[0]} carries the selected berry's count
     * between defenders (-1: not confirmed yet). The berry is (re)picked and confirmed whenever
     * the number isn't the one expected, so a berry the game switched to by itself (e.g. Golden
     * Razz once Razz runs out) is never fed. Stops at {@code max}, or when two taps in a row
     * don't lower the count (the defender is full).
     */
    private int feedFast(String name, int max, int[] count) throws Abort {
        List<String> berries = s.gymBerryList();
        int bi = 0, given = 0, stuck = 0;
        ExtrasSettings.Spot berry = s.spot(Anchor.BERRY_THROW);
        while (given < max) {
            if (count[0] <= 0) {
                count[0] = -1;
                while (bi < berries.size() && count[0] <= 0) count[0] = chooseBerry(berries.get(bi++));
                if (count[0] <= 0) {
                    berryMissing = true;
                    break;
                }
            }
            g.tapRel(berry.x, berry.y);
            pause(1700);
            TextFinder.Result r = read();
            if (r.findExact(Collections.singletonList(BERRIES)) != null) {
                Log.w(tag, "berry list is open; not tapping");
                g.back();
                pause(800);
                count[0] = -1;
                continue;
            }
            int now = bottomCount(r);
            if (now < 0) { // the number hides for a moment after a feed
                pause(600);
                now = bottomCount(read());
            }
            if (now == count[0] - 1 || now < 0) {
                given++;
                stuck = 0;
                count[0] = now < 0 ? count[0] - 1 : now;
            } else if (now == count[0]) {
                if (++stuck >= 2) {
                    Log.i(tag, name + " takes no more berries");
                    break;
                }
            } else {
                // Not the berry we picked (the game switched berry): confirm one again.
                Log.w(tag, "berry count " + count[0] + " -> " + now + "; checking the berry again");
                count[0] = -1;
                bi = 0;
            }
        }
        Log.i(tag, "fed " + given + " berr(ies) to " + name);
        return given;
    }

    private void feedAll() throws Abort {
        if (s.gymBerryList().isEmpty()) {
            toast("PikaBot: no gym berries set (Golden Razz and Silver Pinap are never used)");
            return;
        }
        prune();
        if (fedTimes.size() >= MAX_POKEMON_PER_WINDOW) {
            Log.i(tag, "10 Pokémon fed in the last 30 minutes; waiting");
            return;
        }
        toast("PikaBot: gym berries");
        berryMissing = false;
        Set<String> done = new HashSet<>();
        int fed = 0;
        for (int round = 0; round < s.gymDefenders() && !berryMissing
                && fedTimes.size() < MAX_POKEMON_PER_WINDOW; round++) {
            TextFinder.Result today = openGymsCard();
            if (today == null) break;
            Defender next = null;
            for (Defender d : defenders(today)) {
                if (done.contains(d.name)) continue;
                done.add(d.name);
                // Fed whatever the heart shows, up to the limits, like the user's Automate flow.
                Log.d(tag, d.name + " heart " + smallHeart(d));
                if (berriesLeft(d.name) <= 0) continue; // had its 10 berries
                next = d;
                break;
            }
            if (next == null) break;
            if (feed(next)) {
                fed++;
                fedTimes.add(System.currentTimeMillis());
            }
            backToToday();
        }
        exitToMap();
        toast(berryMissing ? "RegiBot: gym berries ran out or were not confirmed; fed nothing more"
                : "RegiBot: fed " + fed + " defender(s)");
    }

    private void prune() {
        long cut = System.currentTimeMillis() - WINDOW_MS;
        while (!fedTimes.isEmpty() && fedTimes.get(0) < cut) fedTimes.remove(0);
        for (Iterator<List<Long>> it = berryTimes.values().iterator(); it.hasNext(); ) {
            List<Long> t = it.next();
            while (!t.isEmpty() && t.get(0) < cut) t.remove(0);
            if (t.isEmpty()) it.remove();
        }
    }

    private int berriesLeft(String name) {
        List<Long> t = berryTimes.get(name);
        return MAX_BERRIES_PER_POKEMON - (t == null ? 0 : t.size());
    }

    /** A defender listed under "Pokémon in Gyms": its name line on the Today screen. */
    private static class Defender {
        final String name;
        final TextFinder.Line line;
        final Bitmap screen;

        Defender(String name, TextFinder.Line line, Bitmap screen) {
            this.name = name;
            this.line = line;
            this.screen = screen;
        }
    }

    private Bitmap todayShot;

    /** Presses back until the Today screen (or the map) shows; back from a gym lands on Today. */
    private void backToToday() throws Abort {
        for (int i = 0; i < 4; i++) {
            Bitmap b = shot();
            if ("mapScreen".equals(looper.classifyScreen(b))) return;
            if (read(b).findExact(s.words(ExtrasSettings.TEXT_TODAY)) != null) return;
            g.back();
            pause(1800);
        }
    }

    /** Opens Research › TODAY if on the map, then scrolls to the "Pokémon in Gyms" card. */
    private TextFinder.Result openGymsCard() throws Abort {
        if ("mapScreen".equals(looper.classifyScreen(shot()))) {
            if (!openResearchToday()) return null;
        }
        for (int i = 0; i < 5; i++) {
            todayShot = shot();
            TextFinder.Result r = read(todayShot);
            TextFinder.Line heading = r.findContaining(s.words(ExtrasSettings.TEXT_GYMS));
            if (heading != null) {
                float y = heading.box.centerY() / r.height;
                if (y < 0.70f) return r;
            }
            g.swipeAt(0.5f, 0.75f, 0.5f, 0.45f, 600);
            pause(1200);
        }
        Log.w(tag, "Pokémon in Gyms not found");
        return null;
    }

    /** Defender names under the gyms heading (not the timers below them). */
    private List<Defender> defenders(TextFinder.Result r) {
        List<Defender> out = new ArrayList<>();
        TextFinder.Line heading = r.findContaining(s.words(ExtrasSettings.TEXT_GYMS));
        if (heading == null) return out;
        float top = heading.box.bottom, bottom = heading.box.bottom + g.k() * 0.16f * r.height;
        for (TextFinder.Line l : r.lines) {
            float cy = l.box.centerY();
            if (cy <= top || cy >= bottom) continue;
            if (l.text.length() < 3 || l.text.matches(".*\\d.*")) continue; // timers
            out.add(new Defender(l.text, l, todayShot));
        }
        return out;
    }

    /** Fill of the small heart above a defender's name on the Today screen. */
    private static float smallHeart(Defender d) {
        int w = d.screen.getWidth(), h = d.screen.getHeight();
        float cx = d.line.box.centerX() - 0.081f * w, cy = d.line.box.centerY() - 0.078f * h;
        float r = 0.025f * w;
        return ScreenColors.heartFill(d.screen, (int) (cx - r), (int) (cy - r), (int) (cx + r), (int) (cy + r));
    }

    private boolean feed(Defender d) throws Abort {
        Log.i(tag, "feeding " + d.name);
        g.tap(d.line.box);
        pause(3500);

        // Gym overview: tap any defender (just under a CP label) to open the feed screen.
        TextFinder.Result gym = read();
        // A gym with a raid on can't be fed: the game opens the defender's own page instead,
        // saying "Raid in progress! Your Pokémon will return to the Gym once the raid is over."
        if (shows(gym, "RAID IN PROGRESS") || shows(gym, "ONCE THE RAID IS OVER")) {
            Log.i(tag, d.name + "'s gym has a raid on; next defender");
            toast("PikaBot: raid at " + d.name + "'s gym, skipping it");
            return false;
        }
        if (gym.contains(s.words(ExtrasSettings.TEXT_BATTLE))) {
            Log.w(tag, "battle screen, leaving");
            return false;
        }
        TextFinder.Line cp = null;
        for (TextFinder.Line l : gym.lines) {
            if (l.text.matches("CP ?\\d{2,5}")) {
                cp = l;
                break;
            }
        }
        if (cp == null) {
            Log.w(tag, "no defender found in the gym");
            return false;
        }
        g.tap(cp.box.centerX(), cp.box.centerY() + g.k() * 0.07f * gym.height);
        pause(2500);

        // Feed every defender in this gym: up to 10 berries each, then swipe to the next,
        // until the first one comes round again (a gym holds at most 6).
        String first = null;
        int fedHere = 0;
        for (int i = 0; i < 7 && !berryMissing && fedTimes.size() < MAX_POKEMON_PER_WINDOW; i++) {
            TextFinder.Result r = read();
            TextFinder.Line title = r.topLineIn(0.045f, 0.08f);
            if (title == null) {
                Log.w(tag, "no defender name on the feed screen");
                break;
            }
            if (first == null) first = title.text;
            else if (sameName(title.text, first)) break; // back at the first defender
            String key = d.name + "/" + title.text + "/" + i; // this gym, this slot
            if (feedCurrent(title.text, key) > 0) {
                fedHere++;
                fedTimes.add(System.currentTimeMillis());
            }
            // Swipe line from the user's Automate flow (72%,56% to 12%,61%).
            g.swipeAt(0.721f, 0.559f, 0.12f, 0.607f, 300);
            pause(1800);
        }
        Log.i(tag, "fed " + fedHere + " defender(s) in " + d.name + "'s gym");
        return fedHere > 0;
    }

    /** Feeds the defender on screen up to the berry limit (the fast loop); returns the berries given. */
    private int feedCurrent(String name, String key) throws Abort {
        int allowed = Math.min(s.gymBerries(), berriesLeft(key));
        int[] count = {-1};
        int given = feedFast(name, allowed, count);
        List<Long> t = berryTimes.get(key);
        if (t == null) berryTimes.put(key, t = new ArrayList<>());
        long now = System.currentTimeMillis();
        for (int i = 0; i < given; i++) t.add(now);
        return given;
    }

    /** The number under the selected berry on the feed screen (measured at 0.65, 0.885); -1 if not read. */
    private int bottomCount(TextFinder.Result r) throws Abort {
        return countUnderBerry(r, 0.85f, 0.92f);
    }

    /**
     * OCR can shorten a name ("WOBB" for Wobbuffet on the Today card): one name must start
     * with the other, at least 4 letters long.
     */
    private static boolean sameName(String title, String name) {
        String a = TextFinder.normalise(title), b = TextFinder.normalise(name);
        if (a.length() < 4 || b.length() < 4) return a.equals(b);
        return a.startsWith(b) || b.startsWith(a);
    }

    /** Heart under the CP number on the feed screen; -1 if not seen. */
    private float feedHeart() throws Abort {
        Bitmap b = shot();
        TextFinder.Result r = read(b);
        for (TextFinder.Line l : r.lines) {
            if (!l.text.matches("CP ?\\d{2,5}")) continue;
            int left = (int) (l.box.left + 0.25f * l.box.width()), right = (int) l.box.right;
            int top = (int) (l.box.bottom + g.k() * 0.01f * r.height), bottom = (int) (l.box.bottom + g.k() * 0.07f * r.height);
            return ScreenColors.heartFill(b, left, top, right, bottom);
        }
        return -1;
    }

    /** Opens the gym berry list and picks this berry; its confirmed count, or -1. */
    private int chooseBerry(String name) throws Abort {
        return pickBerry(name, () -> tapSpot(Anchor.GYM_BERRY_BUTTON), 0.85f, 0.92f);
    }
}
