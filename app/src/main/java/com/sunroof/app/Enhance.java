package com.sunroof.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;

import java.io.File;
import java.io.FileOutputStream;

/**
 * "Mejorar calidad": si la foto es pequeña la agranda a la resolución de tu pantalla,
 * le da nitidez (máscara de enfoque) y un poco más de contraste y color.
 * Funciona sin internet, en el teléfono.
 */
public final class Enhance {

    public static boolean run(File f, boolean png, int screenW, int screenH) {
        try {
            Bitmap src = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (src == null) return false;
            // 1. agrandar si hace falta (para que cubra bien tu pantalla de 1080×2400)
            float need = Math.max(screenW / (float) src.getWidth(), screenH / (float) src.getHeight());
            Bitmap b = src;
            if (need > 1.05f) {
                float k = Math.min(Math.min(need, 3f), 2600f / Math.max(src.getWidth(), src.getHeight()));
                b = Bitmap.createScaledBitmap(src, Math.round(src.getWidth() * k), Math.round(src.getHeight() * k), true);
                if (b != src) src.recycle();
            }
            Bitmap out = b.copy(Bitmap.Config.ARGB_8888, true);
            if (out != b) b.recycle();

            // 2. nitidez: original + (original - desenfocado) * cantidad
            int w = out.getWidth(), h = out.getHeight();
            int[] px = new int[w * h];
            out.getPixels(px, 0, w, 0, 0, w, h);
            Bitmap blurred = out.copy(Bitmap.Config.ARGB_8888, true);
            Blur.boxBlur(blurred, Math.max(1, Math.round(Math.max(w, h) / 1200f)));
            int[] bl = new int[w * h];
            blurred.getPixels(bl, 0, w, 0, 0, w, h);
            blurred.recycle();
            float amt = .7f;
            for (int i = 0; i < px.length; i++) {
                int p = px[i], q = bl[i];
                int a = p >>> 24;
                int r = sharp((p >> 16) & 255, (q >> 16) & 255, amt);
                int g = sharp((p >> 8) & 255, (q >> 8) & 255, amt);
                int bb = sharp(p & 255, q & 255, amt);
                px[i] = (a << 24) | (r << 16) | (g << 8) | bb;
            }
            out.setPixels(px, 0, w, 0, 0, w, h);

            // 3. un poco más de contraste y color
            Bitmap fin = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            ColorMatrix cm = new ColorMatrix();
            cm.setSaturation(1.12f);
            float c = 1.06f, t = (1 - c) * 128;
            cm.postConcat(new ColorMatrix(new float[]{c, 0, 0, 0, t, 0, c, 0, 0, t, 0, 0, c, 0, t, 0, 0, 0, 1, 0}));
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setColorFilter(new ColorMatrixColorFilter(cm));
            new Canvas(fin).drawBitmap(out, 0, 0, p);
            out.recycle();

            try (FileOutputStream fo = new FileOutputStream(f)) {
                fin.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, png ? 100 : 96, fo);
            }
            fin.recycle();
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static int sharp(int o, int b, float amt) {
        int v = Math.round(o + (o - b) * amt);
        return v < 0 ? 0 : Math.min(255, v);
    }
}
