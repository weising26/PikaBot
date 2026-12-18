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

/**
 * Fights a raid or a Max Battle that the user has started, then taps through the result
 * screens until the catch screen, where the normal bot loop catches.
 *
 * Both: taps the arena for fast attacks and taps both charged move buttons (a button that is
 * not ready ignores the tap). When "ATTACK INCOMING" shows (three stripes over the boss's
 * head), swipes sideways to dodge. Taps "Rejoin" if the whole team faints.
 *
 * Raid: in shadow raids also taps the Purified Gem button, if it is marked.
 *
 * Max Battle (seen on the phone): team slots 1 and 2 are defenders that take the boss's hits
 * while the fast attacks and the Max orb charge the Max Meter. When the meter label says
 * "ALMOST FULL!" the bot taps in small bursts and looks after each one. Once full, the game
 * shows "Meter charged!" with a short countdown and the team on the right: the bot taps the
 * attacker there (slot 3 by default), which Dynamaxes it. In the Max phase the bottom shows
 * GUARD, the Max attack (middle) and SPIRIT, with "N Max Moves left": the bot taps the middle
 * one for every Max Move, then switches back to the defender with the switch button (bottom
 * right) and the team menu.
 *
 * After a win: REWARDS, then GO TO BONUS CHALLENGE, then the catch screen with Premier Balls,
 * where the normal loop catches. The rewards screen also has a coin EXCHANGE button, so the
 * bot only taps buttons it can read, never a blind tap.
 */
public class BattleRoutine extends Routine {

    public static final int RAID = 1, MAX_BATTLE = 2, ROCKET = 3;
    /** Not a battle: catch reward encounters with berries (see RewardCatchRoutine). */
    public static final int REWARDS = 4;
    /** Not a battle: open and send gifts now (see GiftRoutine), even when automatic gifts are off. */
    public static final int GIFTS = 5;
    /** Not a battle: claim and catch Today's research (see RewardCatchRoutine). */
    public static final int RESEARCH = 6;
    /** Not a battle: buddy hearts now (see BuddyRoutine). */
    public static final int BUDDY = 7;
    /** Not a battle: start the user's route (see RouteRoutine). */
    public static final int ROUTE = 8;
    /** Not a battle: local trades with the friend whose profile is open (see TradeRoutine). */
    public static final int TRADE = 9;
    /** Not a battle: berries for every defender of the gym on screen (see GymBerryRoutine.runHere). */
    public static final int GYM_HERE = 10;
    /** Raid with two accounts in split screen (see SplitRaid). */
    public static final int SPLIT_RAID = 11;
    /** Attack the gym on screen (see GymAttack). */
    public static final int GYM_ATTACK = 12;
    /** Not a battle: only open gifts now (see GiftRoutine), even when opening is off in Parameters. */
    public static final int GIFTS_OPEN = 13;
    /** Not a battle: only send gifts now (see GiftRoutine), even when sending is off in Parameters. */
    public static final int GIFTS_SEND = 14;

    /** Meter share at which to tap in small bursts (the label then says "ALMOST FULL!"). */
    private static final float METER_SLOW = 0.95f;

    private volatile boolean stopRequested;
    private int active; // team slot that is in battle now

