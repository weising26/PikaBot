package com.juancavr6.regibot.executor.extras;

import android.util.Log;
import com.juancavr6.regibot.controller.ExtrasSettings;
import com.juancavr6.regibot.executor.ActionLooper;
import com.juancavr6.regibot.executor.Gestures;
import com.juancavr6.regibot.ml.TextFinder;
import com.juancavr6.regibot.services.ActionService;
import com.juancavr6.regibot.utils.CrashLogger;
import java.util.Collections;

/**
 * Starts the user's route on demand (the green flag button on the bar), from the user's
 * recorded demo (Xiaomi 1280x2772):
 * map › Nearby (binoculars, 0.86,0.94) › ROUTE tab › SEE NEARBY ROUTES › KNOWN tab › drag the
 * list up › the route by name › FOLLOW › "<name> started!". If the route isn't under KNOWN it
 * also looks under ALL. Ending the route is left to the user.
 */
public class RouteRoutine extends Routine {

    public RouteRoutine(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("RouteRoutine", service, looper, g, ocr, s);
    }

    public void run() {
        try {
            start();
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
    }

    private static String key(String s) {
        return TextFinder.normalise(s).replace(" ", "");
    }

    private static boolean matches(String text, String want) {
        String k = key(text);
        if (k.isEmpty()) return false;
        if (k.contains(want)) return true;
        return want.length() >= 10 && k.startsWith(want.substring(0, 10));
    }

    private void start() throws Abort {
        String name = s.routeName();
        String want = key(name);
        if (want.isEmpty()) {
            toast("PikaBot: set the route name in Parameters › Routes");
            return;
        }
        toast("PikaBot: starting route " + name);
        if (!exitToMap()) return;

        g.tapRel(0.86f, 0.94f); // Nearby (binoculars)
        pause(2000);
        TextFinder.Line see = null;
        for (int i = 0; i < 3 && see == null; i++) {
            TextFinder.Result r = read();
            see = r.findContaining(Collections.singletonList("SEE NEARBY ROUTES"));
            if (see == null) {
                // Nearby opened on another tab: tap ROUTE at the top.
                TextFinder.Line tab = null;
                for (TextFinder.Line l : r.lines) {
                    if ((l.text.equals("ROUTE") || l.text.equals("ROUTES")) && l.box.centerY() < 0.3f * r.height) tab = l;
                }
                if (tab != null) g.tap(tab.box); else g.tapRel(0.85f, 0.15f);
                pause(1500);
            }
        }
        if (see == null) {
            toast("PikaBot: couldn't find Routes in Nearby");
            exitToMap();
            return;
        }
        g.tap(see.box);
        pause(2500);

        TextFinder.Line route = findRoute(want, "KNOWN");
        if (route == null) route = findRoute(want, "ALL");
        if (route == null) {
            toast("PikaBot: route " + name + " not in the list");
            exitToMap();
            return;
        }
        g.tap(route.box);
        pause(2500);

        TextFinder.Line follow = null;
        for (int i = 0; i < 3 && follow == null; i++) {
            TextFinder.Result r = read();
            for (TextFinder.Line l : r.lines) {
                if (l.text.equals("FOLLOW") && l.box.centerY() > 0.5f * r.height) follow = l;
            }
            if (follow == null) pause(1200);
        }
        if (follow == null) {
            toast("PikaBot: no FOLLOW button (too far from the start of " + name + "?)");
            Log.w(tag, "FOLLOW not shown");
            return;
        }
        g.tap(follow.box);
        pause(2500);
        TextFinder.Result r = read();
        if (shows(r, "STARTED") || shows(r, "FOLLOW THE PATH")) {
            toast("PikaBot: route " + name + " started");
            Log.i(tag, "route started");
        } else {
            toast("PikaBot: tapped FOLLOW on " + name);
            Log.i(tag, "tapped FOLLOW; start message not read");
        }
    }

    /** Opens a tab of the routes list (KNOWN or ALL) and scrolls it looking for the route. */
    private TextFinder.Line findRoute(String want, String tab) throws Abort {
        TextFinder.Result r = read();
        for (TextFinder.Line l : r.lines) {
            if (l.text.matches(tab + "( \\d+)?")) {
                g.tap(l.box);
                pause(1500);
                break;
            }
        }
        // It may already be in sight before the list is dragged up.
        r = read();
        for (TextFinder.Line l : r.lines) {
            if (matches(l.text, want) && l.box.centerY() > 0.15f * r.height) {
                Log.i(tag, "found " + l.text + " under " + tab);
                return l;
            }
        }
        g.swipeRel(0.53f, 0.95f, 0.60f, 0.45f, 1200); // drag the list up, like the user, slowly
        pause(1200);
        for (int page = 0; page < 16; page++) {
            r = read();
            for (TextFinder.Line l : r.lines) {
                if (matches(l.text, want) && l.box.centerY() > 0.15f * r.height) {
                    Log.i(tag, "found " + l.text + " under " + tab);
                    return l;
                }
            }
            // Scroll slowly, about two routes at a time, so the list doesn't fling past the route.
            g.swipeRel(0.5f, 0.82f, 0.5f, 0.60f, 1500);
            pause(1000);
        }
        Log.w(tag, "route not under " + tab);
        return null;
    }
}
