package com.sunroof.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Fotos que ya pusiste antes (con su recorte si lo tenían), para volver a elegirlas.
 * Se guardan las últimas 12.
 */
public final class History {
    private static final int MAX = 12;

    private static File dir(Context c) {
        File d = new File(c.getFilesDir(), "history");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Lista de la más nueva a la más vieja. */
    public static List<File> entries(Context c) {
        File[] fs = dir(c).listFiles(File::isDirectory);
        List<File> out = new ArrayList<>();
        if (fs == null) return out;
        Arrays.sort(fs, (a, b) -> b.getName().compareTo(a.getName()));
        for (File f : fs) if (new File(f, "bg.jpg").exists()) out.add(f);
        return out;
    }

    /** Guarda la foto de fondo actual como una entrada nueva. */
    public static void addCurrentBg(Context c) {
        Prefs p = new Prefs(c);
        if (!p.bgFile().exists()) return;
        File e = new File(dir(c), String.format("%015d", System.currentTimeMillis()));
        e.mkdirs();
        Images.copy(p.bgFile(), new File(e, "bg.jpg"));
        makeThumb(new File(e, "bg.jpg"), new File(e, "thumb.jpg"));
        trim(c);
    }

    /** El recorte se guarda junto a la foto más reciente. */
    public static void addCurrentCut(Context c) {
        Prefs p = new Prefs(c);
        List<File> es = entries(c);
        if (!p.cutFile().exists()) return;
        if (es.isEmpty()) { addCurrentBg(c); es = entries(c); if (es.isEmpty()) return; }
        Images.copy(p.cutFile(), new File(es.get(0), "cut.png"));
    }

    /** Vuelve a poner una foto anterior (y su recorte). */
    public static void restore(Context c, File e) {
        Prefs p = new Prefs(c);
        Images.copy(new File(e, "bg.jpg"), p.bgFile());
        File cut = new File(e, "cut.png");
        if (cut.exists()) { Images.copy(cut, p.cutFile()); p.put("depth", true); }
        else { p.cutFile().delete(); p.put("depth", false); }
        p.bumpImages();
    }

    public static boolean hasCut(File e) { return new File(e, "cut.png").exists(); }

    public static Bitmap thumb(File e) {
        File t = new File(e, "thumb.jpg");
        if (!t.exists()) makeThumb(new File(e, "bg.jpg"), t);
        return BitmapFactory.decodeFile(t.getAbsolutePath());
    }

    public static void delete(File e) {
        File[] fs = e.listFiles();
        if (fs != null) for (File f : fs) f.delete();
        e.delete();
    }

    private static void trim(Context c) {
        List<File> es = entries(c);
        for (int i = MAX; i < es.size(); i++) delete(es.get(i));
    }

    private static void makeThumb(File src, File out) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = 8;
            Bitmap b = BitmapFactory.decodeFile(src.getAbsolutePath(), o);
            if (b == null) return;
            int w = 150, h = Math.round(b.getHeight() * 150f / b.getWidth());
            Bitmap s = Bitmap.createScaledBitmap(b, w, h, true);
            try (FileOutputStream fo = new FileOutputStream(out)) { s.compress(Bitmap.CompressFormat.JPEG, 85, fo); }
            if (s != b) s.recycle();
            b.recycle();
        } catch (Exception ignored) { }
    }
}
