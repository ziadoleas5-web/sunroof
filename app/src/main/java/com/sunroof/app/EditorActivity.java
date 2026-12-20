package com.sunroof.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Modo edición igual al del iPhone: Cancelar / Añadir, recuadros, "−" y hojas de opciones. */
public class EditorActivity extends Activity {
    private static final int PICK_BG = 1, PICK_CUT = 2;
    private static final int[] COLORS = {Prefs.COLOR_AUTO, 0xFFFFFFFF, 0xFFF3E3C3, 0xFFFFD27A, 0xFFFFB3A7, 0xFFF7B6D8,
            0xFFC9B8FF, 0xFF9FE3FF, 0xFFA8F0C6, 0xFF7FD6B0, 0xFF1C1C1E};
    private static final String[][] WIDGETS = {
            {"audifonos", "Audífonos", "Batería de tus audífonos"}, {"musica", "Música", "Icono de música"},
            {"cartera", "Cartera", "Tus tarjetas"}, {"bateria", "Batería", "Nivel de carga"},
            {"alarma", "Alarma", "Próxima alarma"}, {"calendario", "Calendario", "Día de hoy"}};
    private static final String[][] SHORTS = {{"linterna", "Linterna"}, {"camara", "Cámara"}, {"galeria", "Galería"}, {"telefono", "Teléfono"}};

    private Prefs prefs;
    private LockScreenView view;
    private FrameLayout overlay;
    private Map<String, ?> before;
    private File bakBg, bakCut;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        before = prefs.snapshot();
        bakBg = new File(getCacheDir(), "bak_bg.jpg");
        bakCut = new File(getCacheDir(), "bak_cut.png");
        Images.copy(prefs.bgFile(), bakBg);
        Images.copy(prefs.cutFile(), bakCut);

