package com.sunroof.app;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/**
 * La pantalla que queda encima del bloqueo de Xiaomi.
 * - Deslizar desde abajo: Face ID → se abre (o a los 5 s, PIN/patrón/huella de Xiaomi).
 * - Deslizar desde el centro: centro de notificaciones.
 * - Si desbloqueas con la huella o la cara de Xiaomi, aparece el candado abierto y se abre al deslizar.
 * No se cierra al desbloquear: se esconde, para volver a aparecer al instante.
 */
public class LockActivity extends Activity implements SensorEventListener, NotifPanel.Host {
    public static final String EXTRA_TEST = "test";

    private LockScreenView view;
    private FrameLayout root, face;
    private ImageView faceBg;
    private TextView faceText, notifPill;
    private NotifPanel panel;
    private Prefs prefs;
    private boolean testMode, unlocking, ncOpen, dimUi;
    private final Handler h = new Handler(Looper.getMainLooper());
    private ValueAnimator dimAnim, ncAnim;
    private String torchId;
    private Earbuds earbuds;
    private KeyguardManager km;

    // gestos
    private float downX, downY;
    private long downT;
    private boolean dragging, fromBottom;
    private final Runnable longPress = () -> {
        if (!dragging && view.dim < .05f && !ncOpen) unlockThen(new Intent(this, EditorActivity.class));
    };

