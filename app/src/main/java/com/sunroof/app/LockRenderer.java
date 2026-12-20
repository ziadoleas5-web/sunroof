package com.sunroof.app;

import android.app.AlarmManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LightingColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.format.DateFormat;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Dibuja la pantalla de bloqueo por capas ya preparadas (fondo, reloj, recorte, widgets),
 * así cada fotograma solo pega imágenes: rápido y sin calentar el teléfono.
 * Medidas en "puntos" de una pantalla de 360 de ancho, como en el simulador.
 */
public class LockRenderer {
    public static final float PAR_ZOOM = 1.09f;

    // Una sola copia para la pantalla de bloqueo y el editor: queda lista en memoria.
    private static LockRenderer shared;
    public static synchronized LockRenderer shared(Context c) {
        if (shared == null) shared = new LockRenderer(c.getApplicationContext());
        return shared;
    }

    private final Context ctx;
    private final Prefs prefs;
    public int W, H;
    public float u;

    // capas
    private Bitmap bg, cut, sceneBlur, bubbleBlur, clockN, clockD, chrome;
    private int clockLeft, clockTop, chromeTop;
    public float clockBottomPx;
    private String builtKey = "", chromeKey = "";
    private long builtImgVer = -1;
    private int builtW = -1, builtH = -1;
    private float builtBright = -1;
    /** Mientras arrastras un control en el editor: reloj rápido, sin cristal. */
    public boolean fast = false;

    // color medio del fondo
    public int avgR = 200, avgG = 170, avgB = 140;
    public float avgLum = .65f;

    // datos de los widgets
    public volatile int battery = -1;
    public volatile boolean charging;
    public volatile int earbuds = -1;
    public volatile String earbudsName = "Mis audífonos";
    public volatile boolean torch;
    /** Xiaomi ya te reconoció (cara o huella): se muestra el candado abierto. */
    public volatile boolean unlockedHint;

    private String dateCacheKey = "", dateCache = "";

    public LockRenderer(Context c) {
        ctx = c;
        prefs = new Prefs(c);
    }

    // ---------- posiciones ----------
    public float baseH() { return Fonts.ALL[prefs.font()].tall ? 262 : 96; }
    public float clockH() { return baseH() * prefs.stretch(); }
    public static final float DATE_Y = 52, DATE_H = 30, CLOCK_TOP = 96, ICONS_Y = 520, WIDGETS_Y = 572, WIDGETS_H = 84;
    public float scY() { return H / u - 62; }
    public static final float SC_L = 52, SC_R = 308, SC_RAD = 25;

    public static float maxStretch(Prefs p) { return Fonts.ALL[p.font()].tall ? 2.6f : 3.4f; }

    // ---------- color ----------
    public int clockColor() {
        int c = prefs.color();
        if (c != Prefs.COLOR_AUTO) return c;
        if ("solido".equals(prefs.look())) return avgLum > .55f ? mix(.55f, 25) : mix(.7f, 255);
        return mix(.55f, 255);
    }
    private int mix(float t, int to) {
        return Color.rgb(Math.round(avgR + (to - avgR) * t), Math.round(avgG + (to - avgG) * t), Math.round(avgB + (to - avgB) * t));
    }
    public int bubbleColor() {
        return avgLum > .55f ? Color.argb(230, Math.round(avgR * .65f + 30 * .35f), Math.round(avgG * .65f + 30 * .35f), Math.round(avgB * .65f + 30 * .35f))
                : Color.argb(230, Math.round(avgR + (255 - avgR) * .25f), Math.round(avgG + (255 - avgG) * .25f), Math.round(avgB + (255 - avgB) * .25f));
    }

    public String timeText() {
        boolean h24 = DateFormat.is24HourFormat(ctx);
        return new SimpleDateFormat(h24 ? "H:mm" : "h:mm", Locale.getDefault()).format(new Date());
    }