        if (Build.VERSION.SDK_INT >= 28) getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        FrameLayout root = new FrameLayout(this);
        view = new LockScreenView(this, true);
        view.editing = true;
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));
        overlay = new FrameLayout(this);
        root.addView(overlay, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        view.post(this::rebuild);
        // la foto que ya tenías también entra en "Fotos anteriores"
        new Thread(() -> {
            if (History.entries(this).isEmpty() && prefs.bgFile().exists()) { History.addCurrentBg(this); History.addCurrentCut(this); }
        }).start();
    }

    @Override public void onBackPressed() { cancel(); }

    private void changed() { view.invalidate(); view.post(this::rebuild); }

    // Mientras arrastras: reloj rápido (sin cristal). Al soltar: calidad completa.
    private final android.os.Handler hd = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable settle = () -> { view.r.fast = false; view.invalidate(); rebuild(); };
    private void live() { view.r.fast = true; view.invalidate(); hd.removeCallbacks(settle); hd.postDelayed(settle, 260); }

    @Override protected void onDestroy() { hd.removeCallbacksAndMessages(null); view.r.fast = false; super.onDestroy(); }

    // ---------- capa de edición ----------
    private float u() { return view.getWidth() / 360f; }

    private void place(View v, float x, float y, float w, float h) {
        float u = u();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w < 0 ? -2 : Math.round(w * u), h < 0 ? -2 : Math.round(h * u));
        lp.leftMargin = Math.round(x * u);
        lp.topMargin = Math.round(y * u);
        overlay.addView(v, lp);
    }

    private TextView topPill(String s, boolean primary, View.OnClickListener l) {
        TextView t = Ui.text(this, s, 13, primary ? 0xFF0A84FF : Color.WHITE, 600);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Ui.round(primary ? 0xE6FFFFFF : 0x47FFFFFF, Ui.dp(this, 15)));
        t.setPadding(Ui.dp(this, 13), 0, Ui.dp(this, 13), 0);
        t.setOnClickListener(l);
        return t;
    }

    private View box(View.OnClickListener l) {
        View v = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x12FFFFFF);
        g.setCornerRadius(14 * u());
        g.setStroke(Math.max(2, Math.round(1.5f * u())), 0x8CFFFFFF);
        v.setBackground(g);
        if (l != null) v.setOnClickListener(l);
        return v;
    }

    private TextView minus(View.OnClickListener l) {
        TextView m = Ui.text(this, "−", 16, Color.BLACK, 800);
        m.setGravity(Gravity.CENTER);
        m.setBackground(Ui.oval(0xFF8E8E93));
        m.setElevation(Ui.dp(this, 2));
        m.setOnClickListener(l);
        return m;
    }

    private void rebuild() {
        overlay.removeAllViews();
        LockRenderer r = view.r;
        r.ensure(view.getWidth(), view.getHeight());
        float sw = 360f, clockH = r.clockH();

        TextView cancel = topPill("Cancelar", false, v -> cancel());
        place(cancel, 16, 14, -1, 30);
        TextView add = topPill("Añadir", true, v -> confirmAdd());
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(-2, Math.round(30 * u()), Gravity.END | Gravity.TOP);
        alp.rightMargin = Math.round(16 * u()); alp.topMargin = Math.round(14 * u());
        overlay.addView(add, alp);

        place(box(v -> dateSheet()), 14, LockRenderer.DATE_Y, sw - 28, LockRenderer.DATE_H);

        // recuadro del reloj: tocar abre "Fuente y color", arrastrar lo estira
        View clock = box(null);
        clock.setOnTouchListener(new View.OnTouchListener() {
            float y0, s0; boolean moved;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: y0 = e.getRawY(); s0 = prefs.stretch(); moved = false; return true;
                    case MotionEvent.ACTION_MOVE: {
                        float dy = (e.getRawY() - y0) / u();
                        if (Math.abs(dy) > 4) moved = true;
                        if (moved) {
                            float s = Math.max(.4f, Math.min(LockRenderer.maxStretch(prefs), s0 + dy / view.r.baseH()));
                            prefs.put("stretch", s);
                            live();
                        }
                        return true;
                    }
                    case MotionEvent.ACTION_UP:
                        if (!moved) clockSheet(); else rebuild();
                        return true;
                }
                return false;
            }
        });
        place(clock, 14, LockRenderer.CLOCK_TOP - 6, sw - 28, clockH + 12);
        View grip = new View(this);
        grip.setBackground(Ui.round(0xD9FFFFFF, 3 * u()));
        place(grip, 158, LockRenderer.CLOCK_TOP + clockH + 3, 44, 6);
        TextView hint = Ui.text(this, "Arrastra el reloj para estirarlo", 12, 0xCCFFFFFF, 600);
        hint.setGravity(Gravity.CENTER);
        hint.setShadowLayer(6, 0, 1, 0x80000000);
        place(hint, 0, LockRenderer.CLOCK_TOP + clockH + 16, sw, -1);

        // fila de iconos: profundidad · Foto · apariencia
        ImageView layers = icon(R.drawable.ic_layers, prefs.depth() ? Ui.SUN : Color.WHITE, v -> {
            if (!prefs.cutFile().exists()) { toast("Primero sube la foto recortada"); photoSheet(); return; }
            prefs.put("depth", !prefs.depth());
            toast(prefs.depth() ? "Profundidad activada" : "Profundidad desactivada");
            changed();
        });
        place(layers, 40, LockRenderer.ICONS_Y, 44, 44);
        TextView photo = Ui.text(this, "Foto", 12, Color.WHITE, 600);
        photo.setGravity(Gravity.CENTER);
        photo.setBackground(Ui.round(0x59000000, 15 * u()));
        photo.setOnClickListener(v -> photoSheet());
        place(photo, 150, LockRenderer.ICONS_Y + 7, 60, 30);
        ImageView look = icon(R.drawable.ic_look, Color.WHITE, v -> lookSheet());
        place(look, 276, LockRenderer.ICONS_Y, 44, 44);

        // widgets
        View wb = box(v -> widgetSheet());
        place(wb, 14, LockRenderer.WIDGETS_Y, sw - 28, LockRenderer.WIDGETS_H);
        List<LockRenderer.WidgetSpot> spots = r.widgetSpots();
        if (spots.isEmpty()) {
            TextView t = Ui.text(this, "⊕  AÑADIR WIDGETS", 12, 0xD9FFFFFF, 700);
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> widgetSheet());
            place(t, 14, LockRenderer.WIDGETS_Y, sw - 28, LockRenderer.WIDGETS_H);
        }
        for (LockRenderer.WidgetSpot s : spots) {
            place(minus(v -> {
                List<String> ws = prefs.widgets(); ws.remove(s.type); prefs.setWidgets(ws); changed();
            }), s.left - 4, s.y - s.r - 4, 22, 22);
        }

        // atajos con "−" o "+"
        float scY = r.scY();
        String[] sides = {"left", "right"};
        float[] xs = {LockRenderer.SC_L, LockRenderer.SC_R};
        for (int i = 0; i < 2; i++) {
            final String side = sides[i];
            String cur = side.equals("left") ? prefs.left() : prefs.right();
            if (!cur.isEmpty()) place(minus(v -> { prefs.put(side, ""); changed(); }), xs[i] - 30, scY - 30, 22, 22);
            else {
                TextView p = Ui.text(this, "+", 22, Color.WHITE, 400);
                p.setGravity(Gravity.CENTER);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.OVAL);
                g.setColor(0x40000000);
                g.setStroke(Math.round(1.5f * u()), 0xB3FFFFFF, 6 * u(), 4 * u());
                p.setBackground(g);
                p.setOnClickListener(v -> shortcutSheet(side));
                place(p, xs[i] - 25, scY - 25, 50, 50);
            }
        }
    }

    private ImageView icon(int res, int tint, View.OnClickListener l) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(res);
        iv.setColorFilter(tint);
        int p = Math.round(10 * u());
        iv.setPadding(p, p, p, p);
        iv.setElevation(2);
        iv.setOnClickListener(l);
        return iv;
    }

    // ---------- hojas ----------
    private void clockSheet() {
        Sheet s = new Sheet(this, "Fuente y color");
        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(3);
        for (int i = 0; i < Fonts.ALL.length; i++) {
            final int fi = i;
            Fonts.F f = Fonts.ALL[i];
            TextView t = new TextView(this);
            t.setText("12");
            t.setTextSize(32);
            t.setTextColor(Color.WHITE);
            t.setGravity(Gravity.CENTER);
            t.setTypeface(Fonts.face(this, i));
            if (f.variable) t.setFontVariationSettings("'wght' " + (i == prefs.font() ? prefs.weight() : f.def));
            GradientDrawable g = (GradientDrawable) Ui.round(i == prefs.font() ? 0x33FFFFFF : 0x1AFFFFFF, Ui.dp(this, 14));
            if (i == prefs.font()) g.setStroke(Ui.dp(this, 2), Color.WHITE);
            t.setBackground(g);
            t.setOnClickListener(v -> {
                prefs.edit().putInt("font", fi).putInt("weight", Fonts.ALL[fi].def)
                        .putFloat("stretch", Math.min(prefs.stretch(), Fonts.ALL[fi].tall ? 2.6f : 3.4f)).apply();
                s.dismiss(); changed(); clockSheet();
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams(GridLayout.spec(i / 3, 1f), GridLayout.spec(i % 3, 1f));
            lp.width = 0; lp.height = Ui.dp(this, 64);
            int m = Ui.dp(this, 4); lp.setMargins(m, m, m, m);
            grid.addView(t, lp);
        }
        s.body.addView(grid);

        Fonts.F f = Fonts.ALL[prefs.font()];
        s.label("Grosor (muy fino ↔ muy gordo)");
        s.body.addView(Ui.slider(this, 1, 1000, prefs.weight(), Color.WHITE, v -> { prefs.put("weight", Math.round(v)); live(); }));
        TextView hl = s.label("Altura: " + Math.round(prefs.stretch() * 100) + "% (también puedes arrastrar el reloj)");
        s.body.addView(Ui.slider(this, .4f, LockRenderer.maxStretch(prefs), prefs.stretch(), Color.WHITE, v -> {
            prefs.put("stretch", v); hl.setText("Altura: " + Math.round(v * 100) + "% (también puedes arrastrar el reloj)"); live();
        }));
        TextView ol = s.label("Transparencia (transparente ↔ opaco): " + Math.round(prefs.opacity() * 100) + "%");
        s.body.addView(Ui.slider(this, .12f, 1f, prefs.opacity(), Color.WHITE, v -> {
            prefs.put("opacity", v); ol.setText("Transparencia (transparente ↔ opaco): " + Math.round(v * 100) + "%"); view.invalidate();
        }));
        s.label("Apariencia");
        s.body.addView(Ui.seg(this, new String[]{"vidrio", "solido"}, new String[]{"Cristal", "Sólido"}, prefs.look(), true,
                v -> { prefs.put("look", v); s.dismiss(); changed(); clockSheet(); }));
        s.label("Color (el primero es automático: sale de tu fondo)");
        s.body.addView(colorRow(s));
        s.label("Tono personalizado");
        s.body.addView(Ui.slider(this, 0, 360, 0, Color.WHITE, v -> {
            prefs.put("color", Color.HSVToColor(new float[]{v, .35f, 1f})); live();
        }));
        s.setOnDismissListener(d -> rebuild());
        s.show();
    }

    private View colorRow(Sheet s) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout r = Ui.row(this);
        for (int col : COLORS) {
            View v = new View(this);
            GradientDrawable g;
            if (col == Prefs.COLOR_AUTO) {
                g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{view.r.clockColor(), Color.rgb(view.r.avgR, view.r.avgG, view.r.avgB)});
                g.setShape(GradientDrawable.OVAL);
            } else g = Ui.oval(col);
            boolean sel = prefs.color() == col;
            g.setStroke(Ui.dp(this, sel ? 3 : 1), sel ? Color.WHITE : 0x4DFFFFFF);
            v.setBackground(g);
            v.setContentDescription(col == Prefs.COLOR_AUTO ? "Automático" : "Color");
            v.setOnClickListener(x -> { prefs.put("color", col); s.dismiss(); changed(); clockSheet(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34));
            lp.rightMargin = Ui.dp(this, 9);
            r.addView(v, lp);
        }
        hs.addView(r);
        return hs;
    }

    private void widgetSheet() {
        Sheet s = new Sheet(this, "Añadir widgets");
        List<String> cur = prefs.widgets();
        for (String[] w : WIDGETS) {
            boolean on = cur.contains(w[0]);
            s.item(w[1] + "  ·  " + w[2], on, v -> {
                List<String> ws = prefs.widgets();
                if (ws.contains(w[0])) ws.remove(w[0]);
                else {
                    int used = 0;
                    for (String t : ws) used += LockRenderer.size(t);
                    if (used + LockRenderer.size(w[0]) > 4) { toast("No caben más: quita uno primero"); return; }
                    ws.add(w[0]);
                }
                prefs.setWidgets(ws);
                s.dismiss(); changed(); widgetSheet();
            });
        }
        s.label("Caben 4 espacios (el de audífonos ocupa 2).");
        s.setOnDismissListener(d -> rebuild());
        s.show();
    }

    private void dateSheet() {
        Sheet s = new Sheet(this, "Línea de la fecha");
        String[][] modes = {{"fecha", "Solo la fecha"}, {"bateria", "Fecha · batería"}, {"alarma", "Fecha · alarma"}};
        for (String[] m : modes) s.item(m[1], m[0].equals(prefs.dateMode()), v -> { prefs.put("dateMode", m[0]); s.dismiss(); changed(); });
        s.show();
    }

    private void shortcutSheet(String side) {
        Sheet s = new Sheet(this, "Elegir atajo");
        for (String[] o : SHORTS) s.item(o[1], false, v -> { prefs.put(side, o[0]); s.dismiss(); changed(); });
        s.show();
    }

    private void photoSheet() {
        Sheet s = new Sheet(this, "Foto y profundidad");
        s.item("Elegir foto de fondo  ›", false, v -> { s.dismiss(); pick(PICK_BG); });
        s.item("Subir la foto recortada (sin fondo)  ›", false, v -> { s.dismiss(); pick(PICK_CUT); });
        s.body.addView(Ui.labeled(this, "Efecto profundidad", "La parte recortada queda delante del reloj", Ui.sw(this, prefs.depth(), (b, on) -> {
            if (on && !prefs.cutFile().exists()) { b.setChecked(false); toast("Sube primero la foto recortada"); return; }
            prefs.put("depth", on); changed();
        }), true), Ui.mw(this, 8));
        s.label("Sube primero la foto normal y luego la misma foto con el fondo quitado (PNG transparente, por ejemplo de remove.bg o con «Quitar fondo» de la galería de Xiaomi).");
        List<File> hist = History.entries(this);
        if (!hist.isEmpty()) {
            s.label("Fotos anteriores (toca para ponerla · mantén pulsada para borrarla)");
            HorizontalScrollView hs = new HorizontalScrollView(this);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout row = Ui.row(this);
            for (File e : hist) {
                FrameLayout cell = new FrameLayout(this);
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageBitmap(History.thumb(e));
                iv.setBackground(Ui.round(0x22FFFFFF, Ui.dp(this, 12)));
                iv.setClipToOutline(true);
                cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                if (History.hasCut(e)) {
                    TextView tag = Ui.text(this, "3D", 10, Color.WHITE, 700);
                    tag.setBackground(Ui.round(0x99000000, Ui.dp(this, 8)));
                    tag.setPadding(Ui.dp(this, 6), Ui.dp(this, 2), Ui.dp(this, 6), Ui.dp(this, 2));
                    FrameLayout.LayoutParams tl = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                    tl.setMargins(0, 0, Ui.dp(this, 5), Ui.dp(this, 5));
                    cell.addView(tag, tl);
                }
                cell.setOnClickListener(v -> {
                    s.dismiss();
                    new Thread(() -> { History.restore(this, e); runOnUiThread(() -> { view.reload(); rebuild(); toast("Foto puesta"); }); }).start();
                });
                cell.setOnLongClickListener(v -> { History.delete(e); s.dismiss(); photoSheet(); return true; });
                LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(Ui.dp(this, 62), Ui.dp(this, 128));
                cl.rightMargin = Ui.dp(this, 8);
                row.addView(cell, cl);
            }
            hs.addView(row);
            s.body.addView(hs, Ui.mw(this, 8));
        }
        if (prefs.bgFile().exists()) s.item("✨ Mejorar calidad de la foto", false, v -> {
            s.dismiss();
            toast("Mejorando la foto… unos segundos");
            int w = view.getWidth(), h = view.getHeight();
            new Thread(() -> {
                boolean ok = Enhance.run(prefs.bgFile(), false, w, h);
                if (prefs.cutFile().exists()) Enhance.run(prefs.cutFile(), true, w, h);
                runOnUiThread(() -> {
                    toast(ok ? "Foto mejorada" : "No se pudo mejorar la foto");
                    prefs.bumpImages(); view.reload(); rebuild();
                });
            }).start();
        });
        if (prefs.bgFile().exists()) s.item("Quitar mis fotos", false, v -> {
            prefs.bgFile().delete(); prefs.cutFile().delete(); prefs.put("depth", false); prefs.bumpImages(); s.dismiss(); view.reload(); rebuild();
        });
        s.show();
    }

    private void lookSheet() {
        Sheet s = new Sheet(this, "Apariencia");
        s.label("Brillo del fondo");
        s.body.addView(Ui.slider(this, .3f, 1f, prefs.bright(), Color.WHITE, v -> { prefs.put("bright", v); view.invalidate(); }));
        s.label("Botones y widgets");
        s.body.addView(Ui.seg(this, new String[]{"burbuja", "color"}, new String[]{"Burbuja transparente", "Color del fondo"}, prefs.btn(), true,
                v -> { prefs.put("btn", v); s.dismiss(); changed(); lookSheet(); }));
        s.label("Modo reposo");
        s.body.addView(Ui.labeled(this, "Al encender la pantalla", "Oscuro, sin barra de arriba, hasta que la toques", Ui.sw(this, prefs.dimWake(), (b, on) -> prefs.put("dimWake", on)), true));
        s.body.addView(Ui.labeled(this, "Mientras carga", "Se queda encendido y oscuro", Ui.sw(this, prefs.dimCharge(), (b, on) -> prefs.put("dimCharge", on)), true));
        s.show();
    }

    // ---------- fotos ----------
    private void pick(int code) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("image/*");
        try { startActivityForResult(i, code); }
        catch (Exception e) { startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*"), code); }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        boolean cut = req == PICK_CUT;
        toast("Cargando foto…");
        new Thread(() -> {
            boolean ok = Images.importTo(this, uri, cut ? prefs.cutFile() : prefs.bgFile(), cut);
            if (ok) { if (cut) History.addCurrentCut(this); else History.addCurrentBg(this); }
            runOnUiThread(() -> {
                if (!ok) { toast("No se pudo cargar la foto"); return; }
                if (cut) {
                    prefs.put("depth", true);
                    float a1 = Images.aspect(prefs.bgFile()), a2 = Images.aspect(prefs.cutFile());
                    if (prefs.bgFile().exists() && Math.abs(a1 - a2) > .02f) toast("Ojo: el recorte no tiene la misma forma que la foto");
                    else toast("Recorte listo: profundidad activada");
                } else toast("Foto de fondo lista");
                prefs.bumpImages();
                view.reload();
                view.post(this::rebuild);
            });
        }).start();
    }

    // ---------- Cancelar / Añadir ----------
    private void cancel() {
        prefs.restore(before);
        Images.copy(bakBg, prefs.bgFile());
        Images.copy(bakCut, prefs.cutFile());
        prefs.bumpImages();
        finish();
    }

    private void confirmAdd() {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = Ui.col(this);
        int p = Ui.dp(this, 10);
        root.setPadding(p, 0, p, Ui.dp(this, 22));
        LinearLayout grp = Ui.col(this);
        grp.setBackground(Ui.round(0xF0282830, Ui.dp(this, 16)));
        TextView q = Ui.text(this, "¿Quieres usar este diseño en tu pantalla de bloqueo?", 13, Ui.SHEET_MUTED, 400);
        q.setGravity(Gravity.CENTER);
        q.setPadding(p, Ui.dp(this, 14), p, Ui.dp(this, 14));
        grp.addView(q);
        TextView set = Ui.text(this, "Establecer como pantalla de bloqueo", 17, 0xFF0A84FF, 400);
        set.setGravity(Gravity.CENTER);
        set.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 16));
        set.setOnClickListener(v -> { d.dismiss(); setAsLock(); });
        grp.addView(set);
        root.addView(grp);
        TextView no = Ui.text(this, "Cancelar", 17, 0xFF0A84FF, 700);
        no.setGravity(Gravity.CENTER);
        no.setBackground(Ui.round(0xF0282830, Ui.dp(this, 16)));
        no.setPadding(0, Ui.dp(this, 16), 0, Ui.dp(this, 16));
        no.setOnClickListener(v -> d.dismiss());
        root.addView(no, Ui.mw(this, 8));
        d.setContentView(root);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.getAttributes().windowAnimations = android.R.style.Animation_InputMethod;
        }
        d.show();
    }

    private void setAsLock() {
        prefs.put("enabled", true);
        try { LockService.start(this); } catch (Exception ignored) { }
        // como en el iPhone: se ve enseguida la pantalla de bloqueo nueva
        startActivity(new Intent(this, LockActivity.class).putExtra(LockActivity.EXTRA_TEST, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        toast("Listo. Bloquea el teléfono para verla de verdad");
        finish();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
