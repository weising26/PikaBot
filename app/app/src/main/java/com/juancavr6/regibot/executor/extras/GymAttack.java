package com.juancavr6.regibot.executor.extras;

import android.graphics.Bitmap;
import android.util.Log;

import com.juancavr6.regibot.ml.TextFinder;

import java.util.Arrays;
import java.util.Collections;

/**
 * Attacks the gym on screen, started by hand from the battle menu (recorded on the user's
 * Redmi Pad, 800x1340).
 *
 * Gym screen with OPPONENTS and GO BATTLE!: taps GO BATTLE! (the party is the game's
 * recommended one, or whatever the player set). In battle: fast attacks on the arena, and the
 * charged move buttons, which only fire when ready (pad: middle button 88% down; the player
 * also taps the ring left of it). After each defender the game shows the next one with a
 * BATTLE button and a countdown: tapped. After the last defender the gym shows again: the
 * defender card is closed and the battle button (right, above the Poké Ball button) opens
 * OPPONENTS for the next round, until no defenders are left.
 *
 * Stops when the team has fainted (no potions or revives are used), when the gym has nobody
 * left to fight, after the battle time limit, or on Volume Up. Never deploys a Pokémon.
 */
class GymAttack {

    private static final String TAG = "GymAttack";

    /** Pad measurements, as shares of the pad's height. */
    private static final float PAD_CHARGED_Y = 0.877f, PAD_RING_X = 0.285f, PAD_RING_Y = 0.93f;
    private static final float PAD_GYM_BATTLE_X = 0.92f, PAD_GYM_BATTLE_Y = 0.79f;
    private static final float ARENA_X = 0.5f, ARENA_Y = 0.55f;
    private static final float[] CHARGED_X = {0.50f, 0.31f, 0.69f};
    private static final int MAX_ROUNDS = 12;

    private final BattleRoutine r;

    GymAttack(BattleRoutine r) {
        this.r = r;
    }

    /** A pad-measured bottom position moved to this screen (kept at the same distance from the bottom, scaled). */
    private float fromPad(float padY) {
        float kPad = com.juancavr6.regibot.utils.ScreenShape.k(800, 1340); // pad vs phone
        float phoneY = 1f - (1f - padY) / kPad;
        return r.g.ay(phoneY);
    }

    void fight() throws Routine.Abort {
        Tapper tapper = new Tapper(r.g, r.looper, 110);
        try {
            fight(tapper);
        } finally {
            tapper.stop();
        }
    }

    /** The charged move buttons are tapped without a break during each battle (see {@link Tapper}). */
    private void fight(Tapper tapper) throws Routine.Abort {
        r.toast("PikaBot: gym attack");
        float chargedY = fromPad(PAD_CHARGED_Y);
        tapper.setSpots(CHARGED_X[0], chargedY, CHARGED_X[1], chargedY, CHARGED_X[2], chargedY);
        long end = System.currentTimeMillis() + r.s.battleMaxMs();
        int rounds = 0, idle = 0;
        boolean fought = false;
        while (System.currentTimeMillis() < end) {
            Bitmap bmp = r.shot();
            TextFinder.Result t = r.read(bmp);

            if (t.contains(Arrays.asList("HAVE FAINTED", "HAS FAINTED", "HEAL YOUR", "REVIVE YOUR", "ALL OF YOUR"))) {
                tapper.hold();
                Log.i(TAG, "team fainted; stopping (no potions used)");
                r.toast("PikaBot: team fainted, gym attack stopped");
                return;
            }
            TextFinder.Line go = t.findContaining(Collections.singletonList("GO BATTLE"));
            if (go != null) {
                tapper.hold();
                if (++rounds > MAX_ROUNDS) break;
                Log.i(TAG, "GO BATTLE, round " + rounds);
                r.g.tap(go.box);
                idle = 0;
                r.pause(4000);
                continue;
            }
            // Next defender: its card with a BATTLE button (and a countdown) in the lower half.
            TextFinder.Line next = t.findContaining(Collections.singletonList("BATTLE")); // not "BATTLES WON"
            if (next != null && next.box.centerY() > 0.5f * t.height) {
                tapper.hold();
                Log.i(TAG, "next defender: BATTLE");
                r.g.tap(next.box);
                idle = 0;
                r.pause(2500);
                continue;
            }

            if (inBattle(t)) {
                fought = true;
                idle = 0;
                if (!tapper.tapping()) Log.i(TAG, "battle: tapping the charged move buttons");
                tapper.tap();
                r.pause(300);
                continue;
            }
            tapper.hold();

            // Not in a battle: the gym after a round (a defender's card, then the gym itself),
            // or the VS / badge screens between defenders, which pass by themselves.
            idle++;
            if (isDefenderCard(t)) {
                Log.i(TAG, "defender card: closing it");
                r.g.tapRel(0.59f, 0.60f); // where the player tapped; the card closes
                r.pause(1500);
                continue;
            }
            if (fought && idle >= 4 && idle <= 6) { // not the short screens between defenders
                Log.i(TAG, "gym screen: battle button");
                r.g.tapRel(PAD_GYM_BATTLE_X, fromPad(PAD_GYM_BATTLE_Y));
                r.pause(2500);
                continue;
            }
            if (idle > 10) {
                Log.i(TAG, "no battle and no GO BATTLE: done");
                r.toast("PikaBot: gym attack done");
                return;
            }
            r.pause(1200);
        }
        r.toast("PikaBot: gym attack stopped (limit reached)");
    }

    /** Battle: the Pokémon CP labels at the top (phone ~5% down, pad 11%; the gym screens have theirs from 30% down). */
    private static boolean inBattle(TextFinder.Result t) {
        int n = 0;
        for (TextFinder.Line l : t.lines) {
            if (l.box.centerY() < 0.18f * t.height && (" " + l.text + " ").matches(".*\\bCP ?\\d+.*")) n++;
        }
        return n >= 1 && t.findContaining(Collections.singletonList("OPPONENTS")) == null;
    }

    /** A defender's card in the gym: its name and how long it has held the gym ("0d 1h 27m"). */
    private static boolean isDefenderCard(TextFinder.Result t) {
        for (TextFinder.Line l : t.lines) {
            if (l.text.matches(".*\\b\\d+D \\d+H( \\d+M)?\\b.*")) return true;
        }
        return false;
    }
}