    public String dateText() {
        String key = timeText() + battery + prefs.dateMode();
        if (key.equals(dateCacheKey)) return dateCache;
        String t = new SimpleDateFormat("EEE d 'de' MMM", new Locale("es")).format(new Date()).replace(".", "");
        t = t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1);
        String m = prefs.dateMode();
        if ("bateria".equals(m) && battery >= 0) t += "  ·  " + battery + "%";
        if ("alarma".equals(m)) { String a = nextAlarm(); if (a != null) t += "  ·  " + a; }
        dateCacheKey = key;
        dateCache = t;
        return t;
    }

    public String nextAlarm() {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        AlarmManager.AlarmClockInfo n = am != null ? am.getNextAlarmClock() : null;
        if (n == null) return null;
        boolean h24 = DateFormat.is24HourFormat(ctx);
        return new SimpleDateFormat(h24 ? "H:mm" : "h:mm", Locale.getDefault()).format(new Date(n.getTriggerTime()));
    }

    // ---------- construcción de capas ----------
    /** Prepara lo que haga falta. Casi gratis si nada cambió. */
    public synchronized void ensure(int w, int h) {
        if (w <= 0 || h <= 0) return;
        boolean sizeChanged = w != builtW || h != builtH;
        if (sizeChanged || prefs.imgVersion() != builtImgVer || bg == null || prefs.bright() != builtBright) {
            W = w; H = h; u = w / 360f;
            builtW = w; builtH = h; builtImgVer = prefs.imgVersion(); builtBright = prefs.bright();
            loadImages();
            builtKey = ""; chromeKey = "";
        }
        String key = timeText() + "|" + prefs.font() + "|" + prefs.weight() + "|" + prefs.look() + "|" + prefs.color()
                + "|" + prefs.stretch() + "|" + fast;
        if (!key.equals(builtKey)) { builtKey = key; buildClock(); }
        String ck = timeText() + "|" + battery + "|" + charging + "|" + torch + "|" + earbuds + "|" + earbudsName + "|"
                + String.join(",", prefs.widgets()) + "|" + prefs.btn() + "|" + prefs.left() + "|" + prefs.right();
        if (!ck.equals(chromeKey)) { chromeKey = ck; buildChrome(); }
    }

    public synchronized void invalidateAll() { builtImgVer = -1; builtKey = ""; chromeKey = ""; }
    public synchronized void invalidateClock() { builtKey = ""; chromeKey = ""; }

    private void loadImages() {
        int bw = Math.round(W * PAR_ZOOM), bh = Math.round(H * PAR_ZOOM);
        Bitmap src = decode(prefs.bgFile(), bw);
        if (bg != null) bg.recycle();
        bg = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bg);
        if (src != null) { coverInto(c, src, bw, bh); src.recycle(); }
        else drawDefaultBg(c, bw, bh);
        float dark = (1 - prefs.bright()) * 0.8f;
        if (dark > 0) c.drawColor(Color.argb(Math.round(dark * 255), 0, 0, 0));

        if (cut != null) cut.recycle();
        cut = null;
        Bitmap cs = decode(prefs.cutFile(), bw);
        if (cs != null) {
            cut = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas cc = new Canvas(cut);
            coverInto(cc, cs, bw, bh);
            cs.recycle();
            if (dark > 0) {
                Paint dp = new Paint();
                dp.setColor(Color.argb(Math.round(dark * 255), 0, 0, 0));
                dp.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
                cc.drawRect(0, 0, bw, bh, dp);
            }
        }

        Bitmap one = Bitmap.createScaledBitmap(bg, 1, 1, true);
        int px = one.getPixel(0, 0);
        avgR = Color.red(px); avgG = Color.green(px); avgB = Color.blue(px);
        avgLum = (0.2126f * avgR + 0.7152f * avgG + 0.0722f * avgB) / 255f;

        sceneBlur = Blur.small(bg, 4, Math.max(1, Math.round(1.1f * u / 4)));
        bubbleBlur = Blur.small(bg, 8, 4);
    }

    /** Fondo de pantalla muy difuminado (pantalla de Face ID y centro de notificaciones). */
    public Bitmap faceBackground() {
        if (bg == null) return null;
        Bitmap b = Blur.small(bg, 12, 6);
        Blur.boxBlur(b, 4);
        return b;
    }

    private void drawDefaultBg(Canvas c, int w, int h) {
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setShader(new LinearGradient(0, 0, w * .35f, h, new int[]{0xFFF6D9A8, 0xFFC9A27A, 0xFF6D5A4C, 0xFF1D1A22},
                new float[]{0, .3f, .55f, 1}, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, g);
        Paint l = new Paint(Paint.ANTI_ALIAS_FLAG);
        l.setStyle(Paint.Style.STROKE); l.setStrokeWidth(1.2f * w / 360f); l.setColor(0x40FFFFFF);
        for (int i = 0; i < 4; i++) {
            Path p = new Path();
            p.moveTo(w * (.1f + i * .2f), 0);
            p.cubicTo(w * (1.1f - i * .15f), h * .25f, w * (-.2f + i * .1f), h * .6f, w * (.9f - i * .05f), h);
            c.drawPath(p, l);
        }
    }

    private static void coverInto(Canvas c, Bitmap im, int w, int h) {
        float s = Math.max(w / (float) im.getWidth(), h / (float) im.getHeight());
        Matrix m = new Matrix();
        m.setScale(s, s);
        m.postTranslate((w - im.getWidth() * s) / 2f, (h - im.getHeight() * s) / 2f);
        c.drawBitmap(im, m, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
    }

    private static Bitmap decode(File f, int targetW) {
        if (!f.exists()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int sample = 1;
        while (Math.min(o.outWidth, o.outHeight) / (sample * 2) >= targetW) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o);
    }

    /** Crea la máscara del texto y las dos versiones del reloj (normal y reposo). */
    private void buildClock() {
        Fonts.F f = Fonts.ALL[prefs.font()];
        String text = timeText();
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Fonts.apply(ctx, p, prefs.font(), prefs.weight());
        p.setTextSize(200);
        p.setColor(Color.WHITE);
        Rect r = new Rect();
        p.getTextBounds(text, 0, text.length(), r);
        float bw = Math.max(1, r.width()), bh = Math.max(1, r.height());
        float maxW = W * .86f, targetH = clockH() * u, sx, sy;
        if (f.tall) {
            sy = targetH / bh;
            sx = (baseH() * u / bh) * f.narrow;
            if (bw * sx > maxW) sx = maxW / bw;
        } else {
            float k = baseH() * u / bh;
            if (bw * k > maxW) k = maxW / bw;
            sx = k;
            if (f.wide != 1f) sx = Math.min(k * f.wide, maxW / bw);
            sy = k * prefs.stretch();
        }
        int pad = Math.round(14 * u);
        int mw = Math.round(bw * sx) + pad * 2, mh = Math.round(bh * sy) + pad * 2;
        float topPx = CLOCK_TOP * u + (f.tall ? 0 : (clockH() * u - bh * sy) / 2f);
        clockLeft = Math.round(W / 2f - bw * sx / 2f) - pad;
        clockTop = Math.round(topPx) - pad;
        clockBottomPx = topPx + bh * sy;

        Bitmap mask = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        Canvas mc = new Canvas(mask);
        mc.save();
        mc.translate(pad - r.left * sx, pad - r.top * sy);
        mc.scale(sx, sy);
        mc.drawText(text, 0, 0, p);
        mc.restore();

        // más fino o más gordo de lo que permite la fuente
        int extra = Fonts.extra(prefs.font(), prefs.weight());
        if (extra != 0) {
            float rad = Math.abs(extra) / 1000f * .035f * Math.min(mh, Math.round(bw * sx) * 1.2f);
            rad = Math.max(.6f, rad);
            if (extra > 0) dilate(mask, rad); else erode(mask, rad);
        }

        int col = clockColor();
        boolean white = (col & 0xFFFFFF) == 0xFFFFFF;
        if (clockN != null) clockN.recycle();
        if (clockD != null) clockD.recycle();
        clockN = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        clockD = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
        Canvas cn = new Canvas(clockN), cd = new Canvas(clockD);

        if (fast) { // vista rápida mientras arrastras
            draw(cn, tint(mask, "solido".equals(prefs.look()) ? col : Color.WHITE), .85f);
            draw(cd, tint(mask, col), .3f);
            mask.recycle();
            return;
        }

        Paint sh = new Paint(Paint.ANTI_ALIAS_FLAG);
        sh.setMaskFilter(new BlurMaskFilter(12 * u, BlurMaskFilter.Blur.NORMAL));
        sh.setColor(Color.argb(45, 0, 0, 0));
        Bitmap alpha = mask.extractAlpha();
        cn.drawBitmap(alpha, 0, 3 * u, sh);

        if ("solido".equals(prefs.look())) {
            draw(cn, tint(mask, col), prefs.color() == Prefs.COLOR_AUTO ? .82f : 1f);
            draw(cd, tint(ring(mask, .9f * u), col), .6f);
        } else {
            Bitmap body = Bitmap.createBitmap(mw, mh, Bitmap.Config.ARGB_8888);
            Canvas bc = new Canvas(body);
            float cx = W / 2f - clockLeft, cy = mh / 2f, z = 1.07f;
            Matrix m = new Matrix();
            float s = (float) W * PAR_ZOOM / sceneBlur.getWidth();
            m.setScale(s, s);
            m.postTranslate(-(W * (PAR_ZOOM - 1) / 2f) - clockLeft, -(H * (PAR_ZOOM - 1) / 2f) - clockTop);
            m.postScale(z, z, cx, cy);
            bc.drawBitmap(sceneBlur, m, new Paint(Paint.FILTER_BITMAP_FLAG));
            Paint t = new Paint();
            t.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            t.setColor(white ? Color.argb(41, 255, 255, 255) : (col & 0x00FFFFFF) | (97 << 24));
            bc.drawRect(0, 0, mw, mh, t);
            Paint spec = new Paint();
            spec.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP));
            spec.setShader(new LinearGradient(0, 0, mw, mh,
                    new int[]{0x47FFFFFF, 0x0AFFFFFF, 0x38FFFFFF, 0x00FFFFFF, 0x24FFFFFF},
                    new float[]{0, .28f, .5f, .62f, 1}, Shader.TileMode.CLAMP));
            bc.drawRect(0, 0, mw, mh, spec);
            Paint in = new Paint();
            in.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            bc.drawBitmap(mask, 0, 0, in);

            draw(cn, body, 1f);
            draw(cn, tint(shifted(mask, 1.1f * u, 1.8f * u), Color.WHITE), .95f);
            draw(cn, tint(shifted(mask, -0.9f * u, -1.5f * u), white ? 0xFFD9C6A6 : col), .8f);
            draw(cn, tint(ring(mask, .7f * u), Color.WHITE), .4f);
            draw(cd, tint(ring(mask, .9f * u), col), .7f);
            draw(cd, tint(mask, col), .08f);
        }
        alpha.recycle();
        mask.recycle();
    }

    /** Engorda la forma: la pinta movida en todas direcciones. */
    private static void dilate(Bitmap mask, float r) {
        Bitmap copy = mask.copy(Bitmap.Config.ARGB_8888, false);
        Canvas c = new Canvas(mask);
        for (int i = 0; i < 16; i++) {
            double a = i / 16.0 * Math.PI * 2;
            c.drawBitmap(copy, (float) (Math.cos(a) * r), (float) (Math.sin(a) * r), null);
        }
        copy.recycle();
    }

    /** Adelgaza la forma: se queda solo lo que está en todas las copias movidas. */
    private static void erode(Bitmap mask, float r) {
        Bitmap copy = mask.copy(Bitmap.Config.ARGB_8888, false);
        Canvas c = new Canvas(mask);
        Paint in = new Paint();
        in.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
        for (int i = 0; i < 16; i++) {
            double a = i / 16.0 * Math.PI * 2;
            c.drawBitmap(copy, (float) (Math.cos(a) * r), (float) (Math.sin(a) * r), in);
        }
        copy.recycle();
    }

    private static void draw(Canvas c, Bitmap b, float a) {
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setAlpha(Math.round(255 * a));
        c.drawBitmap(b, 0, 0, p);
        b.recycle();
    }

    private static Bitmap tint(Bitmap src, int color) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawBitmap(src, 0, 0, null);
        Paint p = new Paint();
        p.setColor(color | 0xFF000000);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        c.drawRect(0, 0, out.getWidth(), out.getHeight(), p);
        if (src != out && isTemp(src)) src.recycle();
        return out;
    }
    private static final java.util.Set<Bitmap> temps = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private static boolean isTemp(Bitmap b) { return temps.remove(b); }

    private static Bitmap shifted(Bitmap mask, float dx, float dy) {
        Bitmap out = Bitmap.createBitmap(mask.getWidth(), mask.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawBitmap(mask, 0, 0, null);
        Paint p = new Paint();
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        c.drawBitmap(mask, dx, dy, p);
        temps.add(out);
        return out;
    }

    private static Bitmap ring(Bitmap mask, float r) {
        Bitmap out = Bitmap.createBitmap(mask.getWidth(), mask.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        for (int i = 0; i < 16; i++) {
            double a = i / 16.0 * Math.PI * 2;
            c.drawBitmap(mask, (float) (Math.cos(a) * r), (float) (Math.sin(a) * r), null);
        }
        Paint p = new Paint();
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        c.drawBitmap(mask, 0, 0, p);
        temps.add(out);
        return out;
    }

    /** Widgets y atajos dibujados una vez en una imagen (se rehace cada minuto o si algo cambia). */
    private void buildChrome() {
        chromeTop = Math.round((WIDGETS_Y - 8) * u);
        int ch = Math.max(1, H - chromeTop);
        if (chrome == null || chrome.getWidth() != W || chrome.getHeight() != ch) {
            if (chrome != null) chrome.recycle();
            chrome = Bitmap.createBitmap(W, ch, Bitmap.Config.ARGB_8888);
        } else chrome.eraseColor(Color.TRANSPARENT);
        Canvas c = new Canvas(chrome);
        c.translate(0, -chromeTop);
        for (WidgetSpot w : widgetSpots()) drawWidget(c, w, 1f);
        drawShortcut(c, prefs.left(), SC_L * u, scY() * u, SC_RAD * u, 1f);
        drawShortcut(c, prefs.right(), SC_R * u, scY() * u, SC_RAD * u, 1f);
    }

    // ---------- dibujo de cada fotograma (solo pega capas) ----------
    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint layerPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Paint datePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix tmpM = new Matrix();
    private LightingColorFilter dimFilter;
    private int dimFilterK = -1;

    /**
     * dim: 0 normal, 1 reposo. tx/ty: inclinación -1..1. editing: modo edición.
     * nc: 0..1 centro de notificaciones abierto (reloj pequeño y fondo difuminado).
     */
    public synchronized void draw(Canvas c, float dim, float tx, float ty, boolean editing, float nc) {
        if (bg == null || clockN == null || chrome == null) return;
        boolean depthOn = prefs.depth() && cut != null;
        float par = (!editing && depthOn && nc == 0) ? prefs.tilt3d() : 0;
        float pdx = tx * 16 * u * par, pdy = ty * 16 * u * par;
        float cdx = -tx * 7 * u * par, cdy = -ty * 7 * u * par;
        float ox = -(W * (PAR_ZOOM - 1) / 2f) + pdx, oy = -(H * (PAR_ZOOM - 1) / 2f) + pdy;
        float ui = 1 - dim, op = prefs.opacity();

        // 1. fondo (y difuminado en el centro de notificaciones)
        c.drawBitmap(bg, ox, oy, bmpPaint);
        if (nc > 0) {
            layerPaint.setAlpha(Math.round(255 * nc));
            float s = (float) W * PAR_ZOOM / sceneBlur.getWidth();
            tmpM.setScale(s, s);
            tmpM.postTranslate(ox, oy);
            c.drawBitmap(sceneBlur, tmpM, layerPaint);
            c.drawColor(Color.argb(Math.round(nc * 40), 0, 0, 0));
        }
        if (dim > 0) c.drawColor(Color.argb(Math.round(dim * .93f * 255), 0, 0, 0));

        // 2. candado abierto si Xiaomi ya te reconoció
        if (unlockedHint && dim < .5f) drawPadlock(c, W / 2f, 34 * u, ui);

        // 3. fecha
        Fonts.ui(ctx, datePaint, 600);
        datePaint.setTextSize(18 * u);
        datePaint.setTextAlign(Paint.Align.CENTER);
        int dc = "solido".equals(prefs.look()) ? clockColor() : Color.WHITE;
        datePaint.setColor((dc & 0x00FFFFFF) | (Math.round((.95f - dim * .5f) * 255) << 24));
        datePaint.setShadowLayer(4 * u, 0, 1 * u, 0x40000000);
        c.drawText(dateText(), W / 2f + cdx, (DATE_Y + 21) * u + cdy, datePaint);

        // 4. reloj (se encoge arriba con el centro de notificaciones)
        c.save();
        if (nc > 0) {
            float target = 64 * u / Math.max(1, clockN.getHeight());
            float s = 1 + (Math.min(1, target) - 1) * nc;
            c.scale(s, s, W / 2f, clockTop + 6 * u);
        }
        layerPaint.setAlpha(Math.round(255 * op * (1 - dim * .85f)));
        c.drawBitmap(clockN, clockLeft + cdx, clockTop + cdy, layerPaint);
        if (dim > 0) {
            layerPaint.setAlpha(Math.round(255 * op * dim));
            c.drawBitmap(clockD, clockLeft + cdx, clockTop + cdy, layerPaint);
        }
        c.restore();

        // 5. recorte por delante (profundidad)
        if (depthOn && nc < 1) {
            int k = Math.round(255 * (1 - dim * .93f));
            if (k != dimFilterK) { dimFilterK = k; dimFilter = k >= 255 ? null : new LightingColorFilter(Color.rgb(k, k, k), 0); }
            layerPaint.setColorFilter(dimFilter);
            layerPaint.setAlpha(Math.round(255 * (1 - nc)));
            c.drawBitmap(cut, ox, oy, layerPaint);
            layerPaint.setColorFilter(null);
        }

        // 6. widgets y atajos (ya dibujados)
        if (ui > .01f) {
            layerPaint.setAlpha(Math.round(255 * ui * (1 - nc)));
            if (nc < 1) c.drawBitmap(chrome, 0, chromeTop, layerPaint);
            if (nc > 0) drawShortcutsOnly(c, nc * ui);
            if (!editing) {
                barPaint.setColor(Color.argb(Math.round(.85f * ui * 255), 255, 255, 255));
                c.drawRoundRect(W / 2f - 55 * u, H - 12 * u, W / 2f + 55 * u, H - 7 * u, 3 * u, 3 * u, barPaint);
            }
        }
    }

    /** Atajos sueltos (en el centro de notificaciones siguen visibles abajo). */
    public void drawShortcutsOnly(Canvas c, float a) {
        drawShortcut(c, prefs.left(), SC_L * u, scY() * u, SC_RAD * u, a);
        drawShortcut(c, prefs.right(), SC_R * u, scY() * u, SC_RAD * u, a);
    }

    private void drawPadlock(Canvas c, float cx, float cy, float a) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(Color.argb(Math.round(a * 230), 255, 255, 255));
        c.drawRoundRect(cx - 6 * u, cy - 1 * u, cx + 6 * u, cy + 8 * u, 2 * u, 2 * u, p);
        Paint s = new Paint(Paint.ANTI_ALIAS_FLAG);
        s.setStyle(Paint.Style.STROKE);
        s.setStrokeWidth(1.6f * u);
        s.setColor(p.getColor());
        c.drawArc(cx - 1 * u, cy - 9 * u, cx + 9 * u, cy + 1 * u, 180, 180, false, s);
    }

    // ---------- widgets ----------
    public static class WidgetSpot { public String type; public float x, y, w, left, r; }

    public static int size(String t) { return "audifonos".equals(t) ? 2 : 1; }

    public List<WidgetSpot> widgetSpots() {
        List<String> ws = prefs.widgets();
        float R = 29, gap = 12, slot = 2 * R, total = 0;
        List<Float> widths = new ArrayList<>();
        for (String t : ws) { float w = size(t) == 2 ? slot * 2 + gap : slot; widths.add(w); total += w; }
        total += Math.max(0, ws.size() - 1) * gap;
        float xx = 180 - total / 2f;
        List<WidgetSpot> out = new ArrayList<>();
        for (int i = 0; i < ws.size(); i++) {
            WidgetSpot s = new WidgetSpot();
            s.type = ws.get(i); s.w = widths.get(i); s.left = xx; s.x = xx + s.w / 2f; s.y = WIDGETS_Y + WIDGETS_H / 2f; s.r = R;
            xx += s.w + gap;
            out.add(s);
        }
        return out;
    }

    /** Fondo de burbuja: el fondo desenfocado (o el color del fondo) dentro de la forma. */
    private void bubble(Canvas c, Path shape, float a) {
        c.save();
        c.clipPath(shape);
        if ("color".equals(prefs.btn())) {
            int bc = bubbleColor();
            c.drawColor((bc & 0x00FFFFFF) | (Math.round(Color.alpha(bc) * a) << 24));
        } else {
            Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
            p.setAlpha(Math.round(255 * a));
            Matrix m = new Matrix();
            float s = W * PAR_ZOOM / bubbleBlur.getWidth();
            m.setScale(s, s);
            m.postTranslate(-(W * (PAR_ZOOM - 1) / 2f), -(H * (PAR_ZOOM - 1) / 2f));
            c.drawBitmap(bubbleBlur, m, p);
            c.drawColor(Color.argb(Math.round(.18f * a * 255), 255, 255, 255));
        }
        c.restore();
        Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(.8f * u);
        rim.setColor(Color.argb(Math.round(.45f * a * 255), 255, 255, 255));
        c.drawPath(shape, rim);
    }

    private Paint line(float a, float w) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w * u);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setColor(Color.argb(Math.round(a * 255), 255, 255, 255));
        return p;
    }

    private Paint text(float a, float size, int weight, Paint.Align al) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Fonts.ui(ctx, p, weight);
        p.setTextSize(size * u);
        p.setTextAlign(al);
        p.setColor(Color.argb(Math.round(a * 255), 255, 255, 255));
        return p;
    }

    private void drawWidget(Canvas c, WidgetSpot s, float a) {
        float cx = s.x * u, cy = s.y * u, R = s.r * u;
        if ("audifonos".equals(s.type)) {
            float w = s.w * u, x0 = cx - w / 2f, y0 = cy - R;
            Path shape = new Path();
            shape.addRoundRect(new RectF(x0, y0, x0 + w, y0 + 2 * R), 18 * u, 18 * u, Path.Direction.CW);
            bubble(c, shape, a);
            Paint l = line(a, 1.6f);
            float ex = x0 + 22 * u, ey = cy - 2 * u;
            for (int sgn = -1; sgn <= 1; sgn += 2) {
                float bx = ex + sgn * 5 * u;
                c.drawCircle(bx, ey - 5 * u, 3.6f * u, l);
                c.drawLine(bx - sgn * 2 * u, ey - 2 * u, bx - sgn * 2 * u, ey + 8 * u, l);
            }
            String pct = earbuds >= 0 ? earbuds + "%" : "--";
            c.drawText(pct, x0 + 40 * u, cy - 1 * u, text(a, 15, 700, Paint.Align.LEFT));
            String name = earbudsName.length() > 14 ? earbudsName.substring(0, 13) + "…" : earbudsName;
            c.drawText(name, x0 + 40 * u, cy + 13 * u, text(.85f * a, 10.5f, 500, Paint.Align.LEFT));
            Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
            bar.setColor(Color.argb(Math.round(.3f * a * 255), 255, 255, 255));
            float bw = w - 56 * u;
            c.drawRoundRect(x0 + 40 * u, cy + 17 * u, x0 + 40 * u + bw, cy + 20 * u, 1.5f * u, 1.5f * u, bar);
            bar.setColor(Color.argb(Math.round(a * 255), 255, 255, 255));
            c.drawRoundRect(x0 + 40 * u, cy + 17 * u, x0 + 40 * u + bw * Math.max(0, earbuds) / 100f, cy + 20 * u, 1.5f * u, 1.5f * u, bar);
            return;
        }
        Path circle = new Path();
        circle.addCircle(cx, cy, R, Path.Direction.CW);
        bubble(c, circle, a);
        Paint l = line(a, 1.8f);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(Color.argb(Math.round(a * 255), 255, 255, 255));
        switch (s.type) {
            case "musica": {
                l.setStrokeWidth(2 * u);
                Path p = new Path();
                p.moveTo(cx - 4 * u, cy + 7 * u); p.lineTo(cx - 4 * u, cy - 9 * u); p.lineTo(cx + 8 * u, cy - 12 * u); p.lineTo(cx + 8 * u, cy + 4 * u);
                c.drawPath(p, l);
                c.drawOval(cx - 11.5f * u, cy + 4.3f * u, cx - 3.5f * u, cy + 10.7f * u, fill);
                c.drawOval(cx + 0.5f * u, cy + 1.3f * u, cx + 8.5f * u, cy + 7.7f * u, fill);
                break;
            }
            case "cartera": {
                c.drawRoundRect(cx - 12 * u, cy - 8 * u, cx + 12 * u, cy + 9 * u, 3.5f * u, 3.5f * u, l);
                c.drawLine(cx - 12 * u, cy - 2 * u, cx + 12 * u, cy - 2 * u, l);
                c.drawRoundRect(cx + 3 * u, cy + 2 * u, cx + 9 * u, cy + 5 * u, u, u, fill);
                break;
            }
            case "bateria": {
                Paint bg2 = line(.25f * a, 4);
                c.drawCircle(cx, cy, R - 6 * u, bg2);
                Paint arc = line(a, 4);
                if (charging) arc.setColor(Color.argb(Math.round(a * 255), 110, 230, 140));
                float rr = R - 6 * u;
                c.drawArc(cx - rr, cy - rr, cx + rr, cy + rr, -90, 360f * Math.max(0, battery) / 100f, false, arc);
                c.drawText(battery >= 0 ? String.valueOf(battery) : "--", cx, cy + 5 * u, text(a, 14, 700, Paint.Align.CENTER));
                break;
            }
            case "alarma": {
                c.drawCircle(cx, cy - 5 * u, 8 * u, l);
                c.drawLine(cx, cy - 5 * u, cx, cy - 10 * u, l);
                c.drawLine(cx, cy - 5 * u, cx + 3.5f * u, cy - 3 * u, l);
                String a2 = nextAlarm();
                c.drawText(a2 != null ? a2 : "--", cx, cy + 17 * u, text(a, 12, 700, Paint.Align.CENTER));
                break;
            }
            default: { // calendario
                String d = new SimpleDateFormat("EEE", new Locale("es")).format(new Date()).replace(".", "").toUpperCase(Locale.ROOT);
                Paint red = text(a, 9, 700, Paint.Align.CENTER);
                red.setColor(Color.argb(Math.round(a * 255), 255, 120, 110));
                c.drawText(d, cx, cy - 8 * u, red);
                c.drawText(new SimpleDateFormat("d", Locale.ROOT).format(new Date()), cx, cy + 13 * u, text(a, 22, 600, Paint.Align.CENTER));
            }
        }
    }

    // ---------- atajos ----------
    public void drawShortcut(Canvas c, String type, float cx, float cy, float r, float a) {
        if (type == null || type.isEmpty()) return;
        boolean active = "linterna".equals(type) && torch;
        Path circle = new Path();
        circle.addCircle(cx, cy, r, Path.Direction.CW);
        if (active) {
            Paint w = new Paint(Paint.ANTI_ALIAS_FLAG);
            w.setColor(Color.argb(Math.round(.95f * a * 255), 255, 255, 255));
            c.drawPath(circle, w);
        } else bubble(c, circle, a);
        Paint l = line(a, 1.8f);
        if (active) l.setColor(Color.argb(Math.round(a * 255), 0, 0, 0));
        Path p = new Path();
        switch (type) {
            case "linterna":
                p.moveTo(cx - 6 * u, cy - 10 * u); p.lineTo(cx + 6 * u, cy - 10 * u); p.lineTo(cx + 6 * u, cy - 6 * u);
                p.lineTo(cx + 3.5f * u, cy - 2 * u); p.lineTo(cx + 3.5f * u, cy + 11 * u); p.lineTo(cx - 3.5f * u, cy + 11 * u);
                p.lineTo(cx - 3.5f * u, cy - 2 * u); p.lineTo(cx - 6 * u, cy - 6 * u); p.close();
                c.drawPath(p, l);
                c.drawLine(cx, cy + 1 * u, cx, cy + 4 * u, l);
                break;
            case "camara":
                c.drawRoundRect(cx - 11 * u, cy - 6 * u, cx + 11 * u, cy + 9 * u, 3 * u, 3 * u, l);
                p.moveTo(cx - 4 * u, cy - 6 * u); p.lineTo(cx - 2 * u, cy - 9 * u); p.lineTo(cx + 2 * u, cy - 9 * u); p.lineTo(cx + 4 * u, cy - 6 * u);
                c.drawPath(p, l);
                c.drawCircle(cx, cy + 1.5f * u, 4.5f * u, l);
                break;
            case "galeria":
                c.drawRoundRect(cx - 10 * u, cy - 9 * u, cx + 10 * u, cy + 9 * u, 3 * u, 3 * u, l);
                p.moveTo(cx - 10 * u, cy + 6 * u); p.lineTo(cx - 3 * u, cy - 1 * u); p.lineTo(cx + 2 * u, cy + 4 * u);
                p.lineTo(cx + 5 * u, cy + 1 * u); p.lineTo(cx + 10 * u, cy + 6 * u);
                c.drawPath(p, l);
                break;
            default: // teléfono
                p.moveTo(cx - 8 * u, cy - 9 * u);
                p.cubicTo(cx - 12 * u, cy - 4 * u, cx - 2 * u, cy + 10 * u, cx + 8 * u, cy + 9 * u);
                p.lineTo(cx + 10 * u, cy + 5 * u); p.lineTo(cx + 5 * u, cy + 2 * u); p.lineTo(cx + 2 * u, cy + 4 * u);
                p.cubicTo(cx - 1 * u, cy + 2 * u, cx - 3 * u, cy, cx - 4 * u, cy - 2 * u);
                p.lineTo(cx - 2 * u, cy - 5 * u); p.lineTo(cx - 5 * u, cy - 10 * u); p.close();
                c.drawPath(p, l);
        }
    }
}
