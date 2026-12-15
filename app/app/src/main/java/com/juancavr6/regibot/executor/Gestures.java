package com.juancavr6.regibot.executor;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Bundle;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;

import com.juancavr6.regibot.services.ActionService;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Blocking gesture and screenshot helpers for the extra routines (gifts, gym berries, GO Plus).
 * Every method here must be called from the worker thread, never from the main thread.
 */
public class Gestures {

    private static final String TAG = "Gestures";

    private final ActionService service;

    public Gestures(ActionService service) {
        this.service = service;
    }

    /** Full display bounds, the same pixel space as screenshots and gestures. */
    public static Rect screenBounds(android.content.Context context) {
        WindowManager wm = context.getSystemService(WindowManager.class);
        return wm.getMaximumWindowMetrics().getBounds();
    }

    public int width() {
        return screenBounds(service).width();
    }

    public int height() {
        return screenBounds(service).height();
    }

    public boolean tap(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        p.lineTo(x, y);
        Log.v(TAG, "tap " + Math.round(x) + "," + Math.round(y));
        return stroke(p, 60);
    }

    /**
     * Taps several points at the same moment, one finger each (x1, y1, x2, y2, ...): used for
     * two accounts in split screen, like a thumb on each game.
     */
    public boolean tapMany(float[] xy) {
        if (xy.length < 2) return false;
        GestureDescription.Builder b = new GestureDescription.Builder();
        for (int i = 0; i + 1 < xy.length; i += 2) {
            Path p = new Path();
            p.moveTo(xy[i], xy[i + 1]);
            p.lineTo(xy[i], xy[i + 1]);
            b.addStroke(new GestureDescription.StrokeDescription(p, 0, 40));
        }
        return send(b.build(), 40);
    }

    public boolean tap(RectF box) {
        return tap(box.centerX(), box.centerY());
    }

    /** Height share for a phone-measured position on this screen (see ScreenShape). */
    public float ay(float y) {
        return com.juancavr6.regibot.utils.ScreenShape.adaptY(y, width(), height());
    }

    /** Phone height over this screen's height: scales height-based offsets (1 on the phone). */
    public float k() {
        return com.juancavr6.regibot.utils.ScreenShape.k(width(), height());
    }

    /** tapRel for a position measured on the phone: moved for this screen's shape. */
    public boolean tapAt(float rx, float ry) {
        return tapRel(rx, ay(ry));
    }

    /** swipeRel for positions measured on the phone. */
    public boolean swipeAt(float rx1, float ry1, float rx2, float ry2, long durationMs) {
        return swipeRel(rx1, ay(ry1), rx2, ay(ry2), durationMs);
    }

    /** zigzagRel for a band measured on the phone. */
    public boolean zigzagAt(float y0, float y1, int passes, long durationMs) {
        return zigzagRel(ay(y0), ay(y1), passes, durationMs);
    }

    /** Tap a point given as a fraction (0..1) of the screen. */
    public boolean tapRel(float rx, float ry) {
        return tap(rx * width(), ry * height());
    }

    public boolean swipe(float x1, float y1, float x2, float y2, long durationMs) {
        Path p = new Path();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        return stroke(p, durationMs);
    }

    public boolean swipeRel(float rx1, float ry1, float rx2, float ry2, long durationMs) {
        int w = width(), h = height();
        return swipe(rx1 * w, ry1 * h, rx2 * w, ry2 * h, durationMs);
    }

    /**
     * One finger zigzagging left and right across a band of the screen, like the user does in
     * the charged-move bubble game: passes between x 0.2 and 0.8, drifting between y0 and y1.
     */
    public boolean zigzagRel(float y0, float y1, int passes, long durationMs) {
        int w = width(), h = height();
        Path p = new Path();
        p.moveTo(0.2f * w, y0 * h);
        for (int i = 1; i <= passes; i++) {
            float x = (i % 2 == 1 ? 0.8f : 0.2f) * w;
            float t = (float) i / passes;
            float y = (y0 + (y1 - y0) * (i % 4 < 2 ? t : 1 - t)) * h;
            p.lineTo(x, y);
        }
        return stroke(p, durationMs);
    }

