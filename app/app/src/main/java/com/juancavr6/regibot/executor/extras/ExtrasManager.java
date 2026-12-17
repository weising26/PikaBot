package com.juancavr6.regibot.executor.extras;

import java.util.List;

import com.juancavr6.regibot.controller.SettingsValuesProvider;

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
    private final BuddyRoutine buddy;
    private final RouteRoutine route;
    private final TradeRoutine trade;
    private final TextFinder ocr;
    private final Gestures gestures;
    private long balloonNext; // no balloon taps before this time (one try per balloon)

    private final ActionService service;
    private List<com.juancavr6.regibot.ui.UIActionElement> order;
    private long orderRead;

    /** The priority list, re-read every 10 s so changes on the main screen apply while running. */
    private List<com.juancavr6.regibot.ui.UIActionElement> order() {
        if (order == null || System.currentTimeMillis() - orderRead > 10_000) {
            order = SettingsValuesProvider.getInstance(service).getUiPriorityList();
            orderRead = System.currentTimeMillis();
        }
        return order;
    }

    public ExtrasManager(ActionService service, ActionLooper looper) {
        this.service = service;
        settings = new ExtrasSettings(service);
        Gestures g = new Gestures(service);
        gestures = g;
        ocr = new TextFinder();
        goPlus = new GoPlusWatcher(service, looper, g, ocr, settings);
        gifts = new GiftRoutine(service, looper, g, ocr, settings);
        gym = new GymBerryRoutine(service, looper, g, ocr, settings);
        bag = new BagRoutine(service, looper, g, ocr, settings);
        battle = new BattleRoutine(service, looper, g, ocr, settings);
        rewards = new RewardCatchRoutine(service, looper, g, ocr, settings);
        buddy = new BuddyRoutine(service, looper, g, ocr, settings);
        route = new RouteRoutine(service, looper, g, ocr, settings);
        trade = new TradeRoutine(service, looper, g, ocr, settings);
    }

    /**
     * Called on each map screen. Returns true if a routine used the screen, in which case the
     * caller should skip its own map action this cycle (the screen has probably changed).
     */
    public boolean onMapScreen(Bitmap mapShot) {
        if (rewards.onMap()) return true; // reward catching: no map tasks meanwhile
        if (giftsAfterMedal) {
            // Back on the map after a gift's medal catch: carry on opening and sending.
            giftsAfterMedal = false;
            runGifts(giftsWhich);
            return true;
        }
        if (settings.rocketBalloons() && System.currentTimeMillis() > balloonNext) {
            android.graphics.PointF b = BalloonFinder.find(mapShot);
            if (b != null) {
                // One try, then two minutes before looking again: if the battle does not start
                // (balloon gone, or already beaten) the bot must not keep tapping the same spot.
                balloonNext = System.currentTimeMillis() + 120_000;
                android.util.Log.i("ExtrasManager", "Rocket balloon at " + Math.round(b.x) + "," + Math.round(b.y));
                gestures.tap(b.x, b.y);
                try {
                    Thread.sleep(2500); // the balloon flies down and the Grunt starts talking
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return true;
                }
                runBattle(BattleRoutine.ROCKET);
                return true;
            }
        }
        // In the order set in Priority order on the main screen.
        for (com.juancavr6.regibot.ui.UIActionElement e : order()) {
            switch (e.getId()) {
                case SettingsValuesProvider.EXTRA_GOPLUS:
                    if (goPlus.check(mapShot)) return true;
                    break;
                case SettingsValuesProvider.EXTRA_GIFTS:
                    if (gifts.isDue()) {
                        runGifts();
                        return true;
                    }
                    break;
                case SettingsValuesProvider.EXTRA_BAG:
                    if (bag.isDue()) {
                        withBarHidden(bag::run);
                        return true;
                    }
                    break;
                case SettingsValuesProvider.EXTRA_GYM:
                    if (gym.isDue()) {
                        withBarHidden(gym::run);
                        return true;
                    }
                    break;
                case SettingsValuesProvider.EXTRA_BUDDY:
                    if (buddy.isDue()) {
                        withBarHidden(buddy::run);
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        return false;
    }

    private boolean giftsAfterMedal;
    private int giftsWhich = GiftRoutine.BOTH;

    /** A gift run (both, or the open-only / send-only menu items); a medal's catch comes first, then gifts resume. */
    private void runGifts(int which) {
        giftsWhich = which;
        withBarHidden(() -> gifts.run(which));
        if (gifts.takeMedal()) {
            rewards.startSingle();
            giftsAfterMedal = true;
        }
    }

    private void runGifts() {
        runGifts(GiftRoutine.BOTH);
    }

    private long popupChecked;

    /**
     * Called by the main loop on a screen it does not handle (or cannot classify): closes an XP
     * popup with a Lucky Egg button (friendship level-up, ...) with the X under the button, which
     * a back press does not close. Reads the screen at most every 3 seconds. True if it tapped.
     */
    public boolean closeXpPopup(Bitmap shot) {
        if (shot == null || System.currentTimeMillis() - popupChecked < 3000) return false;
        popupChecked = System.currentTimeMillis();
        TextFinder.Result r = ocr.read(shot);
        if (Routine.isPhotoAlbum(r)) {
            android.util.Log.i("ExtrasManager", "snapshot album: leaving it with the exit button");
            gestures.tapAt(Routine.PHOTO_EXIT_X, Routine.PHOTO_EXIT_Y);
            return true;
        }
        TextFinder.Line egg = Routine.luckyEggButton(r);
        if (egg == null) return false;
        android.util.Log.i("ExtrasManager", "XP popup with a Lucky Egg button: closing it with the X");
        gestures.tap(r.width * 0.5f, Routine.closeBelowEgg(egg, r.height));
        return true;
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
        if (mode == BattleRoutine.SPLIT_RAID) {
            withBarHidden(() -> battle.run(mode));
            // The normal loop reads the whole screen as one game, so it must not run on a
            // split screen: pause, as Volume Up does.
            com.juancavr6.regibot.services.ActionService svc = com.juancavr6.regibot.services.ActionService.instance;
            if (svc != null && svc.actionLoop != null && svc.actionLoop.isActive()) {
                svc.handleAction("pause");
                FloatingMenuService.pausedFromOutside();
            }
            return;
        }
        if (mode == BattleRoutine.GYM_ATTACK) {
            withBarHidden(() -> battle.run(mode));
            return;
        }
        if (mode == BattleRoutine.GYM_HERE) {
            withBarHidden(gym::runHere);
            return;
        }
        if (mode == BattleRoutine.TRADE) {
            withBarHidden(trade::run);
            return;
        }
        if (mode == BattleRoutine.ROUTE) {
            withBarHidden(route::run);
            return;
        }
        if (mode == BattleRoutine.BUDDY) {
            withBarHidden(buddy::run);
            return;
        }
        if (mode == BattleRoutine.RESEARCH) {
            withBarHidden(rewards::startResearch);
            return;
        }
        if (mode == BattleRoutine.GIFTS) {
            runGifts(GiftRoutine.BOTH);
            return;
        }
        if (mode == BattleRoutine.GIFTS_OPEN) {
            runGifts(GiftRoutine.OPEN_ONLY);
            return;
        }
        if (mode == BattleRoutine.GIFTS_SEND) {
            runGifts(GiftRoutine.SEND_ONLY);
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
