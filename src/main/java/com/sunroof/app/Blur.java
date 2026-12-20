package com.sunroof.app;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;

/** Desenfoque rápido: se reduce la imagen y se le aplica un "box blur" de 3 pasadas. */
public final class Blur {

    /** Devuelve una copia pequeña y desenfocada (factor 1/scaleDown). */
    public static Bitmap small(Bitmap src, int scaleDown, int radius) {
        int w = Math.max(4, src.getWidth() / scaleDown), h = Math.max(4, src.getHeight() / scaleDown);
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        c.drawBitmap(src, new Rect(0, 0, src.getWidth(), src.getHeight()), new Rect(0, 0, w, h), p);
        boxBlur(out, radius);
        return out;
    }

    public static void boxBlur(Bitmap bmp, int r) {
        if (r < 1) return;
        int w = bmp.getWidth(), h = bmp.getHeight();
        int[] a = new int[w * h], b = new int[w * h];
        bmp.getPixels(a, 0, w, 0, 0, w, h);
        for (int pass = 0; pass < 3; pass++) {
            pass(a, b, w, h, r, true);
            pass(b, a, w, h, r, false);
        }
        bmp.setPixels(a, 0, w, 0, 0, w, h);
    }

    private static void pass(int[] in, int[] out, int w, int h, int r, boolean horiz) {
        int len = horiz ? w : h, lines = horiz ? h : w;
        int div = r * 2 + 1;
        for (int line = 0; line < lines; line++) {
            int sa = 0, sr = 0, sg = 0, sb = 0;
            for (int k = -r; k <= r; k++) {
                int px = in[idx(Math.max(0, Math.min(len - 1, k)), line, w, horiz)];
                sa += px >>> 24; sr += (px >> 16) & 255; sg += (px >> 8) & 255; sb += px & 255;
            }
            for (int k = 0; k < len; k++) {
                out[idx(k, line, w, horiz)] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                int add = in[idx(Math.min(len - 1, k + r + 1), line, w, horiz)];
                int rem = in[idx(Math.max(0, k - r), line, w, horiz)];
                sa += (add >>> 24) - (rem >>> 24);
                sr += ((add >> 16) & 255) - ((rem >> 16) & 255);
                sg += ((add >> 8) & 255) - ((rem >> 8) & 255);
                sb += (add & 255) - (rem & 255);
            }
        }
    }

    private static int idx(int k, int line, int w, boolean horiz) {
        return horiz ? line * w + k : k * w + line;
    }
}
