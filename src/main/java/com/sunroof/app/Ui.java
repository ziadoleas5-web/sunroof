package com.sunroof.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Piezas de interfaz de Sunroof (app clara y hojas oscuras del editor). */
public final class Ui {
    public static final int SUN = 0xFFF7C52B, CREAM = 0xFFFBF8F1, INK = 0xFF1B1B1F, MUTED = 0xFF857F70,
            CARD = 0xFFFFFFFF, LINE = 0xFFF0EBE0, SHEET = 0xF21C1C20, SHEET_ITEM = 0x1AFFFFFF, SHEET_MUTED = 0xFFA1A1A8;

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    public static TextView text(Context c, String s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        t.setTypeface(Fonts.ui(c));
        t.setFontVariationSettings("'wght' " + weight);
        return t;
    }

    public static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    public static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    public static GradientDrawable round(int color, float r) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(r); return g; }
    public static GradientDrawable oval(int color) { GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(color); return g; }

    public static LinearLayout.LayoutParams mw(Context c, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(c, topDp);
        return lp;
    }
    public static LinearLayout.LayoutParams weight1() { return new LinearLayout.LayoutParams(0, -2, 1f); }

    public static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(round(CARD, dp(c, 20)));
        l.setElevation(dp(c, 1));
        int p = dp(c, 14);
        l.setPadding(p, p, p, p);
        return l;
    }

    public static TextView pill(Context c, String s, int bg, int fg, View.OnClickListener l) {
        TextView b = text(c, s, 15, fg, 700);
        b.setGravity(Gravity.CENTER);
        b.setBackground(round(bg, dp(c, 25)));
        b.setPadding(dp(c, 18), dp(c, 14), dp(c, 18), dp(c, 14));
        b.setOnClickListener(l);
        return b;
    }

    /** Fila con texto a la izquierda y un control a la derecha. */
    public static LinearLayout labeled(Context c, String title, String sub, View right, boolean dark) {
        LinearLayout r = row(c);
        r.setMinimumHeight(dp(c, 50));
        LinearLayout t = col(c);
        t.addView(text(c, title, 14, dark ? Color.WHITE : INK, 500));
        if (sub != null) t.addView(text(c, sub, 12, dark ? SHEET_MUTED : MUTED, 400));
        r.addView(t, weight1());
        if (right != null) r.addView(right);
        return r;
    }

    public static Switch sw(Context c, boolean on, CompoundButton.OnCheckedChangeListener l) {
        Switch s = new Switch(c);
        s.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(st, new int[]{Color.WHITE, 0xFFF4F4F4}));
        s.setTrackTintList(new ColorStateList(st, new int[]{0xFF34C759, 0xFFBDB6A6}));
        s.setOnCheckedChangeListener(l);
        return s;
    }

    public interface FloatCb { void on(float v); }

    public static SeekBar slider(Context c, float min, float max, float val, int tint, FloatCb cb) {
        SeekBar sb = new SeekBar(c);
        sb.setMax(1000);
        sb.setProgress(Math.round((val - min) / (max - min) * 1000));
        sb.setProgressTintList(ColorStateList.valueOf(tint));
        sb.setThumbTintList(ColorStateList.valueOf(tint));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) cb.on(min + (max - min) * p / 1000f); }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        return sb;
    }

    public interface StrCb { void on(String v); }

    /** Selector de dos o más opciones (como el segmentado de iOS). */
    public static LinearLayout seg(Context c, String[] values, String[] labels, String cur, boolean dark, StrCb cb) {
        LinearLayout r = row(c);
        r.setBackground(round(dark ? 0x1AFFFFFF : 0xFFF2EDE2, dp(c, 10)));
        int p = dp(c, 2);
        r.setPadding(p, p, p, p);
        for (int i = 0; i < values.length; i++) {
            final String v = values[i];
            boolean sel = v.equals(cur);
            TextView t = text(c, labels[i], 13, dark ? Color.WHITE : INK, 600);
            t.setGravity(Gravity.CENTER);
            t.setPadding(dp(c, 10), dp(c, 7), dp(c, 10), dp(c, 7));
            if (sel) t.setBackground(round(dark ? 0x40FFFFFF : Color.WHITE, dp(c, 8)));
            t.setOnClickListener(x -> cb.on(v));
            r.addView(t, weight1());
        }
        return r;
    }
}
