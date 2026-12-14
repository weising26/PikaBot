package com.juancavr6.regibot.executor.extras;

import android.graphics.Bitmap;

import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.executor.ActionLooper;
import com.juancavr6.regibot.executor.Gestures;
import com.juancavr6.regibot.ml.TextFinder;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.services.FloatingMenuService;

/** Runs the extra routines from the map screen, between the bot's normal actions. */
public class ExtrasManager {

    private final ExtrasSettings settings;
    private final GoPlusWatcher goPlus;
    private final GiftRoutine gifts;
    private final GymBerryRoutine gym;
    private final BagRoutine bag;
    private final BattleRoutine battle;
    private final RewardCatchRoutine rewards;
    private final TextFinder ocr;

    public ExtrasManager(ActionService service, ActionLooper looper) {
        settings = new ExtrasSettings(service);
        Gestures g = new Gestures(service);
        ocr = new TextFinder();
        goPlus = new GoPlusWatcher(service, looper, g, ocr, settings);
        gifts = new GiftRoutine(service, looper, g, ocr, settings);
        gym = new GymBerryRoutine(service, looper, g, ocr, settings);
        bag = new BagRoutine(service, looper, g, ocr, settings);
        battle = new BattleRoutine(service, looper, g, ocr, settings);
        rewards = new RewardCatchRoutine(service, looper, g, ocr, settings);
    }

    /**
     * Called on each map screen. Returns true if a routine used the screen, in which case the
     * caller should skip its own map action this cycle (the screen has probably changed).
     */
    public boolean onMapScreen(Bitmap mapShot) {
        if (rewards.onMap()) return true; // reward catching: no map tasks meanwhile
        if (goPlus.check(mapShot)) return true;
        if (gifts.isDue()) {
            withBarHidden(gifts::run);
            return true;
        }
        if (bag.isDue()) {
            withBarHidden(bag::run);
            return true;
        }
        if (gym.isDue()) {
            withBarHidden(gym::run);
            return true;
        }
        return false;
    }

    /** Runs a task with RegiBot's floating bar hidden, so it covers no buttons; shows it again after. */
    private static void withBarHidden(Runnable task) {
        FloatingMenuService.setHiddenForTask(true);
        try {
            Thread.sleep(400); // let the screen redraw without the bar
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            task.run();
        } finally {
            FloatingMenuService.setHiddenForTask(false);
        }
    }

    /** Fights the raid / Max Battle on screen until the catch screen. See {@link BattleRoutine}. */
    public void runBattle(int mode) {
        if (mode == BattleRoutine.RESEARCH) {
            withBarHidden(rewards::startResearch);
            return;
        }
        if (mode == BattleRoutine.GIFTS) {
            withBarHidden(gifts::run);
            return;
        }
        if (mode == BattleRoutine.REWARDS) {
            withBarHidden(rewards::start);
            return;
        }
        battle.run(mode);
    }

    public void stopBattle() {
        battle.requestStop();
        rewards.stop();
    }

    /** Reward catching: feeds a berry before the loop's throw (bar hidden: it covers no buttons). */
    public void beforeThrow() {
        if (rewards.isActive()) withBarHidden(rewards::beforeThrow);
    }

    /** True while reward catching runs (the loop then uses its aimed throw, not fast catch). */
    public boolean rewardsActive() {
        return rewards.isActive();
    }

    public void afterThrow() {
        rewards.afterThrow();
    }

    /** Reward catching, on any screen but the catch screen: START ENCOUNTER / continue buttons. */
    public boolean rewardsOnScreen(Bitmap shot) {
        return rewards.isActive() && rewards.onScreen(shot);
    }

    public void close() {
        ocr.close();
    }
}
