package com.juancavr6.regibot.ml;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * On-device text reading (ML Kit, bundled model, no network) for game buttons such as
 * "SEND GIFT" or "OPEN" that the trained RegiBot models do not know.
 * Call {@link #read} from the worker thread only.
 */
public class TextFinder {

    private static final String TAG = "TextFinder";

    public static class Line {
        public final String text;       // normalised: upper case, letters/digits/spaces only
        public final String raw;
        public final RectF box;

        Line(String raw, Rect box) {
            this.raw = raw;
            this.text = normalise(raw);
            this.box = new RectF(box);
        }

        @Override
        public String toString() {
            return raw;
        }
    }

    /** Text found on one screenshot. */
    public static class Result {
        public final List<Line> lines;
        public final int width, height;

        Result(List<Line> lines, int width, int height) {
            this.lines = lines;
            this.width = width;
            this.height = height;
        }

        /**
         * Where one of the keywords sits as a whole word, even inside a longer line: OCR can
         * join neighbouring labels ("ADD FRIEND SEARCH"). The x position is estimated from
         * the word's place in the line. Null if not found.
         */
        public android.graphics.PointF findWord(List<String> keywords) {
            for (String k : keywords) {
                String nk = normalise(k);
                if (nk.isEmpty()) continue;
                for (Line l : lines) {
                    String t = " " + l.text + " ";
                    int i = t.indexOf(" " + nk + " ");
                    if (i < 0) continue;
                    float mid = (i + nk.length() / 2f) / Math.max(1, l.text.length());
                    return new android.graphics.PointF(l.box.left + mid * l.box.width(), l.box.centerY());
                }
            }
            return null;
        }

        /** First line that equals one of the keywords (after normalising). */
        public Line findExact(List<String> keywords) {
            for (String k : keywords) {
                String nk = normalise(k);
                if (nk.isEmpty()) continue;
                for (Line l : lines) if (l.text.equals(nk)) return l;
            }
            return null;
        }

        /** Line that contains one of the keywords as whole words; the shortest such line wins. */
        public Line findContaining(List<String> keywords) {
            Line best = null;
            for (String k : keywords) {
                String nk = normalise(k);
                if (nk.isEmpty()) continue;
                for (Line l : lines) {
                    if ((" " + l.text + " ").contains(" " + nk + " ")
                            && (best == null || l.text.length() < best.text.length())) {
                        best = l;
                    }
                }
            }
            return best;
        }

        public boolean contains(List<String> keywords) {
            return findContaining(keywords) != null;
        }

        /** Topmost line of at least 3 characters inside the given vertical band (fractions). */
        public Line topLineIn(float fromY, float toY) {
            Line best = null;
            for (Line l : lines) {
                float cy = l.box.centerY() / height;
                if (cy < fromY || cy > toY || l.text.length() < 3) continue;
                if (best == null || l.box.top < best.box.top) best = l;
            }
            return best;
        }

        @Override
        public String toString() {
            return lines.toString();
        }
    }

    private final TextRecognizer recognizer =
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

    public Result read(Bitmap bmp) {
        List<Line> lines = new ArrayList<>();
        if (bmp == null) return new Result(lines, 1, 1);
        try {
            Text text = Tasks.await(recognizer.process(InputImage.fromBitmap(bmp, 0)), 8, TimeUnit.SECONDS);
            for (Text.TextBlock block : text.getTextBlocks()) {
                for (Text.Line line : block.getLines()) {
                    if (line.getBoundingBox() != null) lines.add(new Line(line.getText(), line.getBoundingBox()));
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "text recognition failed", e);
        }
        Log.d(TAG, "read: " + lines);
        return new Result(lines, bmp.getWidth(), bmp.getHeight());
    }

    public void close() {
        recognizer.close();
    }

    public static String normalise(String s) {
        if (s == null) return "";
        // Drop accents so "Poké Ball" and an OCR reading of "Poke Ball" match.
        String plain = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
        String up = plain.toUpperCase(Locale.ROOT).replace('’', '\'');
        StringBuilder b = new StringBuilder();
        for (char c : up.toCharArray()) {
            if (Character.isLetterOrDigit(c) || c == '\'') b.append(c);
            else b.append(' ');
        }
        return b.toString().trim().replaceAll(" +", " ");
    }

    /** Splits a comma separated keyword setting. */
    public static List<String> keywords(String csv) {
        if (csv == null || csv.trim().isEmpty()) return Collections.emptyList();
        List<String> out = new ArrayList<>();
        for (String part : csv.split(",")) {
            if (!part.trim().isEmpty()) out.add(part.trim());
        }
        return out;
    }
}
