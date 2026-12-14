package com.juancavr6.regibot.executor.extras;

import android.util.Log;
import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.executor.ActionLooper;
import com.juancavr6.regibot.executor.Gestures;
import com.juancavr6.regibot.ml.TextFinder;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.utils.CrashLogger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Local trades with the friend whose profile is open, from the user's recorded trades
 * (Xiaomi 1280x2772). Each phone runs its own PikaBot; the game keeps the two in step
 * ("Waiting for ... to be available / to select their Pokémon"), so the bot just reacts to
 * its own screen:
 * friend profile › LOCAL TRADE › (waiting) › Pokémon list (the user's search is already set)
 * › the first Pokémon › NEXT › CONFIRM › (waiting, trade animation) › the received Pokémon's
 * page › close (X) › back on the friend's profile › again, up to the set number of trades.
 * "Are you sure you want to trade this Pokémon?" (special background, special trade…) gets NO
 * and the next Pokémon in the list is used instead: the user keeps special trades for
 * legendaries. It never taps CANCEL.
 * It stops after the set number of trades (up to 100), or as soon as either side runs out:
 * when its own list has nothing left it backs out of the trade, and when the other trainer
 * has left or stopped (no reply for a minute) it stops too.
 */
public class TradeRoutine extends Routine {

    /** Longest it waits on one screen (e.g. for the other trainer) before giving up. */
    private static final long STUCK_MS = 60_000;

    public TradeRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("TradeRoutine", service, looper, g, ocr, s);
    }

    public void run() {
        try {
            trade();
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    private void trade() throws Abort {
        int want = s.tradeCount(), done = 0, skip = 0;
        toast("PikaBot: trading (" + want + ")");
        String last = "";
        long since = System.currentTimeMillis();
        boolean picked = false;
        int listReads = 0, serverErrors = 0;
        while (done < want) {
            if (System.currentTimeMillis() - since > STUCK_MS) {
                toast(last.equals("waiting")
                        ? "PikaBot: no reply from the other trainer; stopped after " + done + " trade(s)"
                        : "PikaBot: couldn't find the next trade step on this screen; stopped after " + done + " trade(s)");
                Log.w(tag, "stuck on step " + last);
                return;
            }
            TextFinder.Result r = read();
            String step;
            TextFinder.Line l;
            if (shows(r, "LEFT THE TRADE") || shows(r, "TRADE CANCELED") || shows(r, "TRADE CANCELLED")
                    || shows(r, "NO LONGER AVAILABLE")) {
                toast("PikaBot: the other trainer stopped trading; " + done + " trade(s) done");
                return;
            }
            if (shows(r, "TEMPORARILY UNAVAILABLE") || shows(r, "ERROR FETCHING TRADE")) {
                // The game's trade server hiccuped ("Trading service temporarily unavailable").
                // Tap OK and start the trade again from the friend's profile, a few times.
                if (++serverErrors > 5) {
                    toast("PikaBot: the trading service keeps failing; stopped after " + done + " trade(s)");
                    Log.w(tag, "trading service unavailable " + serverErrors + " times");
                    return;
                }
                Log.i(tag, "trading service unavailable (" + serverErrors + "); tapping OK and retrying");
                l = r.findExact(Collections.singletonList("OK"));
                if (l != null) g.tap(l.box); else g.back();
                picked = false;
                since = System.currentTimeMillis();
                last = "server error";
                pause(4000);
                continue;
            }
            if (shows(r, "ARE YOU SURE YOU WANT TO TRADE")) {
                step = "special";
                l = r.findExact(Collections.singletonList("NO"));
                if (l != null) g.tap(l.box); else g.back();
                pause(1500);
                g.back(); // back to the list from the Pokémon's page
                skip++;
                picked = false;
                Log.i(tag, "special trade/background: skipped; now slot " + skip);
            } else if (shows(r, "SENT OVER") || ((shows(r, "POWER UP") || shows(r, "POWERUP")) && shows(r, "STARDUST"))) {
                step = "received";
                done++;
                picked = false;
                Log.i(tag, "trade " + done + " done");
                pause(1500);
                g.tapAt(0.5f, 0.94f); // close the received Pokémon's page
                pause(2000);
            } else if ((l = button(r, "CONFIRM", 0.35f, 0.65f)) != null && button(r, "CANCEL", 0.30f, 0.75f) == null) {
                // Our own button reads exactly CONFIRM until we tap it; then it reads CONFIRMED
                // and CANCEL appears. The other trainer's "CONFIRMED" label must not stop us.
                step = "confirm";
                g.tap(l.box);
                pause(2000);
            } else if ((l = button(r, "NEXT", 0.70f, 0.97f)) != null) {
                step = "next";
                g.tap(l.box);
                pause(2000);
            } else if (shows(r, "SPECIAL TRADES REMAINING") || shows(r, "POKEMON") && cps(r).size() > 2) {
                step = "list";
                List<TextFinder.Line> cp = cps(r);
                if (picked && ++listReads < 3) {
                    pause(1500); // the Pokémon's page is opening
                } else if (cp.size() <= skip) {
                    // Nothing left on this side: leave the trade so the other phone stops too.
                    g.back();
                    pause(1500);
                    g.back();
                    toast("PikaBot: no Pokémon left to trade; " + done + " trade(s) done");
                    return;
                } else {
                    TextFinder.Line c = cp.get(skip);
                    g.tap(c.box.centerX(), c.box.centerY() + g.k() * 0.06f * r.height);
                    picked = true;
                    listReads = 0;
                    pause(2000);
                }
            } else if ((l = localTrade(r)) != null) {
                step = "profile";
                picked = false;
                g.tap(l.box.centerX(), l.box.centerY() - g.k() * 0.04f * r.height); // the icon above the label
                pause(3000);
            } else {
                step = shows(r, "WAITING") || shows(r, "CONFIRMED") ? "waiting" : "other";
                pause(1500);
            }
            if (!step.equals(last) || step.equals("received")) {
                last = step;
                since = System.currentTimeMillis();
            }
        }
        toast("PikaBot: " + done + " trade(s) done");
    }

    /** The LOCAL TRADE label on a friend's profile; the game writes it on two lines ("LOCAL", "TRADE"). */
    private static TextFinder.Line localTrade(TextFinder.Result r) {
        TextFinder.Line both = r.findContaining(Collections.singletonList("LOCAL TRADE"));
        if (both != null) return both;
        for (TextFinder.Line l : r.lines) {
            if (l.text.equals("LOCAL") && l.box.centerY() > 0.5f * r.height) return l;
        }
        return null;
    }

    /** A button by its exact label, between these heights (screen share). */
    private static TextFinder.Line button(TextFinder.Result r, String text, float y0, float y1) {
        for (TextFinder.Line l : r.lines) {
            float y = l.box.centerY() / r.height;
            if (l.text.equals(text) && y > y0 && y < y1) return l;
        }
        return null;
    }

    /** The "CP 449" labels of the Pokémon list, top row first, left to right. */
    private static List<TextFinder.Line> cps(TextFinder.Result r) {
        List<TextFinder.Line> out = new ArrayList<>();
        for (TextFinder.Line l : r.lines) {
            if (l.text.matches("CP ?\\d{2,5}") && l.box.centerY() > 0.15f * r.height) out.add(l);
        }
        float row = 0.03f * r.height * com.juancavr6.regibot.utils.ScreenShape.k(r.width, r.height);
        Collections.sort(out, (a, b) -> Math.abs(a.box.centerY() - b.box.centerY()) < row
                ? Float.compare(a.box.centerX(), b.box.centerX())
                : Float.compare(a.box.centerY(), b.box.centerY()));
        return out;
    }
}
