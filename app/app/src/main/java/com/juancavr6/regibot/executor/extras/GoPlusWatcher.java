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

/**
 * Watches the GO Plus / Plus+ icon on the map and taps it when it shows as disconnected.
 *
 * Seen on the phone: connected, the icon has a bright red top, a white bottom and signal arcs;
 * disconnected, it is faded red and blue. Tapping the faded icon shows "Connecting to Pokémon
 * GO Plus +..." and a spinner, and it connects within a few seconds. The icon must look
 * disconnected three times in a row (about 3 seconds) before the bot taps it, because tapping a
 * connected icon could disconnect it. The default spot is the top-right icon under the weather
 * icon; mark it if the icon is elsewhere on your phone.
 */
public class GoPlusWatcher extends Routine {

    private static final long BACKOFF_MS = 5 * 60_000L;

    private long nextCheck = 0;
    private int failedTaps = 0;

    public GoPlusWatcher(ActionService service, ActionLooper looper, Gestures g, TextFinder ocr, ExtrasSettings s) {
        super("GoPlusWatcher", service, looper, g, ocr, s);
    }

    /** Checks the icon on a map screenshot. Returns true if it spent time on screen actions. */
    /** True when GO Plus is switched on and its next look is due. */
    public boolean isDue() {
        return s.goPlusEnabled() && System.currentTimeMillis() >= nextCheck;
    }

    public boolean check(Bitmap mapShot) {
        if (!s.goPlusEnabled()) return false;
        long now = System.currentTimeMillis();
        if (now < nextCheck) return false;
        nextCheck = now + s.goPlusIntervalMs();

        ExtrasSettings.Spot icon = s.spot(Anchor.GO_PLUS_ICON);
        float[] look = ScreenColors.goPlusLook(mapShot, icon.x, icon.y);
        if (look[0] != 0) {
            // Connected, or the icon wasn't recognised: never tap then, because tapping a
            // connected icon disconnects it.
            if (look[0] == 1) failedTaps = 0;
            else Log.d(tag, "GO Plus icon not recognised near its spot; not tapping");
            return false;
        }

        try {
            for (int i = 0; i < 2; i++) {
                pause(1500);
                Bitmap b = shot();
                if (!"mapScreen".equals(looper.classifyScreen(b))) return true;
                look = ScreenColors.goPlusLook(b, icon.x, icon.y);
                if (look[0] != 0) return true; // connected again, or not clearly disconnected
                // A popup over the icon (e.g. the sleep summary) also hides it: clear it first.
                if (clearPopup(ocr.read(b))) return true;
            }

            toast("PikaBot: GO Plus disconnected, reconnecting");
            g.tap(look[1], look[2]); // the middle of the icon it found
            pause(2500);

            // Some versions show a prompt with a connect button instead of connecting at once.
            TextFinder.Result r = read();
            TextFinder.Line connect = r.findExact(s.words(ExtrasSettings.TEXT_CONNECT));
            if (connect != null) {
                g.tap(connect.box);
                pause(2000);
            }

            // "Connecting..." can take a while; wait up to 20 s for the connected look.
            for (int i = 0; i < 10; i++) {
                Bitmap after = shot();
                if ("mapScreen".equals(looper.classifyScreen(after))
                        && ScreenColors.goPlusConnected(after, icon.x, icon.y)) {
                    failedTaps = 0;
                    toast("PikaBot: GO Plus reconnected");
                    return true;
                }
                pause(2000);
            }
            if (++failedTaps >= 3) {
                Log.i(tag, "still disconnected after 3 tries, waiting 5 minutes");
                nextCheck = System.currentTimeMillis() + BACKOFF_MS;
                failedTaps = 0;
            }
        } catch (Abort a) {
            Log.i(tag, "stopped: " + a.getMessage());
        } catch (RuntimeException e) {
            CrashLogger.logCrash(e);
            Log.e(tag, "failed", e);
        }
        return true;
    }
}