    /**
     * Rubs back and forth over one spot, like the user petting their buddy: short diagonal strokes
     * between (cx-dx, cy+dy) and (cx+dx, cy-dy), one finger kept down the whole time.
     */
    /** Starts a rub (see rubRel) and returns straight away, so the screen can be watched meanwhile. */
    public boolean rubRelAsync(float cx, float cy, float dx, float dy, int passes, long durationMs) {
        int w = width(), h = height(); Path p = new Path(); p.moveTo(cx*w, cy*h);
        for (int i = 0; i < passes; i++) { float sg = (i % 2 == 0) ? -1f : 1f; p.lineTo((cx + sg*dx)*w, (cy - sg*dy)*h); }
        p.lineTo(cx*w, cy*h);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(1, durationMs)))
                .build();
        return service.dispatchGesture(gesture, null, null);
    }

    public boolean rubRel(float cx, float cy, float dx, float dy, int passes, long durationMs) {
        int w = width(), h = height();
        Path p = new Path();
        p.moveTo(cx * w, cy * h);
        for (int i = 0; i < passes; i++) {
            float s = (i % 2 == 0) ? -1f : 1f;
            p.lineTo((cx + s * dx) * w, (cy - s * dy) * h);
        }
        p.lineTo(cx * w, cy * h);
        return stroke(p, durationMs);
    }

    public void back() {
        service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK);
    }

    private boolean stroke(Path path, long durationMs) {
        return send(new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, Math.max(1, durationMs)))
                .build(), durationMs);
    }

    private boolean send(GestureDescription gesture, long durationMs) {
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] completed = {false};
        boolean sent = service.dispatchGesture(gesture, new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                completed[0] = true;
                latch.countDown();
            }

            @Override
            public void onCancelled(GestureDescription g) {
                latch.countDown();
            }
        }, null);
        if (!sent) return false;
        try {
            latch.await(durationMs + 3000, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return completed[0];
    }

    /**
     * Types text into the focused text field (Pokémon GO's search box is a normal Android text
     * field with an OK button), then presses OK, or Enter if there is no OK button.
     * Returns false if no text field has focus.
     */
    public boolean typeText(String text) {
        AccessibilityNodeInfo field = service.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        if (field == null || !field.isEditable()) {
            Log.w(TAG, "no focused text field");
            return false;
        }
        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text);
        if (!field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            Log.w(TAG, "could not set the text");
            return false;
        }
        sleep(400);
        AccessibilityNodeInfo root = service.getRootInActiveWindow();
        if (root != null) {
            List<AccessibilityNodeInfo> ok = root.findAccessibilityNodeInfosByText("OK");
            for (AccessibilityNodeInfo n : ok) {
                if (n.isClickable() && "OK".contentEquals(n.getText() == null ? "" : n.getText().toString().trim())
                        && n.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true;
                }
            }
        }
        return field.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Takes a screenshot and waits for it. Returns null if it failed. */
    public Bitmap capture() {
        for (int attempt = 0; attempt < 4; attempt++) {
            final CountDownLatch latch = new CountDownLatch(1);
            final Bitmap[] out = {null};
            final int[] error = {0};
            service.takeScreenshot(Display.DEFAULT_DISPLAY, service.mainExecutor,
                    new AccessibilityService.TakeScreenshotCallback() {
                        @Override
                        public void onSuccess(@NonNull AccessibilityService.ScreenshotResult result) {
                            try {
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
                            error[0] = errorCode;
                            latch.countDown();
                        }
                    });
            try {
                latch.await(3000, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
            if (out[0] != null) return out[0];
            // Screenshots are rate limited (about 3 per second); wait and retry.
            Log.w(TAG, "screenshot failed, code " + error[0]);
            try {
                Thread.sleep(400);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }
}
