package com.juancavr6.regibot.executor;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import androidx.annotation.NonNull;
import com.juancavr6.regibot.services.ActionService;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Times the throw for an Excellent. Measured on the user's phone (screen recording of an
 * encounter): the coloured circle shrinks steadily from full size to about 14% in about
 * 1.9 s, then jumps back to full, over and over, whether or not the ball is held; it freezes
 * when the ball is flicked. Excellent is under 25%, so only the last ~0.2 s of each cycle.
 *
 * Two screenshots of the circle give its shrink speed in pixels per second. As it always
 * shrinks at about {@link #SHRINK} of its full size per second, that also gives the full size,
 * and so the moment it will be at {@link #TARGET}. The throw is then started just before that.
 * If the circle can't be followed (hidden while the Pokémon attacks or moves, or a colour it
 * can't tell from the background), it gives up after a few seconds and the normal throw goes.
 */
public class ExcellentThrow {

    private static final String TAG = "ExcellentThrow";
    /** Share of the full circle lost per second. */
    static final float SHRINK = 0.466f;
    /** Size to freeze the circle at: inside Excellent (< 25%), before it jumps back (~14%). */
    static final float TARGET = 0.20f;
    /** Longest it waits for a good moment. */
    static final long MAX_WAIT_MS = 5000;

    private final ActionService service;

    public ExcellentThrow(ActionService service) {
        this.service = service;
    }

    /** Where to aim and when: the circle's centre (screen px) and the uptime (ms) to start the flick. */
    public static class Plan {
        public final float cx, cy;
        public final long startAt;
        Plan(float cx, float cy, long startAt) { this.cx = cx; this.cy = cy; this.startAt = startAt; }
    }

    /**
     * Follows the circle around the Pokémon and returns when to start the flick so it freezes
     * at {@link #TARGET}; {@code leadMs} is how long after starting the flick the circle freezes.
     * Null if the circle couldn't be followed.
     */
    public Plan plan(RectF box, long leadMs) {
        long deadline = SystemClock.uptimeMillis() + MAX_WAIT_MS;
        float prevR = -1;
        long prevT = 0;
        while (SystemClock.uptimeMillis() < deadline) {
            long[] when = new long[1];
            Bitmap b = capture(when);
            if (b == null) continue;
            float[] ring = ring(b, box);
            b.recycle();
            if (ring == null) {
                prevR = -1;
                continue;
            }
            float r = ring[2];
            long t = when[0];
            if (prevR > 0 && t > prevT) {
                float rate = (prevR - r) * 1000f / (t - prevT); // px per second, shrinking
                if (r > prevR * 1.1f || rate <= 0) {
                    // It jumped back to full in between: start again from this sample.
                    prevR = r;
                    prevT = t;
                    continue;
                }
                float full = rate / SHRINK;
                if (full < r || full > 6 * r + 1) {
                    // Implausible speed (noise): take a fresh pair.
                    prevR = r;
                    prevT = t;
                    continue;
                }
                long freezeAt = t + Math.round((r - TARGET * full) * 1000f / rate);
                long startAt = freezeAt - leadMs;
                long now = SystemClock.uptimeMillis();
                Log.i(TAG, String.format("circle %.0f px of ~%.0f (%.0f%%), %.0f px/s; freeze in %d ms",
                        r, full, 100f * r / full, rate, freezeAt - now));
                if (startAt >= now) return new Plan(ring[0], ring[1], startAt);
                // Too late in this cycle: wait for it to jump back and try the next one.
                prevR = -1;
                continue;
            }
            prevR = r;
            prevT = t;
        }
        Log.i(TAG, "couldn't follow the circle; normal throw");
        return null;
    }

    /**
     * The coloured circle around the Pokémon: {centre x, centre y, radius} in screen px, or null.
     * Looks in a square around the Pokémon's box for bright, strongly coloured pixels that
     * aren't grass green (very bright saturated green, for a green circle, still counts).
     */
    static float[] ring(Bitmap b, RectF box) {
        int w = b.getWidth(), h = b.getHeight();
        float half = Math.max(box.width(), box.height()) * 1.1f;
        int x0 = Math.max(0, (int) (box.centerX() - half)), x1 = Math.min(w, (int) (box.centerX() + half));
        int y0 = Math.max(0, (int) (box.centerY() - half)), y1 = Math.min(h, (int) (box.centerY() + half));
        int step = Math.max(2, w / 320);
        int cap = ((x1 - x0) / step + 1) * ((y1 - y0) / step + 1);
        if (cap <= 0) return null;
        float[] xs = new float[cap], ys = new float[cap];
        int n = 0;
        float[] hsv = new float[3];
        for (int y = y0; y < y1; y += step) {
            for (int x = x0; x < x1; x += step) {
                Color.colorToHSV(b.getPixel(x, y), hsv);
                boolean warm = hsv[1] > 0.6f && hsv[2] > 0.7f && (hsv[0] < 62 || hsv[0] > 300);
                boolean green = hsv[1] > 0.8f && hsv[2] > 0.9f && hsv[0] >= 62 && hsv[0] < 170;
                if (warm || green) { xs[n] = x; ys[n] = y; n++; }
            }
        }
        if (n < 12) return null;
        float cx = median(xs, n), cy = median(ys, n);
        float[] d = new float[n];
        for (int i = 0; i < n; i++) d[i] = (float) Math.hypot(xs[i] - cx, ys[i] - cy);
        float r = median(d, n);
        // A ring: most points near the same distance from the centre.
        int on = 0;
        for (int i = 0; i < n; i++) if (Math.abs(d[i] - r) < 0.25f * r + 2 * step) on++;
        if (r < 3 * step || on < 0.6f * n) return null;
        return new float[]{cx, cy, r};
    }

    private static float median(float[] v, int n) {
        float[] c = Arrays.copyOf(v, n);
        Arrays.sort(c);
        return c[n / 2];
    }

    /** A screenshot and (in when[0]) the uptime in ms it shows, as near as can be told. */
    private Bitmap capture(long[] when) {
        final CountDownLatch latch = new CountDownLatch(1);
        final Bitmap[] out = {null};
        final long[] stamp = {0, 0};
        final long asked = SystemClock.uptimeMillis();
        service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor,
                new AccessibilityService.TakeScreenshotCallback() {
                    @Override
                    public void onSuccess(@NonNull AccessibilityService.ScreenshotResult result) {
                        try {
                            stamp[0] = result.getTimestamp();
                            stamp[1] = SystemClock.uptimeMillis();
                            Bitmap hw = Bitmap.wrapHardwareBuffer(result.getHardwareBuffer(), result.getColorSpace());
                            if (hw != null) out[0] = hw.copy(Bitmap.Config.ARGB_8888, false);
                        } catch (RuntimeException e) {
                            Log.e(TAG, "screenshot conversion failed", e);
                        } finally {
                            result.getHardwareBuffer().close();
                            latch.countDown();
                        }
                    }

                    @Override
                    public void onFailure(int errorCode) {
                        stamp[1] = -errorCode;
                        latch.countDown();
                    }
                });
        try {
            latch.await(2000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
        if (out[0] == null) {
            // Rate limited (about 3 a second): wait a little; the caller tries again.
            SystemClock.sleep(150);
            return out[0];
        }
        // The frame's own time, if it reads as uptime (ns or ms); otherwise between ask and answer.
        long got = stamp[1], ts = stamp[0];
        long t = asked + (got - asked) / 3;
        if (ts / 1_000_000L >= asked - 1000 && ts / 1_000_000L <= got) t = ts / 1_000_000L;
        else if (ts >= asked - 1000 && ts <= got) t = ts;
        when[0] = t;
        return out[0];
    }
}
