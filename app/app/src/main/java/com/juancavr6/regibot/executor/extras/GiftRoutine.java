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

import java.util.Collections;
import java.util.List;

/**
 * Opens received gifts and sends gifts, friend by friend.
 *
 * Seen on the phone: map → trainer avatar → FRIENDS tab → SEARCH, type "giftable" (lists only
 * friends you can send a gift to) → first friend. A friend who sent you a gift first shows
 * the gift card with OPEN; back leads to their profile. The profile has the friend's name at
 * the top left and a SEND GIFT icon (coloured while you can send, grey after). SEND GIFT →
 * "Which Gift do you want to send?" → first gift → SEND, after which the game returns to the
 * profile by itself. A sideways swipe across the Level / Friendship area goes to the next
 * friend (higher up it only turns the avatar). Stops when the list wraps around, the swipe
 * no longer moves, the friend limit is hit, or there is nothing left to open or send.
 *
 * Opening, from the user's recorded demo: after the search, the sort button (bottom right of
 * the friend list) › GIFT, so friends with a gift come first. On each gift card: tap the pin
 * right of OPEN twice (pins the postcard, then "Removed from your Postcard Book"), then OPEN.
 * Afterwards the sort is put back to FRIENDSHIP LEVEL, the user's default.
 */
public class GiftRoutine extends Routine {

    private static final int NONE = 0, DONE = 1, LIMIT = 2, MEDAL = 3;

    /**
     * Set when an opened gift gave a medal ("Congratulations! You earned a medal!", a Vivillon
     * pattern from a new region): its OK leads straight to a catch, so the run stops there and
     * ExtrasManager catches it with a Pinap, then starts the gift run again.
     */
    private boolean medal;

    /** True once after a run that stopped for a medal catch. */
    public boolean takeMedal() {
        boolean m = medal;
        medal = false;
        return m;
    }

    private long lastRun = 0;

