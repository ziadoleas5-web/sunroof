package com.sunroof.app;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;

/** Las 6 fuentes del reloj. Las "variables" permiten cambiar el grosor. */
public final class Fonts {
    public static final class F {
        public final String name; public final int res; public final boolean tall, variable;
        public final int def; public final float narrow, wide;
        F(String name, int res, boolean tall, boolean variable, int def, float narrow, float wide) {
            this.name = name; this.res = res; this.tall = tall; this.variable = variable;
            this.def = def; this.narrow = narrow; this.wide = wide;
        }
    }

    public static final F[] ALL = {
            new F("Alto", R.font.tall, true, true, 130, 0.56f, 1f),
            new F("Clásico", R.font.inter, false, true, 350, 1f, 1f),
            new F("Redondo", R.font.nunito, false, true, 500, 1f, 1f),
            new F("Fino", R.font.shoulders, true, true, 100, 0.7f, 1f),
            new F("Stencil", R.font.stencil, false, false, 800, 1f, 1.75f),
            new F("Serif", R.font.serif, false, false, 400, 1f, 1f),
    };

    private static final Typeface[] cache = new Typeface[ALL.length];
    private static Typeface ui, uiBold;

    public static Typeface face(Context c, int i) {
        if (cache[i] == null) cache[i] = c.getResources().getFont(ALL[i].res);
        return cache[i];
    }

    /** Prepara un Paint con la fuente y el grosor elegidos. */
    public static void apply(Context c, Paint p, int font, int weight) {
        F f = ALL[font];
        p.setTypeface(face(c, font));
        if (f.variable) p.setFontVariationSettings("'wght' " + Math.max(1, Math.min(1000, weight)));
    }

    public static Typeface ui(Context c) {
        if (ui == null) ui = c.getResources().getFont(R.font.inter);
        return ui;
    }

    public static void ui(Context c, Paint p, int weight) {
        p.setTypeface(ui(c));
        p.setFontVariationSettings("'wght' " + weight);
    }
}
