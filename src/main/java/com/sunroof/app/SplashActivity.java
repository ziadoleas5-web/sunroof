package com.sunroof.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.Bundle;
import android.view.View;
import android.view.animation.AccelerateInterpolator;

/** Pantalla de carga: fondo blanco y un puntito amarillo, como un sol. */
public class SplashActivity extends Activity {

    static class SunView extends View {
        float pulse = 0f;   // 0..1 latido
        float expand = 0f;  // 0..1 el sol llena la pantalla
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

        SunView(Context c) { super(c); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float base = w * 0.07f;
            float r = base * (1f + 0.12f * pulse);
            float maxR = (float) Math.hypot(w, h);
            r = r + (maxR - r) * expand;
            c.drawColor(Color.WHITE);
            // brillo suave alrededor
            Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
            glow.setShader(new RadialGradient(w / 2, h / 2, r * 2.6f,
                    new int[]{0x55F7C52B, 0x00F7C52B}, null, Shader.TileMode.CLAMP));
            c.drawCircle(w / 2, h / 2, r * 2.6f, glow);
            p.setShader(new RadialGradient(w / 2 - r * 0.3f, h / 2 - r * 0.3f, r * 1.3f,
                    new int[]{0xFFFFE066, 0xFFF7C52B, 0xFFE3A21A}, new float[]{0f, 0.6f, 1f}, Shader.TileMode.CLAMP));
            c.drawCircle(w / 2, h / 2, r, p);
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        SunView sun = new SunView(this);
        setContentView(sun);

        ValueAnimator pulse = ValueAnimator.ofFloat(0f, 1f, 0f);
        pulse.setDuration(900);
        pulse.setRepeatCount(1);
        pulse.addUpdateListener(a -> { sun.pulse = (float) a.getAnimatedValue(); sun.invalidate(); });
        pulse.start();

        ValueAnimator grow = ValueAnimator.ofFloat(0f, 1f);
        grow.setStartDelay(1800);
        grow.setDuration(550);
        grow.setInterpolator(new AccelerateInterpolator(2f));
        grow.addUpdateListener(a -> { sun.expand = (float) a.getAnimatedValue(); sun.invalidate(); });
        grow.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator a) {
                
                Class<?> next = MainActivity.class;
                startActivity(new Intent(SplashActivity.this, next));
                overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out);
                finish();
            }
        });
        grow.start();
    }
}
