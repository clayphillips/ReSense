package com.cleanframe.firetv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/**
 * A small, heavily blurred copy of a picture, drawn scaled up behind the dock as frosted glass.
 * Blurring 240 x 135 pixels in Java takes a few milliseconds, so any art gets matching glass
 * without live blur on the TV's animation path.
 */
final class Frost {
    private Frost() {}

    static Bitmap make(Bitmap src, Rect crop, int w, int h) {
        try {
            Bitmap small = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(small);
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            c.drawBitmap(src, crop, new Rect(0, 0, w, h), p);
            int[] px = new int[w * h];
            small.getPixels(px, 0, w, 0, 0, w, h);
            int[] tmp = new int[w * h];
            for (int pass = 0; pass < 3; pass++) {
                box(px, tmp, w, h, 4, true);
                box(tmp, px, w, h, 4, false);
            }
            // Slight desaturation and a soft lift, like CleanFrame's frosted fields.
            for (int i = 0; i < px.length; i++) {
                int v = px[i];
                int r = (v >> 16) & 255, g = (v >> 8) & 255, b = v & 255;
                int l = (r * 3 + g * 6 + b) / 10;
                r = (r * 9 + l) / 10; g = (g * 9 + l) / 10; b = (b * 9 + l) / 10;
                px[i] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
            small.setPixels(px, 0, w, 0, 0, w, h);
            return small;
        } catch (RuntimeException e) {
            return null;
        } catch (OutOfMemoryError e) {
            return null;
        }
    }

    /** One horizontal or vertical box-blur pass with clamped edges. */
    private static void box(int[] in, int[] out, int w, int h, int r, boolean horizontal) {
        int len = horizontal ? w : h, lines = horizontal ? h : w;
        int div = 2 * r + 1;
        for (int line = 0; line < lines; line++) {
            int sr = 0, sg = 0, sb = 0;
            for (int k = -r; k <= r; k++) {
                int v = in[idx(line, clamp(k, len), w, horizontal)];
                sr += (v >> 16) & 255; sg += (v >> 8) & 255; sb += v & 255;
            }
            for (int i = 0; i < len; i++) {
                out[idx(line, i, w, horizontal)] = 0xFF000000 | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = in[idx(line, clamp(i + r + 1, len), w, horizontal)];
                int sub = in[idx(line, clamp(i - r, len), w, horizontal)];
                sr += ((add >> 16) & 255) - ((sub >> 16) & 255);
                sg += ((add >> 8) & 255) - ((sub >> 8) & 255);
                sb += (add & 255) - (sub & 255);
            }
        }
    }

    private static int idx(int line, int i, int w, boolean horizontal) {
        return horizontal ? line * w + i : i * w + line;
    }

    private static int clamp(int i, int len) {
        return i < 0 ? 0 : (i >= len ? len - 1 : i);
    }
}