    // giroscopio (gravedad)
    private SensorManager sm;
    private Sensor gravity;
    private boolean sensorsOn;
    private float gx, gy, baseX = Float.NaN, baseY = Float.NaN;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (a == null) return;
            switch (a) {
                case Intent.ACTION_SCREEN_OFF:
                    prepareForNextWake();
                    break;
                case Intent.ACTION_SCREEN_ON:
                    onWake();
                    break;
                case Intent.ACTION_USER_PRESENT:
                    // Xiaomi ya te dejó entrar (cara o huella): candado abierto; al deslizar se abre directo
                    view.r.unlockedHint = true;
                    view.invalidate();
                    break;
                case Intent.ACTION_BATTERY_CHANGED: {
                    int lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                    int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                    view.r.battery = lvl >= 0 ? Math.round(lvl * 100f / sc) : -1;
                    view.r.charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                    if (!view.r.charging) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    view.invalidate();
                    break;
                }
            }
        }
    };

    private final CameraManager.TorchCallback torchCb = new CameraManager.TorchCallback() {
        @Override public void onTorchModeChanged(String id, boolean on) {
            if (id.equals(torchId)) { view.r.torch = on; view.invalidate(); }
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        testMode = getIntent().getBooleanExtra(EXTRA_TEST, false);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        if (Build.VERSION.SDK_INT >= 28) getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new LockScreenView(this, true);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));

        // aviso de notificaciones (como la pila del iPhone)
        notifPill = Ui.text(this, "", 13, Color.WHITE, 600);
        notifPill.setGravity(Gravity.CENTER);
        notifPill.setBackground(Ui.round(0x40000000, Ui.dp(this, 16)));
        notifPill.setPadding(Ui.dp(this, 14), Ui.dp(this, 7), Ui.dp(this, 14), Ui.dp(this, 7));
        notifPill.setVisibility(View.GONE);
        notifPill.setOnClickListener(v -> openNc());
        root.addView(notifPill, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL));

        panel = new NotifPanel(this, this);
        panel.setVisibility(View.GONE);
        root.addView(panel, new FrameLayout.LayoutParams(-1, -1));

        // pantalla de Face ID: tu fondo muy difuminado y el texto en medio
        face = new FrameLayout(this);
        faceBg = new ImageView(this);
        faceBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        face.addView(faceBg, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackgroundColor(0x1F000000);
        face.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        faceText = Ui.text(this, "Face ID", 15, Color.WHITE, 500);
        faceText.setShadowLayer(8, 0, 1, 0x40000000);
        face.addView(faceText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        face.setVisibility(View.GONE);
        face.setOnClickListener(v -> askXiaomi());
        root.addView(face, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        applyBars(true);
        view.setOnTouchListener(this::onTouch);
        view.post(this::placePill);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_USER_PRESENT);
        f.addAction(Intent.ACTION_BATTERY_CHANGED);
        registerReceiver(rx, f);

        CameraManager cm = (CameraManager) getSystemService(CAMERA_SERVICE);
        try {
            for (String id : cm.getCameraIdList()) {
                if (Boolean.TRUE.equals(cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE))) { torchId = id; break; }
            }
            cm.registerTorchCallback(torchCb, null);
        } catch (Exception ignored) { }

        earbuds = new Earbuds(this, (lvl, name) -> runOnUiThread(() -> { view.r.earbuds = lvl; view.r.earbudsName = name; view.invalidate(); }));
        earbuds.start();

        sm = (SensorManager) getSystemService(SENSOR_SERVICE);
        gravity = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (gravity == null) gravity = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);

        NotifService.setListener(() -> runOnUiThread(this::refreshNotifs));

        startFresh();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        testMode = i.getBooleanExtra(EXTRA_TEST, false);
        startFresh();
    }

    /** Deja la pantalla lista: arriba, sin Face ID, cerrada y (si toca) en reposo. */
    private void startFresh() {
        h.removeCallbacksAndMessages(null);
        unlocking = false;
        face.setVisibility(View.GONE);
        closeNcNow();
        view.animate().cancel();
        view.setTranslationY(0); view.setScaleX(1); view.setScaleY(1); view.setAlpha(1);
        view.r.unlockedHint = km != null && !km.isDeviceLocked() && !testMode;
        refreshNotifs();
        if (testMode) { setDimNow(1f); h.postDelayed(() -> animateDim(0f, 900, 0), 350); }
        else if (prefs.dimWake() || prefs.dimCharge()) setDimNow(1f);
        else setDimNow(0f);
    }

    /** Al apagar la pantalla: todo listo para la próxima vez (por eso aparece al instante). */
    private void prepareForNextWake() {
        testMode = false;
        startFresh();
        stopSensors();
        new Thread(() -> view.r.ensure(view.getWidth(), view.getHeight())).start();
    }

    @Override protected void onResume() { super.onResume(); applyBars(view.dim > .5f); view.invalidate(); if (view.dim < .5f) startSensors(); }
    @Override protected void onPause() { stopSensors(); super.onPause(); }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        NotifService.setListener(null);
        try { unregisterReceiver(rx); } catch (Exception ignored) { }
        try { ((CameraManager) getSystemService(CAMERA_SERVICE)).unregisterTorchCallback(torchCb); } catch (Exception ignored) { }
        earbuds.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (ncOpen) { closeNc(); return; }
        if (testMode) hideAway(null);
    }

    /** En reposo se esconde la barra de arriba (batería) y el brillo baja al mínimo. */
    private void applyBars(boolean dark) {
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;
        if (dark) flags |= View.SYSTEM_UI_FLAG_FULLSCREEN;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = dark ? 0.01f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        getWindow().setAttributes(lp);
        dimUi = dark;
    }

    // ---------- 3D con el giroscopio (suave para no calentar) ----------
    private void startSensors() {
        if (!sensorsOn && gravity != null && prefs.depth() && prefs.tilt3d() > 0) {
            baseX = Float.NaN;
            sm.registerListener(this, gravity, SensorManager.SENSOR_DELAY_UI);
            sensorsOn = true;
        }
    }
    private void stopSensors() { if (sm != null && sensorsOn) { sm.unregisterListener(this); sensorsOn = false; } }

    @Override public void onSensorChanged(SensorEvent e) {
        if (Float.isNaN(baseX)) { baseX = gx = e.values[0]; baseY = gy = e.values[1]; }
        gx += (e.values[0] - gx) * .2f;
        gy += (e.values[1] - gy) * .2f;
        baseX += (gx - baseX) * .01f; baseY += (gy - baseY) * .01f;
        float tx = clamp(-(gx - baseX) / 3f), ty = clamp((gy - baseY) / 3f);
        if (Math.abs(tx - view.tiltX) + Math.abs(ty - view.tiltY) > .012f) view.setTilt(tx, ty);
    }
    @Override public void onAccuracyChanged(Sensor s, int a) { }
    private static float clamp(float v) { return Math.max(-1, Math.min(1, v)); }

    // ---------- modo reposo ----------
    /** Pantalla encendida: se queda oscura (sin barra, brillo mínimo) hasta que la tocas. */
    private void onWake() {
        if (testMode) return;
        if (view.r.charging && prefs.dimCharge()) {
            setDimNow(1f);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            return;
        }
        if (prefs.dimWake()) { setDimNow(1f); return; }
        setDimNow(0f);
        startSensors();
    }

    private void wakeUp() {
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        animateDim(0f, 650, 0);
        startSensors();
    }

    private void setDimNow(float d) {
        if (dimAnim != null) dimAnim.cancel();
        view.setDim(d);
        applyBars(d > .5f);
        notifPill.setAlpha(1 - d);
    }

    private void animateDim(float to, long ms, long delay) {
        if (dimAnim != null) dimAnim.cancel();
        applyBars(to > .5f);
        dimAnim = ValueAnimator.ofFloat(view.dim, to);
        dimAnim.setDuration(ms);
        dimAnim.setStartDelay(delay);
        dimAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        dimAnim.addUpdateListener(a -> { float v = (float) a.getAnimatedValue(); view.setDim(v); notifPill.setAlpha(1 - v); });
        dimAnim.start();
    }

    // ---------- notificaciones ----------
    private void placePill() {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) notifPill.getLayoutParams();
        lp.topMargin = Math.round((LockRenderer.WIDGETS_Y + LockRenderer.WIDGETS_H + 12) * view.getWidth() / 360f);
        notifPill.setLayoutParams(lp);
        FrameLayout.LayoutParams pl = (FrameLayout.LayoutParams) panel.getLayoutParams();
        pl.topMargin = Math.round((LockRenderer.CLOCK_TOP + 84) * view.getWidth() / 360f);
        panel.setLayoutParams(pl);
    }

    private void refreshNotifs() {
        int n = NotifService.items(this).size();
        notifPill.setText(n == 1 ? "1 notificación" : n + " notificaciones");
        notifPill.setVisibility(n > 0 && !ncOpen ? View.VISIBLE : View.GONE);
        if (ncOpen) panel.refresh();
    }

    private void openNc() {
        if (ncOpen) return;
        ncOpen = true;
        stopSensors();
        view.setTilt(0, 0);
        notifPill.setVisibility(View.GONE);
        panel.refresh();
        panel.setVisibility(View.VISIBLE);
        panel.setAlpha(0);
        panel.setTranslationY(Ui.dp(this, 60));
        panel.animate().alpha(1).translationY(0).setDuration(300).setInterpolator(new DecelerateInterpolator(1.8f)).start();
        animateNc(1);
    }

    private void closeNc() {
        if (!ncOpen) return;
        ncOpen = false;
        panel.animate().alpha(0).translationY(Ui.dp(this, 60)).setDuration(220)
                .withEndAction(() -> panel.setVisibility(View.GONE)).start();
        animateNc(0);
        refreshNotifs();
        startSensors();
    }

    private void closeNcNow() {
        ncOpen = false;
        if (ncAnim != null) ncAnim.cancel();
        panel.setVisibility(View.GONE);
        view.setNc(0);
    }

    private void animateNc(float to) {
        if (ncAnim != null) ncAnim.cancel();
        ncAnim = ValueAnimator.ofFloat(view.nc, to);
        ncAnim.setDuration(320);
        ncAnim.setInterpolator(new DecelerateInterpolator(1.8f));
        ncAnim.addUpdateListener(a -> view.setNc((float) a.getAnimatedValue()));
        ncAnim.start();
    }

    @Override public void onCloseRequested() { closeNc(); }
    @Override public void onUnlockRequested() { unlockThen(null); }

    // ---------- gestos ----------
    private boolean onTouch(View v, MotionEvent e) {
        if (unlocking) return true;
        float dp = getResources().getDisplayMetrics().density;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); downT = System.currentTimeMillis(); dragging = false;
                fromBottom = downY > view.getHeight() * .86f;
                h.postDelayed(longPress, 650);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dy = e.getY() - downY, dx = e.getX() - downX;
                if (Math.abs(dy) > 10 * dp || Math.abs(dx) > 10 * dp) h.removeCallbacks(longPress);
                if (Math.abs(dy) > 12 * dp) dragging = true;
                if (dragging && view.dim < .5f && fromBottom && !ncOpen) {
                    float t = Math.min(0, dy);
                    view.setTranslationY(t * .35f);
                    view.setAlpha(1 + t / (view.getHeight() * 1.2f));
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                h.removeCallbacks(longPress);
                float dy = e.getY() - downY, dx = e.getX() - downX;
                long dt = System.currentTimeMillis() - downT;
                if (view.dim > .05f) { wakeUp(); resetPosition(); return true; }
                boolean up = dragging && (dy < -view.getHeight() * .12f || (dy < -50 * dp && dt < 300));
                boolean down = dragging && dy > 60 * dp;
                if (ncOpen) {
                    if (down) closeNc(); else if (up) unlockThen(null);
                    return true;
                }
                if (up) {
                    if (fromBottom) unlockThen(null); else openNc();
                    resetPosition();
                    return true;
                }
                if (!dragging && Math.abs(dx) < 10 * dp && Math.abs(dy) < 10 * dp) {
                    LockRenderer r = view.r;
                    float u = r.u, x = e.getX(), y = e.getY(), sy = r.scY() * u;
                    if (Math.hypot(x - LockRenderer.SC_L * u, y - sy) < 36 * u) runShortcut(prefs.left());
                    else if (Math.hypot(x - LockRenderer.SC_R * u, y - sy) < 36 * u) runShortcut(prefs.right());
                }
                resetPosition();
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                h.removeCallbacks(longPress); resetPosition();
                return true;
        }
        return false;
    }

    private void resetPosition() { view.animate().translationY(0).alpha(1).scaleX(1).scaleY(1).setDuration(220).start(); }

    private void runShortcut(String t) {
        if (t == null || t.isEmpty()) return;
        switch (t) {
            case "linterna":
                if (torchId != null) try { ((CameraManager) getSystemService(CAMERA_SERVICE)).setTorchMode(torchId, !view.r.torch); } catch (Exception ignored) { }
                break;
            case "camara":
                try { startActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE)); }
                catch (Exception ex) { unlockThen(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)); }
                break;
            case "galeria":
                unlockThen(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_GALLERY));
                break;
            case "telefono":
                unlockThen(new Intent(Intent.ACTION_DIAL));
                break;
        }
    }

    // ---------- desbloqueo con Face ID ----------
    private Intent after;
    private int faceTicks;

    private void unlockThen(Intent afterUnlock) {
        after = afterUnlock;
        unlocking = true;
        stopSensors();
        boolean locked = !testMode && km != null && km.isKeyguardLocked() && km.isDeviceLocked();
        // animación: la pantalla se agranda un poco y se desvanece mientras aparece Face ID (sin deslizar de lado)
        view.animate().scaleX(1.08f).scaleY(1.08f).alpha(0).setDuration(300).setInterpolator(new DecelerateInterpolator(1.5f)).start();
        panel.animate().alpha(0).setDuration(200).start();
        if (!prefs.faceUnlock()) { if (locked) askXiaomi(); else h.postDelayed(() -> hideAway(after), 280); return; }
        showFace();
        if (!locked) { h.postDelayed(this::faceOk, 650); return; } // ya reconocido: un instante y se abre
        faceTicks = 0;
        h.postDelayed(facePoll, 250);
    }

    /** Cada 250 ms mira si Xiaomi ya te reconoció; a los 5 s deja salir su PIN, patrón o huella. */
    private final Runnable facePoll = new Runnable() {
        @Override public void run() {
            if (km != null && !km.isDeviceLocked()) { faceOk(); return; }
            faceTicks++;
            if (faceTicks == 6) shake();
            if (faceTicks >= 20) { askXiaomi(); return; }
            h.postDelayed(this, 250);
        }
    };

    private void showFace() {
        Bitmap blur = view.r.faceBackground();
        if (blur != null) faceBg.setImageBitmap(blur);
        faceText.setText("Face ID");
        faceText.setTranslationX(0);
        face.setAlpha(0f);
        face.setScaleX(.96f); face.setScaleY(.96f);
        face.setVisibility(View.VISIBLE);
        face.animate().alpha(1f).scaleX(1).scaleY(1).setDuration(280).setInterpolator(new DecelerateInterpolator(1.5f)).start();
    }

    private void shake() {
        float d = 12 * getResources().getDisplayMetrics().density;
        ValueAnimator a = ValueAnimator.ofFloat(0, -d, d, -d * .6f, d * .6f, 0);
        a.setDuration(450);
        a.addUpdateListener(v -> faceText.setTranslationX((float) v.getAnimatedValue()));
        a.start();
    }

    private void faceOk() {
        h.removeCallbacks(facePoll);
        face.animate().alpha(0).scaleX(1.04f).scaleY(1.04f).setDuration(260).start();
        h.postDelayed(this::askXiaomi, 220);
    }

    /** Se quita Sunroof y queda Xiaomi (PIN, patrón, huella, o ya desbloqueado). */
    private void askXiaomi() {
        h.removeCallbacks(facePoll);
        if (testMode || km == null || !km.isKeyguardLocked()) { hideAway(after); return; }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { hideAway(after); }
            @Override public void onDismissCancelled() { startFresh(); setDimNow(0f); }
            @Override public void onDismissError() { hideAway(after); }
        });
    }

    /** No se cierra: se va al fondo, así la próxima vez aparece al instante. */
    private void hideAway(Intent i) {
        if (i != null) try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        moveTaskToBack(true);
        overridePendingTransition(0, android.R.anim.fade_out);
        h.postDelayed(() -> { face.setVisibility(View.GONE); unlocking = false; }, 400);
    }
}
