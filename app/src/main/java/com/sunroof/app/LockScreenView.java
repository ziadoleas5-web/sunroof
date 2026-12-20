package com.sunroof.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.View;

/** Vista que muestra la pantalla de bloqueo con LockRenderer. */
public class LockScreenView extends View {
    public final LockRenderer r;
    public float dim = 0f, tiltX = 0f, tiltY = 0f;
    public boolean editing = false;
    private String lastTime = "";

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            String t = r.timeText();
            if (!t.equals(lastTime)) { lastTime = t; invalidate(); }
            postDelayed(this, 1000);
        }
    };

    public LockScreenView(Context c) {
        super(c);
        r = new LockRenderer(c);
    }

    public void setDim(float d) { dim = Math.max(0, Math.min(1, d)); invalidate(); }
    public void setTilt(float x, float y) { tiltX = x; tiltY = y; invalidate(); }
    /** Llamar cuando cambian las opciones o las fotos. */
    public void reload() { r.invalidateAll(); invalidate(); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(ticker); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(ticker); super.onDetachedFromWindow(); }

    @Override
    protected void onDraw(Canvas c) {
        r.ensure(getWidth(), getHeight());
        r.draw(c, dim, tiltX, tiltY, editing);
    }
}
