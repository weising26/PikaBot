package com.juancavr6.regibot.utils;

import android.graphics.Bitmap;
import android.graphics.Color;

/** Small colour checks on screenshots, used where no trained model exists. */
public class ScreenColors {

    /** Average colour (packed ARGB) of a square patch centred on a fractional point. */
    public static int averageColor(Bitmap bmp, float rx, float ry, float radiusFraction) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int cx = Math.round(rx * w), cy = Math.round(ry * h);
        int r = Math.max(2, Math.round(radiusFraction * w));
        long sr = 0, sg = 0, sb = 0, n = 0;
        for (int y = Math.max(0, cy - r); y <= Math.min(h - 1, cy + r); y += 2) {
            for (int x = Math.max(0, cx - r); x <= Math.min(w - 1, cx + r); x += 2) {
                int c = bmp.getPixel(x, y);
                sr += Color.red(c);
                sg += Color.green(c);
                sb += Color.blue(c);
                n++;
            }
        }
        if (n == 0) return Color.BLACK;
        return Color.rgb((int) (sr / n), (int) (sg / n), (int) (sb / n));
    }

    /**
     * Share (0..1) of clearly coloured pixels in a patch. A connected GO Plus icon is
     * coloured; a disconnected one is grey, which gives a share close to zero.
     */
    public static float colourfulShare(Bitmap bmp, float rx, float ry, float radiusFraction) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int cx = Math.round(rx * w), cy = Math.round(ry * h);
        int r = Math.max(2, Math.round(radiusFraction * w));
        float[] hsv = new float[3];
        int coloured = 0, n = 0;
        for (int y = Math.max(0, cy - r); y <= Math.min(h - 1, cy + r); y++) {
            for (int x = Math.max(0, cx - r); x <= Math.min(w - 1, cx + r); x++) {
                Color.colorToHSV(bmp.getPixel(x, y), hsv);
                if (hsv[1] > 0.35f && hsv[2] > 0.25f) coloured++;
                n++;
            }
        }
        return n == 0 ? 0f : (float) coloured / n;
    }

    /** Mean brightness (max of R, G, B; 0..255) of a square patch, radius as a fraction of the width. */
    public static float brightness(Bitmap bmp, float rx, float ry, float radiusFraction) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int cx = Math.round(rx * w), cy = Math.round(ry * h);
        int r = Math.max(2, Math.round(radiusFraction * w));
        long sum = 0;
        int n = 0;
        for (int y = Math.max(0, cy - r); y <= Math.min(h - 1, cy + r); y += 2) {
            for (int x = Math.max(0, cx - r); x <= Math.min(w - 1, cx + r); x += 2) {
                int c = bmp.getPixel(x, y);
                sum += Math.max(Color.red(c), Math.max(Color.green(c), Color.blue(c)));
                n++;
            }
        }
        return n == 0 ? 0f : (float) sum / n;
    }

    /** Euclidean RGB distance, 0..441. */
    public static double distance(int c1, int c2) {
        int dr = Color.red(c1) - Color.red(c2);
        int dg = Color.green(c1) - Color.green(c2);
        int db = Color.blue(c1) - Color.blue(c2);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    /** Mean per-channel difference (0..255) between two screenshots, on 32x32 thumbnails. */
    public static float screenDifference(Bitmap a, Bitmap b) {
        if (a == null || b == null) return 255f;
        Bitmap ta = Bitmap.createScaledBitmap(a, 32, 32, true);
        Bitmap tb = Bitmap.createScaledBitmap(b, 32, 32, true);
        long sum = 0;
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                int ca = ta.getPixel(x, y), cb = tb.getPixel(x, y);
                sum += Math.abs(Color.red(ca) - Color.red(cb))
                        + Math.abs(Color.green(ca) - Color.green(cb))
                        + Math.abs(Color.blue(ca) - Color.blue(cb));
            }
        }
        return sum / (32f * 32f * 3f);
    }

    /**
     * Filled share (0..1) of the Max Meter arc at the top of a Max Battle (bright pink part).
     * Measured on a 1280x2772 screen: arc centred at (0.498w, 0.1245h), radius about 0.086w,
     * from the left end (about 188 degrees) over the top to the right end (about 355 degrees).
     * The last sample is the right end, so 1.0 means full and about 0.97 means "almost full".
     */
    public static float maxMeterFill(Bitmap bmp) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        float cx = 0.498f * w, cy = 0.1245f * h;
        int points = 0, pink = 0;
        for (int deg = 185; deg <= 355; deg += 5) {
            double a = Math.toRadians(deg);
            boolean hit = false;
            for (float r = 0.074f * w; r <= 0.098f * w && !hit; r += 0.0023f * w) {
                int x = Math.round(cx + r * (float) Math.cos(a));
                int y = Math.round(cy + r * (float) Math.sin(a));
                if (x < 0 || y < 0 || x >= w || y >= h) continue;
                int c = bmp.getPixel(x, y);
                hit = Color.red(c) > 200 && Color.green(c) < 90 && Color.blue(c) > 90;
            }
            points++;
            if (hit) pink++;
        }
        return pink / (float) points;
    }

    /**
     * True if the GO Plus+ icon centred at (rx, ry) shows as connected: a connected icon has a
     * bright red top and a white bottom; a disconnected or connecting one is faded red/blue.
     */
    /**
     * Finds the GO Plus / Plus+ icon near its spot (searching the right edge, 9% of the height
     * above and below, so it works on tablets too) and reads its look.
     * Returns {state, x, y}: state 1 connected (bright red top), 0 disconnected (faded mauve top
     * and light blue bottom, no bright red), -1 not recognised; x, y is the icon's centre (pixels).
     * Measured on a Redmi Pad: connected (255,40,40)-ish red; disconnected (150,97,122) and
     * (87,158,216).
     */
    public static float[] goPlusLook(Bitmap bmp, float rx, float ry) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int x0 = Math.round(0.78f * w), y0 = Math.max(0, Math.round((ry - 0.09f) * h));
        int y1 = Math.min(h, Math.round((ry + 0.09f) * h));
        java.util.List<int[]> red = new java.util.ArrayList<>(), mauve = new java.util.ArrayList<>(),
                blue = new java.util.ArrayList<>();
        for (int y = y0; y < y1; y += 2) {
            for (int x = x0; x < w; x += 2) {
                int c = bmp.getPixel(x, y);
                int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                if (r > 200 && g < 90 && b < 90) red.add(new int[]{x, y});
                else if (r > 120 && r < 190 && g > 70 && g < 130 && b > 95 && b < 160 && r - g > 30)
                    mauve.add(new int[]{x, y});
                else if (b > 170 && b - r > 60 && g > 120 && g < 200) blue.add(new int[]{x, y});
            }
        }
        int min = Math.max(20, Math.round(0.02f * w * 0.02f * w / 4f));
        float big = 0.15f * w;
        // Connected: a compact patch of bright red (the icon's top).
        if (red.size() >= min) {
            int[] bx = box(red);
            if (bx[2] - bx[0] < big && bx[3] - bx[1] < big) {
                return new float[]{1, (bx[0] + bx[2]) / 2f, (bx[1] + bx[3]) / 2f};
            }
        }
        // Disconnected: a compact faded-red top with light blue right under it, and no bright red.
        if (mauve.size() >= min / 2) {
            int[] bx = box(mauve);
            if (bx[2] - bx[0] < big && bx[3] - bx[1] < big) {
                int hh = Math.max(bx[3] - bx[1], 4);
                int nb = 0, nr = 0;
                for (int[] q : blue)
                    if (q[0] >= bx[0] - hh / 2 && q[0] <= bx[2] + hh / 2 && q[1] >= bx[1] && q[1] <= bx[3] + 2 * hh) nb++;
                for (int[] q : red)
                    if (q[0] >= bx[0] - hh && q[0] <= bx[2] + hh && q[1] >= bx[1] - hh && q[1] <= bx[3] + 2 * hh) nr++;
                if (nb >= min / 2 && nr < min / 4) {
                    return new float[]{0, (bx[0] + bx[2]) / 2f, (bx[1] + bx[3] + hh) / 2f};
                }
            }
        }
        return new float[]{-1, 0, 0};
    }

    /** 10th-90th percentile box of the points: {left, top, right, bottom}. */
    private static int[] box(java.util.List<int[]> pts) {
        int n = pts.size();
        int[] xs = new int[n], ys = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = pts.get(i)[0];
            ys[i] = pts.get(i)[1];
        }
        java.util.Arrays.sort(xs);
        java.util.Arrays.sort(ys);
        int lo = (int) (0.1f * n), hi = Math.min(n - 1, (int) (0.9f * n));
        return new int[]{xs[lo], ys[lo], xs[hi], ys[hi]};
    }

    public static boolean goPlusConnected(Bitmap bmp, float rx, float ry) {
        return goPlusLook(bmp, rx, ry)[0] == 1;
    }

    /** The old fixed-point test (phone only); kept for reference. */
    static boolean goPlusConnectedAtSpot(Bitmap bmp, float rx, float ry) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int red = 0, white = 0, n = 0;
        int cx = Math.round(rx * w);
        int top = Math.round((ry - 0.0105f) * h), bottom = Math.round((ry + 0.0115f) * h);
        int r = Math.max(2, Math.round(0.006f * w));
        for (int dy = -r; dy <= r; dy += 2) {
            for (int dx = -r; dx <= r; dx += 2) {
                int x = cx + dx;
                if (x < 0 || x >= w) continue;
                if (top + dy >= 0 && top + dy < h) {
                    int c = bmp.getPixel(x, top + dy);
                    if (Color.red(c) > 200 && Color.green(c) < 90 && Color.blue(c) < 90) red++;
                }
                if (bottom + dy >= 0 && bottom + dy < h) {
                    int c = bmp.getPixel(x, bottom + dy);
                    if (Color.red(c) > 225 && Color.green(c) > 225 && Color.blue(c) > 225) white++;
                }
                n++;
            }
        }
        return n > 0 && (red > n / 3 || white > n / 3);
    }

    /**
     * Filled share (0..1) of a gym defender's motivation heart inside a box (pixel bounds):
     * pink (253,88,128) is filled, dark grey (38,38,38) is empty. Returns -1 if no heart is seen.
     */
    public static float heartFill(Bitmap bmp, int left, int top, int right, int bottom) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int pink = 0, dark = 0;
        for (int y = Math.max(0, top); y < Math.min(h, bottom); y += 2) {
            for (int x = Math.max(0, left); x < Math.min(w, right); x += 2) {
                int c = bmp.getPixel(x, y);
                int r = Color.red(c), g = Color.green(c), b = Color.blue(c);
                if (Math.abs(r - 253) < 30 && Math.abs(g - 88) < 40 && Math.abs(b - 128) < 40) pink++;
                else if (r < 60 && g < 60 && b < 60 && Math.abs(r - g) < 10 && Math.abs(g - b) < 10) dark++;
            }
        }
        if (pink + dark < 50) return -1;
        return pink / (float) (pink + dark);
    }
}
