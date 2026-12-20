package com.sunroof.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Todas las opciones de Sunroof (las mismas que en el simulador). */
public final class Prefs {
    public static final int COLOR_AUTO = 0; // el color sale del fondo de pantalla

    private final SharedPreferences sp;
    private final Context ctx;

    public Prefs(Context c) {
        ctx = c.getApplicationContext();
        sp = ctx.getSharedPreferences("sunroof2", Context.MODE_PRIVATE);
    }

    private String s(String k, String d) { return sp.getString(k, d); }
    private boolean b(String k, boolean d) { return sp.getBoolean(k, d); }
    private float f(String k, float d) { return sp.getFloat(k, d); }
    private int i(String k, int d) { return sp.getInt(k, d); }
    public SharedPreferences.Editor edit() { return sp.edit(); }
    public boolean flag(String k) { return b(k, false); }

    // Reloj
    public int font() { return i("font", 0); }
    public int weight() { return i("weight", Fonts.ALL[font()].def); }
    public String look() { return s("look", "vidrio"); }          // "vidrio" | "solido"
    public int color() { return i("color", COLOR_AUTO); }
    public float stretch() { return f("stretch", 1f); }
    public float opacity() { return f("opacity", 1f); }

    // Fondo
    public float bright() { return f("bright", 1f); }
    public boolean depth() { return b("depth", false); }
    public File bgFile() { return new File(ctx.getFilesDir(), "bg.jpg"); }
    public File cutFile() { return new File(ctx.getFilesDir(), "cut.png"); }
    public long imgVersion() { return sp.getLong("imgVer", 0); }
    public void bumpImages() { sp.edit().putLong("imgVer", System.currentTimeMillis()).apply(); }

    // Widgets, fecha y atajos
    public String dateMode() { return s("dateMode", "fecha"); }   // fecha | bateria | alarma
    public List<String> widgets() {
        String v = s("widgets", "audifonos,musica,cartera");
        List<String> out = new ArrayList<>();
        if (v.length() > 0) out.addAll(Arrays.asList(v.split(",")));
        return out;
    }
    public void setWidgets(List<String> w) { sp.edit().putString("widgets", String.join(",", w)).apply(); }
    public String left() { return s("left", "linterna"); }      // "" = sin atajo
    public String right() { return s("right", "camara"); }
    public String btn() { return s("btn", "burbuja"); }          // burbuja | color

    // Comportamiento
    public boolean enabled() { return b("enabled", false); }
    public boolean faceUnlock() { return b("face", true); }
    public float tilt3d() { return f("tilt3d", 0.7f); }
    public boolean dimWake() { return b("dimWake", true); }
    public boolean dimCharge() { return b("dimCharge", true); }

    public void put(String k, Object v) {
        SharedPreferences.Editor e = sp.edit();
        if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Float) e.putFloat(k, (Float) v);
        else if (v instanceof Double) e.putFloat(k, ((Double) v).floatValue());
        else if (v instanceof Long) e.putLong(k, (Long) v);
        else e.putString(k, String.valueOf(v));
        e.apply();
    }

    /** Copia de todas las opciones, para poder deshacer con "Cancelar". */
    public java.util.Map<String, ?> snapshot() { return new java.util.HashMap<>(sp.getAll()); }

    @SuppressWarnings("unchecked")
    public void restore(java.util.Map<String, ?> m) {
        SharedPreferences.Editor e = sp.edit().clear();
        for (java.util.Map.Entry<String, ?> en : m.entrySet()) {
            Object v = en.getValue();
            if (v instanceof Boolean) e.putBoolean(en.getKey(), (Boolean) v);
            else if (v instanceof Integer) e.putInt(en.getKey(), (Integer) v);
            else if (v instanceof Float) e.putFloat(en.getKey(), (Float) v);
            else if (v instanceof Long) e.putLong(en.getKey(), (Long) v);
            else if (v instanceof String) e.putString(en.getKey(), (String) v);
        }
        e.apply();
    }

    public void resetAll() {
        sp.edit().clear().apply();
        bgFile().delete();
        cutFile().delete();
    }
}