    public BattleRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("BattleRoutine", service, looper, g, ocr, s);
    }

    public void requestStop() {
        stopRequested = true;
    }

    @Override
    protected void checkActive() throws Abort {
        if (stopRequested) throw new Abort();
        super.checkActive();
    }

    public void run(int mode) {
        stopRequested = false;
        active = 1; // the party lead goes in first
        try {
            if (mode == GYM_ATTACK) {
                new GymAttack(this).fight();
                return;
            }
            if (mode == SPLIT_RAID) {
                new SplitRaid(this).fight();
                return;
            }
            toast(mode == MAX_BATTLE ? "PikaBot: Max Battle" : mode == ROCKET ? "PikaBot: Rocket battle" : "PikaBot: raid");
            if (mode == ROCKET) rocketFight();
            else fight(mode);
        } catch (Abort a) {
            toast("PikaBot: battle stopped");
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    private void fight(int mode) throws Abort {
        Tapper tapper = new Tapper(g, looper, TAP_GAP_MS);
        try {
            fight(mode, tapper);
        } finally {
            tapper.stop();
        }
    }

    /**
     * Raid and Max Battle: the charged move buttons (and the Max orb or the purified gem) are
     * tapped in turn without a break while the screen is read; every tap is a fast attack and
     * fires a move once it is charged. The tapper is held while PikaBot taps anything else.
     */
    private void fight(int mode, Tapper tapper) throws Abort {
        ExtrasSettings.Spot c1 = s.spot(Anchor.CHARGED_1), c2 = s.spot(Anchor.CHARGED_2);
        java.util.List<Float> xy = new java.util.ArrayList<>(java.util.Arrays.asList(
                c1.x, c1.y, 0.5f, (c1.y + c2.y) / 2f, c2.x, c2.y)); // one move: the middle button
        if (mode == MAX_BATTLE) {
            ExtrasSettings.Spot orb = s.spot(Anchor.MAX_ORB);
            xy.add(orb.x);
            xy.add(orb.y);
        } else if (s.battleGem() && s.spot(Anchor.PURIFIED_GEM).marked) {
            ExtrasSettings.Spot gem = s.spot(Anchor.PURIFIED_GEM);
            xy.add(gem.x);
            xy.add(gem.y);
        }
        float[] spots = new float[xy.size()];
        for (int i = 0; i < spots.length; i++) spots[i] = xy.get(i);
        tapper.setSpots(spots);

        long end = System.currentTimeMillis() + s.battleMaxMs();
        while (System.currentTimeMillis() < end) {
            Bitmap bmp = shot();
            if ("encounterScreen".equals(looper.classifyScreen(bmp))) {
                tapper.hold();
                toast("PikaBot: catching");
                return; // the normal loop catches it
            }
            TextFinder.Result r = read(bmp);

            // Lobby, team screen or the Mega Evolve question: no taps here (a charged-move tap
            // would open the party swap screen); the player makes these choices.
            if (r.contains(s.words(ExtrasSettings.TEXT_LOBBY))
                    && !r.contains(s.words(ExtrasSettings.TEXT_BATTLE_END))) {
                tapper.hold();
                pause(1500);
                continue;
            }

            TextFinder.Line rejoin = r.findContaining(s.words(ExtrasSettings.TEXT_REJOIN));
            if (rejoin != null) {
                tapper.hold();
                Log.i(tag, "team fainted, rejoining");
                g.tap(rejoin.box);
                active = 1;
                pause(3000);
                continue;
            }
            if (r.contains(s.words(ExtrasSettings.TEXT_BATTLE_END))) {
                tapper.hold();
                tapThroughToCatch();
                return;
            }
            if (mode == MAX_BATTLE && r.contains(s.words(ExtrasSettings.TEXT_MAX_PHASE))) {
                tapper.hold();
                maxPhase();
                continue;
            }
            if (s.battleDodge() && r.contains(s.words(ExtrasSettings.TEXT_DODGE))) {
                tapper.hold();
                dodge();
                tapper.tap();
                continue;
            }
            if (mode == MAX_BATTLE && r.contains(s.words(ExtrasSettings.TEXT_METER_CHARGED))) {
                tapper.hold();
                chooseAttacker();
                continue;
            }

            if (!tapper.tapping()) Log.i(tag, "fighting: tapping the charged move buttons");
            tapper.tap();
            // Max Meter nearly full: look again sooner, to catch the short "Meter charged!" countdown.
            boolean nearlyFull = mode == MAX_BATTLE && (r.contains(s.words(ExtrasSettings.TEXT_METER))
                    || ScreenColors.maxMeterFill(bmp) >= METER_SLOW);
            pause(nearlyFull ? 100 : 300);
        }
        toast("PikaBot: battle time limit reached");
    }

    // ---- Team GO Rocket (from a recorded grunt battle on the user's phone) ----

    /**
     * Charged move buttons, tapped without a break (see {@link Tapper}): every tap is a fast
     * attack and fires the move once it is charged. Measured on the POCO F7: the buttons span
     * 85-92% of the height, the shield in "Use a Protect Shield?" 78-90% and NOT NOW 95%, so
     * taps at 91.5% hit a button and neither choice. Left and right for two moves; a Pokémon
     * with one move has it in the middle.
     */
    private static final float ROCKET_BUTTON_Y = 0.915f;
    private static final float[] ROCKET_CHARGED_X = {0.50f, 0.31f, 0.69f};
    private static final long TAP_GAP_MS = 110;

    /**
     * Grunt screen: BATTLE. Party: USE THIS PARTY. Fight: taps the charged move buttons the
     * whole time (the SUPER EFFECTIVE one only, when the game marks one). "Use a Protect
     * Shield?": the shield, or NOT NOW if shields are off in Parameters. After the win the
     * grunt's speech and the summary are tapped through until the "Bonus Challenge" catch
     * screen, where the normal loop catches the Shadow Pokémon.
     */
    private void rocketFight() throws Abort {
        Tapper tapper = new Tapper(g, looper, TAP_GAP_MS);
        try {
            rocketFight(tapper);
        } finally {
            tapper.stop();
        }
    }

    private void rocketFight(Tapper tapper) throws Abort {
        long start = System.currentTimeMillis();
        long end = start + s.battleMaxMs();
        boolean over = false, started = false;
        int catchLooks = 0; // reads in a row that look like a catch screen
        float buttonY = g.ay(ROCKET_BUTTON_Y);
        pause(800); // let PikaBot's own menu close before reading the screen
        while (System.currentTimeMillis() < end) {
            Bitmap bmp = shot();
            String cls = looper.classifyScreen(bmp);
            // The image model sometimes calls the battle arena a catch screen; only trust it
            // once the win screens have been seen, so the fight never stops halfway.
            if (over && "encounterScreen".equals(cls)) {
                tapper.hold();
                toast("PikaBot: catching");
                return;
            }
            if (!started && System.currentTimeMillis() - start > 15000) {
                // No grunt here (already beaten, or a plain PokéStop): leave it to the normal loop.
                Log.i(tag, "no grunt battle started; leaving");
                return;
            }
            TextFinder.Result r = read(bmp);
            // A plain catch screen (a Pokémon tapped on the map) looks like the arena to the
            // image model. The fight shows two CP lines, "... used ...!" or EFFECTIVE; the catch
            // screen shows one CP line. Without those, never tap: the taps would throw balls.
            boolean fightText = rocketFightText(r);
            if (!over && "encounterScreen".equals(cls) && !fightText) {
                catchLooks++;
                if (!started || catchLooks >= 6) {
                    tapper.hold();
                    Log.i(tag, "this is a catch screen, not a Rocket fight; leaving");
                    return;
                }
            } else {
                catchLooks = 0;
            }

            if (r.contains(Collections.singletonList("PROTECT SHIELD"))) {
                tapper.hold();
                if (s.rocketShield()) {
                    Log.i(tag, "using a shield");
                    g.tapAt(0.5f, 0.82f);
                } else {
                    TextFinder.Line notNow = r.findContaining(Collections.singletonList("NOT NOW"));
                    if (notNow != null) g.tap(notNow.box);
                }
                pause(1500);
                started = true;
                continue;
            }
            TextFinder.Line party = r.findContaining(Collections.singletonList("USE THIS PARTY"));
            if (party != null) {
                tapper.hold();
                g.tap(party.box);
                pause(3000);
                started = true;
                continue;
            }
            if (!over) {
                // The grunt's BATTLE button is in the lower half (the "Battle" heading of
                // PikaBot's own menu is not).
                TextFinder.Line battle = r.findExact(Collections.singletonList("BATTLE"));
                if (battle != null && battle.box.centerY() > 0.5f * r.height) {
                    tapper.hold();
                    Log.i(tag, "grunt screen: BATTLE");
                    g.tap(battle.box);
                    pause(3000);
                    continue;
                }
                if (!started && r.contains(java.util.Arrays.asList("GRUNT", "TEAM GO ROCKET"))) {
                    // The grunt is still talking: a tap moves the speech on to BATTLE.
                    g.tapAt(0.5f, 0.45f);
                    pause(1200);
                    continue;
                }
            }
            if (r.contains(java.util.Arrays.asList("SUMMARY", "GRUNT DEFEATED", "BONUS CHALLENGE",
                    "POKEMON REMAINING", "PURIFIER", "HERO"))) {
                over = true;
            }
            if (over) {
                tapper.hold();
                // The summary waits on its RESCUE POKÉMON button; it leads to the catch.
                TextFinder.Line rescue = r.findContaining(Collections.singletonList("RESCUE"));
                if (rescue != null) {
                    Log.i(tag, "RESCUE POKÉMON");
                    g.tap(rescue.box);
                    pause(3000);
                    continue;
                }
                // Speech and other summary screens move on with a tap; nothing here costs anything.
                g.tapAt(0.5f, 0.5f);
                pause(2000);
                continue;
            }
            if (!started && (!fightText
                    || (!"areneScreen".equals(cls) && !"encounterScreen".equals(cls)))) {
                pause(800); // not in the fight yet; don't tap the map, a menu or a catch screen
                continue;
            }
            started = true;

            // Prefer the move marked SUPER EFFECTIVE (written under its button).
            TextFinder.Line se = r.findContaining(Collections.singletonList("SUPER EFFECTIVE"));
            if (se != null && se.box.centerY() > 0.7f * r.height) {
                tapper.setSpots(se.box.centerX() / r.width, buttonY);
            } else {
                float[] xy = new float[ROCKET_CHARGED_X.length * 2];
                for (int i = 0; i < ROCKET_CHARGED_X.length; i++) {
                    xy[2 * i] = ROCKET_CHARGED_X[i];
                    xy[2 * i + 1] = buttonY;
                }
                tapper.setSpots(xy);
            }
            if (!tapper.tapping()) Log.i(tag, "fighting: tapping the charged move buttons");
            tapper.tap();
            pause(300);
        }
        toast("PikaBot: battle time limit reached");
    }

    /** Text only the Rocket fight shows: both Pokémon's CP, "X used Y!", or an EFFECTIVE label. */
    private static boolean rocketFightText(TextFinder.Result r) {
        int cp = 0;
        for (TextFinder.Line l : r.lines) {
            String t = l.text.toUpperCase(java.util.Locale.ROOT);
            if (t.matches(".*\\bCP ?\\d{2,5}.*")) cp++;
            if (t.contains("EFFECTIVE") || t.contains(" USED ")) return true;
        }
        return cp >= 2;
    }

    /** Swipes sideways across the arena when an attack is coming (three stripes over the boss). */
    private void dodge() throws Abort {
        Log.i(tag, "attack incoming, dodging");
        g.swipeAt(0.80f, 0.60f, 0.20f, 0.60f, 120);
        pause(700);
    }

    /** "Meter charged!": tap the attacker in the team list on the right, which Dynamaxes it. */
    private void chooseAttacker() throws Abort {
        int slot = s.attackerSlot();
        Log.i(tag, "Meter charged; choosing slot " + slot);
        tapSpot(slot == 1 ? Anchor.CHARGED_SLOT_1 : slot == 2 ? Anchor.CHARGED_SLOT_2 : Anchor.CHARGED_SLOT_3);
        active = slot;
        pause(2500);
        for (int i = 0; i < 3; i++) {
            if (read().contains(s.words(ExtrasSettings.TEXT_MAX_PHASE))) {
                maxPhase();
                return;
            }
            pause(1500);
        }
    }

    /** In the Max phase: tap the middle Max attack for each Max Move, then back to the defender. */
    private void maxPhase() throws Abort {
        Log.i(tag, "Max phase");
        long end = System.currentTimeMillis() + Math.max(s.maxPhaseMs(), 30_000L);
        int gone = 0;
        while (System.currentTimeMillis() < end) {
            tapSpot(Anchor.MAX_MOVE_ATTACK);
            pause(2500);
            boolean stillMax = read().contains(s.words(ExtrasSettings.TEXT_MAX_PHASE));
            gone = stillMax ? 0 : gone + 1;
            if (gone >= 2) break;
        }
        Log.i(tag, "Max phase over; defender is slot " + s.defenderSlot());
        pause(1500);
        if (active != s.defenderSlot()) swapTo(s.defenderSlot());
    }

    /**
     * Switches to a team slot. If the Pokémon's name is set it is tapped wherever it shows
     * (a full meter may already show the team); otherwise the switch button opens the team and
     * the marked slot is tapped.
     */
    private void swapTo(int slot) throws Abort {
        String name = slot == s.attackerSlot() ? s.attackerName()
                : slot == s.defenderSlot() ? s.defenderName() : "";
        tapSpot(Anchor.SWAP_BUTTON);
        pause(1500);
        if (!tapName(name)) {
            tapSpot(slot == 1 ? Anchor.MAX_SLOT_1 : slot == 2 ? Anchor.MAX_SLOT_2 : Anchor.MAX_SLOT_3);
        }
        pause(1500);
        active = slot;
        Log.i(tag, "switched to slot " + slot);
    }

    /**
     * Taps this name in the open team menu. The shortest matching line wins, so the menu entry
     * ("Zamazenta✓") is chosen over battle text such as "ZAMAZENTA USED BEHEMOTH BASH!".
     */
    private boolean tapName(String name) throws Abort {
        if (name.isEmpty()) return false;
        TextFinder.Line line = read().findContaining(Collections.singletonList(name));
        if (line == null) return false;
        g.tap(line.box);
        pause(1500);
        return true;
    }

    /** Taps through the result and bonus-ball screens until the catch screen (or the map). */
    private void tapThroughToCatch() throws Abort {
        toast("PikaBot: battle over");
        for (int i = 0; i < 40; i++) {
            Bitmap b = shot();
            String screen = looper.classifyScreen(b);
            if ("encounterScreen".equals(screen) || "mapScreen".equals(screen)) return;
            TextFinder.Result r = read(b);
            // The XP screen offers "USE A LUCKY EGG"; never tap it, close the screen with the X
            // just below it instead (measured: button at 0.843 of the height, X at 0.938).
            TextFinder.Line egg = r.findContaining(s.words(ExtrasSettings.TEXT_LUCKY_EGG));
            if (egg != null) {
                float y = Math.min(0.97f, egg.box.centerY() / (float) b.getHeight() + 0.095f);
                Log.i(tag, "XP screen: closing with the X");
                g.tapAt(0.5f, y);
                pause(1500);
                continue;
            }
            // Only buttons it can read: the rewards screen also has a coin EXCHANGE button.
            TextFinder.Line d = r.findExact(s.words(ExtrasSettings.TEXT_DISMISS));
            if (d != null) g.tap(d.box);
            pause(1500);
        }
    }
}
