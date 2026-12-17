package com.juancavr6.regibot.executor.extras;

import com.juancavr6.regibot.executor.ActionLooper;
import com.juancavr6.regibot.executor.Gestures;

/**
 * Keeps tapping during a fight, on its own thread, while the routine reads the screen.
 *
 * The user's way: keep tapping on the charged move (power) button. Every tap is a fast attack,
 * and once the move is charged the same tap fires it. Reading the screen takes about two
 * seconds, so tapping between reads left long gaps; here the taps never wait for a read.
 *
 * The routine holds the tapper while it taps something itself (a dialog, a button), because a
 * new gesture cancels one that is still running. It stops by itself when PikaBot is paused
 * (Volume Up) or stopped.
 */
final class Tapper {

    private final Gestures g;
    private final ActionLooper looper;
    private final long gapMs;
    private final Object lock = new Object();
    /** Points to tap in turn, as screen shares: x1, y1, x2, y2, ... */
    private volatile float[] spots = new float[0];
    private volatile boolean on, alive;
    private Thread thread;

    Tapper(Gestures g, ActionLooper looper, long gapMs) {
        this.g = g;
        this.looper = looper;
        this.gapMs = gapMs;
    }

    /** Sets the points tapped in turn (screen shares x1, y1, x2, y2, ...). */
    void setSpots(float... xy) {
        spots = xy == null ? new float[0] : xy.clone();
    }

    /** Starts (or goes on) tapping. */
    void tap() {
        if (!alive) {
            alive = true;
            thread = new Thread(this::loop, "PikaBot-tapper");
            thread.setDaemon(true);
            thread.start();
        }
        on = true;
    }

    /** Stops tapping; returns once no tap of ours is still running, so the caller's own tap counts. */
    void hold() {
        on = false;
        synchronized (lock) {
            // waits for a tap in progress
        }
    }

    boolean tapping() {
        return on;
    }

    /** Stops the thread. Call in a finally block. */
    void stop() {
        on = false;
        alive = false;
        Thread t = thread;
        thread = null;
        if (t != null) t.interrupt();
        synchronized (lock) {
            // waits for a tap in progress
        }
    }

    private void loop() {
        int i = 0;
        while (alive) {
            if (!looper.isActive()) {
                on = false; // paused or stopped: never tap on behind the player's back
            }
            float[] s = spots;
            if (!on || s.length < 2) {
                sleep(40);
                continue;
            }
            synchronized (lock) {
                if (on && alive) {
                    int n = s.length / 2;
                    int k = (i++ % n) * 2;
                    g.tapRel(s[k], s[k + 1]);
                }
            }
            sleep(gapMs);
        }
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            // stop() interrupts; the loop checks alive
        }
    }
}
