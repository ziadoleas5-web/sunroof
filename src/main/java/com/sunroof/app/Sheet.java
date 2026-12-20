package com.sunroof.app;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Hoja oscura que sube desde abajo, como las de iOS. */
public class Sheet extends Dialog {
    public final LinearLayout body;
    private final Context c;

    public Sheet(Context c, String title) {
        super(c);
        this.c = c;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = Ui.col(c);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Ui.SHEET);
        float r = Ui.dp(c, 26);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);
        int p = Ui.dp(c, 16);
        root.setPadding(p, Ui.dp(c, 10), p, Ui.dp(c, 24));

        android.view.View grab = new android.view.View(c);
        grab.setBackground(Ui.round(0xFF5A5A60, Ui.dp(c, 3)));
        LinearLayout.LayoutParams gl = new LinearLayout.LayoutParams(Ui.dp(c, 38), Ui.dp(c, 5));
        gl.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(grab, gl);

        LinearLayout head = Ui.row(c);
        head.addView(Ui.text(c, title, 17, Color.WHITE, 700), Ui.weight1());
        TextView done = Ui.text(c, "Listo", 14, Color.WHITE, 600);
        done.setBackground(Ui.round(0x24FFFFFF, Ui.dp(c, 16)));
        done.setPadding(Ui.dp(c, 14), Ui.dp(c, 7), Ui.dp(c, 14), Ui.dp(c, 7));
        done.setOnClickListener(v -> dismiss());
        head.addView(done);
        root.addView(head, Ui.mw(c, 10));

        ScrollView sv = new ScrollView(c);
        body = Ui.col(c);
        sv.addView(body);
        root.addView(sv, Ui.mw(c, 12));
        setContentView(root);

        Window w = getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setDimAmount(.25f);
            w.getAttributes().windowAnimations = android.R.style.Animation_InputMethod;
            w.setFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED, WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        }
    }

    public TextView label(String s) {
        TextView t = Ui.text(c, s, 12, Ui.SHEET_MUTED, 500);
        body.addView(t, Ui.mw(c, 14));
        return t;
    }

    /** Botón de lista ancho (opciones, elegir foto, etc.). */
    public TextView item(String s, boolean on, android.view.View.OnClickListener l) {
        TextView t = Ui.text(c, (on ? "✓  " : "") + s, 14, Color.WHITE, 600);
        t.setBackground(Ui.round(on ? 0x3DFFFFFF : Ui.SHEET_ITEM, Ui.dp(c, 14)));
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14), Ui.dp(c, 14));
        t.setOnClickListener(l);
        body.addView(t, Ui.mw(c, 8));
        return t;
    }
}
