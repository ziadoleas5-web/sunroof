package com.sunroof.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Importa fotos: las gira si hace falta y las deja como máximo a 2400 px (el alto de tu pantalla). */
public final class Images {

    public static boolean importTo(Context c, Uri uri, File out, boolean keepAlpha) {
        try {
            int rot = 0;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                int o = new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
                rot = o == ExifInterface.ORIENTATION_ROTATE_90 ? 90 : o == ExifInterface.ORIENTATION_ROTATE_180 ? 180
                        : o == ExifInterface.ORIENTATION_ROTATE_270 ? 270 : 0;
            } catch (Exception ignored) { }
            BitmapFactory.Options opt = new BitmapFactory.Options();
            opt.inJustDecodeBounds = true;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, opt); }
            int sample = 1;
            while (Math.max(opt.outWidth, opt.outHeight) / (sample * 2) >= 2400) sample *= 2;
            opt = new BitmapFactory.Options();
            opt.inSampleSize = sample;
            Bitmap b;
            try (InputStream in = c.getContentResolver().openInputStream(uri)) { b = BitmapFactory.decodeStream(in, null, opt); }
            if (b == null) return false;
            float k = Math.min(1f, 2400f / Math.max(b.getWidth(), b.getHeight()));
            if (rot != 0 || k < 1f) {
                Matrix m = new Matrix();
                m.postScale(k, k);
                m.postRotate(rot);
                Bitmap r = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
                if (r != b) b.recycle();
                b = r;
            }
            try (FileOutputStream fo = new FileOutputStream(out)) {
                b.compress(keepAlpha ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, keepAlpha ? 100 : 95, fo);
            }
            b.recycle();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /** Proporción ancho/alto de una imagen guardada (para avisar si el recorte no coincide). */
    public static float aspect(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        return o.outHeight > 0 ? o.outWidth / (float) o.outHeight : 0;
    }

    public static void copy(File from, File to) {
        if (!from.exists()) { to.delete(); return; }
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Exception ignored) { }
    }
}