    public GiftRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("GiftRoutine", service, looper, g, ocr, s);
    }

    public boolean isDue() {
        if (!s.giftsEnabled()) return false;
        boolean canOpen = s.giftsOpen() && s.openedToday() < s.giftsOpenLimit() && s.openPausedFor() == 0;
        if (!canOpen && !s.giftsSend()) return false;
        return lastRun == 0 || System.currentTimeMillis() - lastRun >= s.giftsIntervalMs();
    }

    public void run() {
        lastRun = System.currentTimeMillis();
        try {
            runSteps();
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    private int opened, sent;
    private boolean sortedByGift;
    /** BOTH (automatic gifts and the old menu item), or only OPEN or SEND (the two menu items). */
    static final int BOTH = 0, OPEN_ONLY = 1, SEND_ONLY = 2;
    private int only = BOTH;

    /** A gift run that only opens, only sends, or does both. */
    public void run(int which) {
        only = which;
        try {
            run();
        } finally {
            only = BOTH;
        }
    }

    /**
     * Two passes, as in the user's Automate flows: open gifts from the "interactable" search,
     * then send to the "giftable" search (a friend who already got a gift today drops out of
     * "giftable", so their waiting gift would never be opened in a single pass).
     */
    private void runSteps() throws Abort {
        toast("PikaBot: gifts");
        opened = 0;
        sent = 0;
        sortedByGift = false;
        medal = false;
        if (only == SEND_ONLY) {
            // sending only: no opening pass
        } else if (only == BOTH && !s.giftsOpen()) {
            Log.i(tag, "opening gifts is switched off in Parameters");
        } else if (s.openedToday() >= s.giftsOpenLimit()) {
            Log.i(tag, "not opening: " + s.openedToday() + " of " + s.giftsOpenLimit() + " gifts already opened today (or the game said no more)");
        } else if (s.openPausedFor() > 0) {
            Log.i(tag, "not opening: the bag was full, trying again in " + (s.openPausedFor() / 60000 + 1) + " min");
        } else {
            pass(s.giftOpenSearch(), true, false);
        }
        if (medal) {
            toast("PikaBot: medal earned, catching it (opened " + opened + " so far)");
            return;
        }
        if (only == SEND_ONLY || (only == BOTH && s.giftsSend())) {
            pass(s.giftSearch(), false, true);
        }
        if (sortedByGift) restoreSort();
        toast(only == OPEN_ONLY ? "PikaBot: opened " + opened + " gift(s)"
                : only == SEND_ONLY ? "PikaBot: sent " + sent + " gift(s)"
                : "PikaBot: opened " + opened + " gift(s), sent " + sent);
    }

    private void pass(String search, boolean canOpen, boolean canSend) throws Abort {
        if (!openFirstFriend(search, canOpen)) {
            exitToMap();
            return;
        }
        int same = 0;
        String firstName = null, lastName = null;

        for (int i = 0; i < s.giftsMaxFriends() && (canOpen || canSend); i++) {
            TextFinder.Result r = read();

            // "Daily limit reached. Come back tomorrow to open more Gifts." on the gift card.
            if (canOpen && dailyLimit(r)) {
                Log.i(tag, "game says: daily limit reached, no more gifts opened today");
                s.setOpenLimitReached();
                canOpen = false;
                if (!canSend) break;
            }

            // A friend who sent a gift shows the gift card first.
            TextFinder.Line open = r.findExact(s.words(ExtrasSettings.TEXT_OPEN));
            if (open != null) {
                if (canOpen) {
                    int res = openGift(open, r.height);
                    if (res == MEDAL) {
                        opened++;
                        medal = true;
                        return; // the catch screen is next: leave it to the catcher
                    }
                    if (res == DONE) opened++;
                    if (res == LIMIT || s.openedToday() >= s.giftsOpenLimit()) canOpen = false;
                } else {
                    g.back();
                    pause(1500);
                }
                r = toProfile();
                if (r == null) break;
            } else if (r.findExact(s.words(ExtrasSettings.TEXT_SEND_GIFT)) == null
                    && (r.contains(Collections.singletonList("GREETINGS FROM"))
                        || r.findExact(Collections.singletonList("PHOTO")) != null)) {
                // A gift card whose OPEN wasn't read, or its postcard photo (a swipe on the card
                // opens it): back to the friend's profile.
                Log.i(tag, "on a gift card / postcard, not the profile: going back");
                r = toProfile();
                if (r == null) break;
            }

            String name = friendName(r);
            if (i == 0) firstName = name;
            else if (!name.isEmpty() && name.equals(firstName)) {
                Log.i(tag, "back at the first friend, done");
                break;
            }
            same = name.equals(lastName) ? same + 1 : 0;
            if (same >= 2) {
                Log.i(tag, "the swipe no longer moves, done");
                break;
            }
            lastName = name;
            Log.d(tag, "friend " + i + ": " + name);

            if (canSend) {
                int res = sendGift(r);
                if (res == DONE) sent++;
                if (res == LIMIT) canSend = false;
            }

            // Next friend: swipe across the Level / Friendship row. Its height differs between
            // phones and tablets, so find it on screen ("Level 71", "FRIENDSHIP LEVEL").
            if (g.k() == 1f) {
                g.swipeAt(0.86f, 0.577f, 0.14f, 0.577f, 300); // phones: works as is
            } else {
                // Tablets: the user swipes just above the SEND GIFT / TRADE icons (the Level
                // row there is still on the Pokémon, which only turns it round).
                float y = swipeRowTablet(read());
                g.swipeRel(0.86f, y, 0.06f, y + 0.04f, 300);
            }
            pause(2000);
        }

        exitToMap();
    }

    /** Map → avatar → FRIENDS tab → friend search (sorted by gift to open) → first friend. */
    private boolean openFirstFriend(String search, boolean forOpening) throws Abort {
        if (!openFriendList()) return false;
        if (!search.isEmpty()) {
            // The list of 600+ friends can take a few seconds to load.
            // Wait until friends show (not just the header with a spinner).
            android.graphics.PointF box = null;
            for (int i = 0; i < 8; i++) {
                if (i > 0) pause(1200);
                TextFinder.Result r = read();
                box = r.findWord(s.words(ExtrasSettings.TEXT_SEARCH));
                if (box != null && (r.findContaining(Collections.singletonList("AGO")) != null
                        || r.findContaining(Collections.singletonList("ONLINE")) != null
                        || r.lines.size() > 14)) break;
            }
            if (box != null) {
                boolean typed = false;
                for (int t = 0; t < 2 && !typed; t++) {
                    if (t > 0) {
                        android.graphics.PointF again = read().findWord(s.words(ExtrasSettings.TEXT_SEARCH));
                        if (again == null) break; // the search box is open or we left the list
                        box = again;
                        pause(1500);
                    }
                    g.tap(box.x, box.y);
                    pause(1200);
                    typed = g.typeText(search);
                }
                if (typed) {
                    pause(2000);
                } else {
                    // Never press back here: with no keyboard open it leaves the friend list.
                    Log.w(tag, "could not type the search; using the whole list");
                }
                if (read().findWord(s.words(ExtrasSettings.TEXT_SEARCH)) == null
                        && read().findContaining(s.words(ExtrasSettings.TEXT_FRIENDS)) == null) {
                    Log.w(tag, "no longer on the friend list, stopping");
                    return false;
                }
            } else {
                // No search box means this is not the friend list: stop rather than
                // treat profile words as friend names.
                Log.w(tag, "SEARCH not found; not on the friend list, stopping");
                return false;
            }
        }
        if (forOpening) {
            if (sortBy("GIFT", 0.77f)) sortedByGift = true;
        } else if (sortedByGift) {
            if (sortBy("FRIENDSHIP LEVEL", 0.69f)) sortedByGift = false;
        }
        // The list reloads after a sort; a tap during that does nothing, so check that the
        // friend opened (their profile or gift card) and tap again if still on the list.
        for (int t = 0; t < 3; t++) {
            tapSpot(Anchor.FRIEND_FIRST);
            pause(2500);
            if (!onFriendList(read())) return true;
            Log.i(tag, "still on the friend list: tapping the first friend again");
            pause(1000);
        }
        Log.w(tag, "the first friend did not open");
        return false;
    }

    /**
     * Friend list sort button (bottom right) › one of RECENT, AT A RAID, ONLINE, NAME, NICKNAME,
     * FRIENDSHIP LEVEL, GIFT, CAN RECEIVE A GIFT, with its arrow pointing down (gifts first,
     * highest friendship first).
     *
     * In the menu only the current sort has an arrow, right of its icon. Tapping the current
     * sort again reverses it, so the row is read first: arrow down already → just close the menu;
     * arrow up → tap once to reverse; no arrow → tap to choose it. Then the menu is opened again
     * to check. Only taps a row once the menu is seen open.
     */
    private boolean sortBy(String option, float fallbackY) throws Abort {
        for (int attempt = 0; attempt < 3; attempt++) {
            g.tapAt(0.86f, 0.94f);
            pause(1300);
            Bitmap bmp = shot();
            TextFinder.Result r = read(bmp);
            if (r.findExact(Collections.singletonList("FRIENDSHIP LEVEL")) == null
                    && r.findExact(Collections.singletonList("NICKNAME")) == null) {
                Log.w(tag, "sort menu did not open");
                return attempt > 0;
            }
            TextFinder.Line row = r.findExact(Collections.singletonList(option));
            if (row == null) {
                // Text not read: tap where the row usually is, once, and leave it.
                if (attempt == 0) g.tapAt(0.80f, fallbackY);
                else g.tapAt(0.86f, 0.94f);
                pause(1800);
                Log.i(tag, "friend list sorted by " + option + " (row not read)");
                return true;
            }
            int dir = arrowDirection(bmp, row);
            if (dir == ARROW_DOWN) {
                Log.i(tag, "friend list sorted by " + option + ", arrow down");
                g.tapAt(0.86f, 0.94f); // the X closes the menu
                pause(1000);
                return true;
            }
            if (dir == ARROW_UNCLEAR) {
                // It is the current sort but the arrow could not be read: leave it as it is.
                Log.i(tag, option + " is the current sort, arrow not read; leaving it");
                g.tapAt(0.86f, 0.94f);
                pause(1000);
                return true;
            }
            Log.i(tag, dir == ARROW_UP ? option + " arrow points up, reversing it" : "sorting by " + option);
            g.tap(row.box);
            pause(1800);
        }
        return true;
    }

    /** Puts the friend list back to FRIENDSHIP LEVEL after sorting by GIFT. */
    private void restoreSort() throws Abort {
        if (!exitToMap() || !openFriendList()) return;
        for (int i = 0; i < 4 && read().findWord(s.words(ExtrasSettings.TEXT_SEARCH)) == null; i++) pause(1200);
        sortBy("FRIENDSHIP LEVEL", 0.69f);
        exitToMap();
    }

    private static final int ARROW_UP = 0, ARROW_DOWN = 1, ARROW_UNCLEAR = -1, NO_ARROW = 2;

    /**
     * The sort row's arrow: right of the row's text there is the row's green icon, and for the
     * current sort only, a green arrow right of the icon (measured on the pad: icon 85-90% of the
     * width, arrow 93-96%). One green group = no arrow (not the current sort).
     */
    private static int arrowDirection(Bitmap bmp, TextFinder.Line row) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int y0 = Math.max(0, (int) (row.box.centerY() - 0.025f * h));
        int y1 = Math.min(h, (int) (row.box.centerY() + 0.025f * h));
        int x0 = Math.max(0, (int) row.box.right);
        // Green column groups from the left; a gap of more than 3 columns separates groups.
        java.util.List<int[]> groups = new java.util.ArrayList<>();
        int start = -1, lastGreen = -10;
        for (int x = x0; x < w; x++) {
            boolean any = false;
            for (int y = y0; y < y1 && !any; y++) any = arrowGreen(bmp.getPixel(x, y));
            if (any) {
                if (start < 0 || x - lastGreen > 4) {
                    if (start >= 0) groups.add(new int[]{start, lastGreen});
                    start = x;
                }
                lastGreen = x;
            }
        }
        if (start >= 0) groups.add(new int[]{start, lastGreen});
        if (groups.size() < 2) return NO_ARROW;
        int left = groups.get(groups.size() - 1)[0], right = groups.get(groups.size() - 1)[1];
        // The arrow sits well right of the icon (93-96% of the width; every icon ends before
        // 90%). Green specks by the text made the GIFT icon look like a second group, i.e. an
        // arrow, on the Redmi Pad: it was taken for the current sort and the list stayed as it was.
        int prevRight = groups.get(groups.size() - 2)[1];
        if (left < 0.91f * w || left - prevRight < 0.02f * w) return NO_ARROW;
        java.util.List<Integer> widths = new java.util.ArrayList<>();
        for (int y = y0; y < y1; y++) {
            int n = 0;
            for (int x = left; x <= right; x++) if (arrowGreen(bmp.getPixel(x, y))) n++;
            if (n > 0) widths.add(n);
        }
        if (widths.size() < 6) return ARROW_UNCLEAR;
        int t = widths.size() / 3;
        float top = 0, bottom = 0;
        for (int i = 0; i < t; i++) { top += widths.get(i); bottom += widths.get(widths.size() - 1 - i); }
        if (bottom > top * 1.3f) return ARROW_DOWN;   // wide head at the bottom
        if (top > bottom * 1.3f) return ARROW_UP;     // wide head at the top
        return ARROW_UNCLEAR;
    }

    private static boolean arrowGreen(int c) {
        int r = android.graphics.Color.red(c), g = android.graphics.Color.green(c), b = android.graphics.Color.blue(c);
        return g > 190 && g - r > 35 && g - b > 20;
    }

    /**
     * Map → avatar → FRIENDS tab. Retried: a game notification ("... has invited you to join
     * their weekly challenge group!") can cover the tabs, so the first tap may not open it.
     */
    private boolean openFriendList() throws Abort {
        tapSpot(Anchor.TRAINER_AVATAR);
        pause(2500);
        for (int attempt = 0; attempt < 4; attempt++) {
            TextFinder.Result r = read();
            if (r.findWord(s.words(ExtrasSettings.TEXT_SEARCH)) != null) {
                // The game remembers the last tab: the profile can open straight on the friend list.
                if (attempt == 0) Log.i(tag, "already on the friend list");
                return true;
            }
            TextFinder.Line tab = r.findContaining(s.words(ExtrasSettings.TEXT_FRIENDS));
            if (r.findExact(s.words(ExtrasSettings.TEXT_OPEN)) != null) {
                // A friend's gift card is still open (left from before): back out of it.
                Log.i(tag, "a gift card is open: going back");
                g.back();
                pause(1500);
                continue;
            }
            if (tab != null && tab.box.centerY() <= r.height * 0.2f) {
                g.tap(tab.box);
            } else if (r.contains(Collections.singletonList("BUDDY"))) {
                // The profile can open on the Buddy tab, where OCR misses the FRIENDS label;
                // the tabs sit at the top centre (FRIENDS measured at 0.5, 0.07).
                Log.i(tag, "FRIENDS label not read, tapping the tab by position");
                g.tapAt(0.5f, 0.07f);
            } else if (attempt == 3) {
                Log.w(tag, "FRIENDS tab not found: " + r);
                return false;
            } else {
                // A banner ("Friendship level with ... increased!") can cover the tabs for a
                // few seconds: wait for it to go.
                Log.i(tag, "FRIENDS tab not read yet, waiting");
            }
            pause(2000);
        }
        return true;
    }

    /** The game's "Daily limit reached. Come back tomorrow to open more Gifts." */
    private static boolean dailyLimit(TextFinder.Result r) {
        return r.contains(java.util.Arrays.asList("DAILY LIMIT REACHED", "DAILY LIMIT", "COME BACK TOMORROW"));
    }

    /** Friend's name: the top-left text of the profile (below the status bar). */
    private static String friendName(TextFinder.Result r) {
        TextFinder.Line l = r.topLineIn(0.06f, 0.12f);
        return l == null ? "" : l.text;
    }

    /**
     * The pin is a round button right of OPEN, on the plain background. Walk right along the
     * OPEN row: past the rest of the button, across the background, and take the middle of the
     * next shape. Falls back to 0.875 of the width (the phone's spot).
     */
    private static float pinX(Bitmap bmp, TextFinder.Line open) {
        if (bmp == null) return 0.875f;
        int w = bmp.getWidth(), y = (int) open.box.centerY();
        if (y < 0 || y >= bmp.getHeight()) return 0.875f;
        int bg = bmp.getPixel(w - 3, y);
        int state = 0, start = -1;
        for (int x = (int) open.box.right; x < w; x++) {
            boolean isBg = near(bmp.getPixel(x, y), bg);
            if (state == 0 && isBg) state = 1;                       // left the OPEN button
            else if (state == 1 && !isBg) { state = 2; start = x; }  // reached the pin
            else if (state == 2 && isBg) {
                if (x - start >= 0.03f * w) return (start + x) / 2f / w;
                state = 1;                                            // a speck, keep going
            }
        }
        return 0.875f;
    }

    private static boolean near(int a, int b) {
        return Math.abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) < 18
                && Math.abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) < 18
                && Math.abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b)) < 18;
    }

    private int openGift(TextFinder.Line open, int screenH) throws Abort {
        // Pin and unpin the postcard (the pin right of OPEN), as in the user's flow.
        float pinY = open.box.centerY() / screenH; // measured on this screen
        float pinX = pinX(shot(), open);
        g.tapRel(pinX, pinY);
        pause(1300);
        g.tapRel(pinX, pinY);
        pause(1500);
        g.tap(open.box);
        pause(1500);
        // Tapping the top of the screen skips the gift animation (from the user's flow).
        for (int i = 0; i < 4; i++) {
            g.tapAt(0.5f, 0.16f);
            pause(500);
        }
        pause(1000);
        TextFinder.Result r = read();
        if (r.contains(java.util.Arrays.asList("EARNED A MEDAL", "YOU EARNED A MEDAL"))) {
            TextFinder.Line ok = r.findExact(Collections.singletonList("OK"));
            Log.i(tag, "medal earned from the gift: OK, then the catch");
            if (ok != null) g.tap(ok.box);
            else g.tapAt(0.5f, 0.837f); // OK on the F7
            pause(2500);
            s.addOpened();
            return MEDAL;
        }
        if (r.contains(java.util.Arrays.asList("BAG IS FULL", "ITEM BAG IS FULL", "BAG FULL"))) {
            // Not the daily limit: once the bag has room (bag cleanup, or the player) it works again.
            Log.i(tag, "bag is full: no more gifts opened for an hour");
            s.pauseOpening(60 * 60 * 1000L);
            return LIMIT;
        }
        if (dailyLimit(r) || r.contains(s.words(ExtrasSettings.TEXT_OPEN_STOP))) {
            Log.i(tag, "game says no more gifts can be opened today");
            s.setOpenLimitReached();
            return LIMIT;
        }
        if (r.findExact(s.words(ExtrasSettings.TEXT_OPEN)) != null) {
            Log.w(tag, "the gift card still shows OPEN: not counted as opened");
            return NONE;
        }
        s.addOpened();
        return DONE;
    }

    /**
     * Gets back to the friend's profile (the SEND GIFT label shows) after a gift card or an
     * opened gift: taps a close/OK button if one shows, else presses back. Null if lost.
     */
    private TextFinder.Result toProfile() throws Abort {
        List<String> dismiss = s.words(ExtrasSettings.TEXT_DISMISS);
        int itemWaits = 0;
        for (int i = 0; i < 6; i++) {
            TextFinder.Result r = read();
            if (r.findExact(s.words(ExtrasSettings.TEXT_SEND_GIFT)) != null) return r;
            if (r.contains(Collections.singletonList("EXIT POK"))) {
                // Backed out too far: stay in the game.
                TextFinder.Line cancel = r.findExact(Collections.singletonList("CANCEL"));
                if (cancel != null) g.tap(cancel.box);
                Log.w(tag, "reached the exit prompt: cancelled");
                return null;
            }
            if (onFriendList(r)) {
                // After an opened gift the game can go back to the friend list (seen on the
                // Redmi Pad), not the profile: open the first friend again instead of backing
                // out to the map.
                Log.i(tag, "back on the friend list: opening the first friend");
                tapSpot(Anchor.FRIEND_FIRST);
                pause(2500);
                continue;
            }
            if (giftItems(r) && r.findExact(s.words(ExtrasSettings.TEXT_OPEN)) == null) {
                // The items from an opened gift ("+1 Ultra Ball", "+100 Stardust"): they close
                // by themselves, so wait, and only tap if they stay. Back would also close the
                // friend's profile appearing under them (Redmi Pad), ending up on the friend list.
                if (++itemWaits > 2) g.tapAt(0.5f, 0.16f);
                pause(1500);
                i--; // waiting here doesn't use up the tries
                if (itemWaits > 6) break;
                continue;
            }
            if (r.lines.size() < 4 && i < 5) {
                // Nothing read yet (the profile is still loading after a gift): look again
                // rather than pressing back, which leaves the profile for the friend list.
                pause(1200);
                continue;
            }
            TextFinder.Line d = r.findExact(dismiss);
            if (d != null) g.tap(d.box);
            else g.back();
            pause(1500);
        }
        Log.w(tag, "could not get back to the friend's profile");
        return null;
    }

    /** The items screen after a gift opens: "STARDUST", or at least two "+N" amounts (they fade out first). */
    private static boolean giftItems(TextFinder.Result r) {
        if (r.contains(Collections.singletonList("STARDUST"))) return true;
        int n = 0;
        for (TextFinder.Line l : r.lines) if (l.text.matches("\\+ ?\\d{1,4}")) n++;
        return n >= 2;
    }

    /** The FRIENDS tab's list: the tab header with the friend count or the search box, and friend rows. */
    private static boolean onFriendList(TextFinder.Result r) {
        if (r.findExact(Collections.singletonList("FRIENDS")) == null) return false;
        return r.findExact(Collections.singletonList("SOCIAL")) != null
                && (r.findContaining(Collections.singletonList("SENT YOU A GIFT")) != null
                    || r.findContaining(Collections.singletonList("CAUGHT")) != null
                    || r.findContaining(Collections.singletonList("FRIENDLEVEL")) != null
                    || r.findContaining(Collections.singletonList("AGO")) != null
                    || r.findContaining(Collections.singletonList("YESTERDAY")) != null
                    || r.findContaining(Collections.singletonList("TODAY")) != null);
    }

    /** Tablets: 0.12 of the height above the SEND GIFT label (0.81 if it is not read). */
    private float swipeRowTablet(TextFinder.Result r) {
        TextFinder.Line send = r.findExact(s.words(ExtrasSettings.TEXT_SEND_GIFT));
        if (send == null) return 0.81f;
        float y = send.box.centerY() / r.height - 0.12f;
        return Math.max(0.70f, Math.min(0.85f, y));
    }

    /** Height share of the friend's Level / Friendship row, or -1 if not read. */
    private static float levelRow(TextFinder.Result r) {
        for (TextFinder.Line l : r.lines) {
            float y = l.box.centerY() / r.height;
            if (y < 0.4f || y > 0.9f) continue;
            if (l.text.matches("LEVEL ?\\d{1,2}") || l.text.contains("FRIENDSHIP LEVEL")) return y;
        }
        return -1;
    }

    private int sendGift(TextFinder.Result r) throws Abort {
        TextFinder.Line label = r.findExact(s.words(ExtrasSettings.TEXT_SEND_GIFT));
        if (label == null) return NONE;
        // The icon above the label is coloured while a gift can be sent, grey after.
        float ix = label.box.centerX() / r.width;
        float iy = label.box.centerY() / r.height - 0.041f * g.k();
        Bitmap bmp = shot();
        if (ScreenColors.colourfulShare(bmp, ix, iy, 0.03f) < 0.3f) return NONE;

        g.tapRel(ix, iy);
        pause(2000);
        TextFinder.Result list = read();
        if (list.contains(s.words(ExtrasSettings.TEXT_NO_GIFTS))) {
            Log.i(tag, "no gifts left to send");
            toProfile();
            return LIMIT;
        }
        tapSpot(Anchor.GIFT_FIRST);
        pause(1500);
        TextFinder.Line send = read().findExact(s.words(ExtrasSettings.TEXT_SEND));
        if (send == null) {
            Log.w(tag, "SEND button not found");
            toProfile();
            return NONE;
        }
        g.tap(send.box);
        pause(5500); // the game returns to the profile by itself
        return toProfile() == null ? NONE : DONE;
    }
}
