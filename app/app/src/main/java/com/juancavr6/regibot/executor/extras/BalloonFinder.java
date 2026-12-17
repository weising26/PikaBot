package com.juancavr6.regibot.executor.extras;

import android.graphics.Bitmap;
import android.graphics.PointF;

import java.util.ArrayDeque;

/**
 * Finds a Team GO Rocket hot-air balloon on a map screenshot (measured on the user's POCO F4):
 * a red R shield (pure red, R 255 G 85-150 B 65-130, about 10% of the width, with the white R
 * letter and outline in it) on the lower part of a big dark slate-grey balloon.
 *
 * Steps: red patches of shield size in the middle of the screen; inside the patch some white
 * (the letter); above it, a block that is mostly the balloon's grey (grey to blue-grey, darker
 * than the map's roads and parks). Checked on 2,400 saved screenshots: the only hit on a map
 * screen was the balloon; red research stamps and battle screens also pass, so call this on the
 * map screen only. Updated for the POCO F7 (a smaller, bluer-lit balloon): the grey box follows
 * the shield's size, and the map beside the balloon must not be grey too (rainy maps are).
 */
final class BalloonFinder {

    private BalloonFinder() {}

    /** Centre of the balloon's R shield, in screenshot pixels, or null. */
    static PointF find(Bitmap bmp) {
        if (bmp == null) return null;
        int w = bmp.getWidth(), h = bmp.getHeight();
        int st = Math.max(2, w / 270);
        int y0 = (int) (h * 0.20f), y1 = (int) (h * 0.82f);
        int cols = w / st + 1, rows = (y1 - y0) / st + 1;
        boolean[] red = new boolean[cols * rows];
        for (int j = 0; j < rows; j++) {
            int y = y0 + j * st;
            if (y >= h) break;
            for (int i = 0; i < cols; i++) {
                int x = i * st;
                if (x < w && isRed(bmp.getPixel(x, y))) red[j * cols + i] = true;
            }
        }
        boolean[] seen = new boolean[red.length];
        ArrayDeque<Integer> stack = new ArrayDeque<>();
        PointF best = null;
        float bestGrey = 0f;
        for (int start = 0; start < red.length; start++) {
            if (!red[start] || seen[start]) continue;
            int minI = Integer.MAX_VALUE, maxI = -1, minJ = Integer.MAX_VALUE, maxJ = -1, n = 0;
            long sumI = 0, sumJ = 0;
            stack.push(start);
            seen[start] = true;
            while (!stack.isEmpty()) {
                int c = stack.pop();
                int i = c % cols, j = c / cols;
                n++;
                sumI += i;
                sumJ += j;
                minI = Math.min(minI, i); maxI = Math.max(maxI, i);
                minJ = Math.min(minJ, j); maxJ = Math.max(maxJ, j);
                int[] nb = {i > 0 ? c - 1 : -1, i < cols - 1 ? c + 1 : -1, j > 0 ? c - cols : -1, j < rows - 1 ? c + cols : -1};
                for (int q : nb) {
                    if (q >= 0 && red[q] && !seen[q]) {
                        seen[q] = true;
                        stack.push(q);
                    }
                }
            }
            float bw = (maxI - minI) * st / (float) w, bh = (maxJ - minJ) * st / (float) w;
            if (bw < 0.03f || bw > 0.15f || bh < 0.02f || bh > 0.12f) continue;
            if ((float) n * st * st < 0.0006f * w * w) continue;
            float cx = (float) sumI / n * st, cy = y0 + (float) sumJ / n * st;

            // The white R letter and outline inside the shield.
            int wn = 0, wt = 0;
            for (int y = y0 + minJ * st; y <= y0 + maxJ * st && y < h; y += st) {
                for (int x = minI * st; x <= maxI * st && x < w; x += st) {
                    wn++;
                    int c = bmp.getPixel(x, y);
                    if (Math.min(r(c), Math.min(g(c), b(c))) > 225) wt++;
                }
            }
            if (wt < 0.04f * wn) continue;

            // The balloon's grey above the shield. The balloon's size on screen follows the
            // shield's (smaller on the POCO F7 than on the F4), so the box is scaled by it.
            float k = Math.max(0.6f, Math.min(1.3f, bw / 0.10f));
            int gy0 = (int) (cy - 0.20f * k * w), gy1 = (int) (cy - 0.07f * k * w);
            int gn = 0, gt = 0;
            for (int y = gy0; y < gy1; y += st) {
                for (int x = (int) (cx - 0.07f * k * w); x < (int) (cx + 0.10f * k * w); x += st) {
                    if (x < 0 || y < 0 || x >= w || y >= h) continue;
                    gn++;
                    if (isBalloonGrey(bmp.getPixel(x, y))) gt++;
                }
            }
            float grey = gt / (float) Math.max(1, gn);
            // Beside the balloon the map shows through; in rain the whole map turns slate grey
            // (and the red marks of Rocket stops and raids then pass the checks above).
            float sw = 0.10f * k * w;
            int sn = 0, sg = 0;
            for (int y = gy0; y < gy1; y += st) {
                for (int side = 0; side < 2; side++) {
                    int x0 = (int) (side == 0 ? cx - 2.7f * sw : cx + 2.1f * sw);
                    int x1 = (int) (side == 0 ? cx - 2.1f * sw : cx + 2.7f * sw);
                    for (int x = x0; x < x1; x += st) {
                        if (x < 0 || y < 0 || x >= w || y >= h) continue;
                        sn++;
                        if (isBalloonGrey(bmp.getPixel(x, y))) sg++;
                    }
                }
            }
            float sideGrey = sg / (float) Math.max(1, sn);
            if (grey >= 0.65f && sideGrey < 0.25f && grey > bestGrey) {
                bestGrey = grey;
                best = new PointF(cx, cy);
            }
        }
        return best;
    }

    private static boolean isRed(int c) {
        return r(c) > 200 && g(c) < 140 && b(c) < 130 && r(c) - g(c) > 100;
    }

    /** Grey to blue-grey, not too light; the map's roads and parks are bluer or greener. */
    private static boolean isBalloonGrey(int c) {
        int r = r(c), g = g(c), b = b(c);
        int max = Math.max(r, Math.max(g, b));
        return max >= 35 && max <= 160 && g - r <= 45 && b - r <= 70 && r - b <= 10 && Math.abs(g - b) <= 30;
    }

    private static int r(int c) { return (c >> 16) & 0xFF; }
    private static int g(int c) { return (c >> 8) & 0xFF; }
    private static int b(int c) { return c & 0xFF; }
}
