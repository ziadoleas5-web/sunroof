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
 * Deslizas hacia arriba → animación de la cara → si el teléfono ya te reconoció, se abre;
 * si no, a los 5 segundos aparece el PIN o patrón de Xiaomi.
 */
public class LockActivity extends Activity implements SensorEventListener {
    public static final String EXTRA_TEST = "test";

    private LockScreenView view;
    private FrameLayout face;
    private ImageView faceBg;
    private TextView faceText;
    private Prefs prefs;
    private boolean testMode, unlocking;
    private final Handler h = new Handler(Looper.getMainLooper());
    private ValueAnimator dimAnim;
    private String torchId;
    private Earbuds earbuds;

    // gestos
    private float downX, downY;
    private long downT;
    private boolean dragging;
    private final Runnable longPress = () -> {
        if (!dragging && view.dim < .05f) unlockThen(new Intent(this, EditorActivity.class));
    };

    // giroscopio (gravedad)
    private SensorManager sm;
    private Sensor gravity;
    private float gx, gy, baseX = Float.NaN, baseY = Float.NaN;

    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            String a = i.getAction();
            if (Intent.ACTION_SCREEN_OFF.equals(a)) {
                resetFace(); resetPosition();
                if (prefs.dimWake() || prefs.dimCharge()) setDimNow(1f);
                stopSensors();
            } else if (Intent.ACTION_SCREEN_ON.equals(a)) {
                onWake();
            } else if (Intent.ACTION_BATTERY_CHANGED.equals(a)) {
                int lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                int st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                view.r.battery = lvl >= 0 ? Math.round(lvl * 100f / sc) : -1;
                view.r.charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
                if (!view.r.charging) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                view.invalidate();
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
        testMode = getIntent().getBooleanExtra(EXTRA_TEST, false);
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS);
        if (Build.VERSION.SDK_INT >= 28) getWindow().getAttributes().layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        view = new LockScreenView(this);
        root.addView(view, new FrameLayout.LayoutParams(-1, -1));

        // pantalla de la cara: tu fondo muy difuminado y un texto en medio
        face = new FrameLayout(this);
        faceBg = new ImageView(this);
        faceBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        face.addView(faceBg, new FrameLayout.LayoutParams(-1, -1));
        View shade = new View(this);
        shade.setBackgroundColor(0x1F000000);
        face.addView(shade, new FrameLayout.LayoutParams(-1, -1));
        faceText = new TextView(this);
        faceText.setTextColor(Color.WHITE);
        faceText.setTextSize(15);
        faceText.setTypeface(Fonts.ui(this));
        faceText.setShadowLayer(8, 0, 1, 0x40000000);
        face.addView(faceText, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        face.setVisibility(View.GONE);
        face.setOnClickListener(v -> askXiaomi());
        root.addView(face, new FrameLayout.LayoutParams(-1, -1));

        setContentView(root);
        hideBars();
        view.setOnTouchListener(this::onTouch);

        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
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

        if (testMode) { view.setDim(1f); h.postDelayed(this::onWake, 400); }
        else if (prefs.dimWake() || prefs.dimCharge()) view.setDim(1f);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        testMode = i.getBooleanExtra(EXTRA_TEST, false);
        view.reload(); resetFace(); resetPosition();
        if (testMode) { view.setDim(1f); h.postDelayed(this::onWake, 400); }
    }

    @Override protected void onResume() { super.onResume(); hideBars(); view.reload(); startSensors(); }
    @Override protected void onPause() { stopSensors(); super.onPause(); }

    @Override protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        try { unregisterReceiver(rx); } catch (Exception ignored) { }
        try { ((CameraManager) getSystemService(CAMERA_SERVICE)).unregisterTorchCallback(torchCb); } catch (Exception ignored) { }
        earbuds.stop();
        super.onDestroy();
    }

    @Override public void onBackPressed() { if (testMode) finish(); }

    private void hideBars() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    // ---------- 3D con el giroscopio ----------
    private void startSensors() {
        if (gravity != null && prefs.depth() && prefs.tilt3d() > 0) {
            baseX = Float.NaN;
            sm.registerListener(this, gravity, SensorManager.SENSOR_DELAY_GAME);
        }
    }
    private void stopSensors() { if (sm != null) sm.unregisterListener(this); }

    @Override public void onSensorChanged(SensorEvent e) {
        gx += (e.values[0] - gx) * .15f;
        gy += (e.values[1] - gy) * .15f;
        if (Float.isNaN(baseX)) { baseX = gx = e.values[0]; baseY = gy = e.values[1]; }
        // la posición "normal" se va adaptando despacio a cómo sostienes el teléfono
        baseX += (gx - baseX) * .01f; baseY += (gy - baseY) * .01f;
        float tx = clamp(-(gx - baseX) / 3f), ty = clamp((gy - baseY) / 3f);
        if (Math.abs(tx - view.tiltX) + Math.abs(ty - view.tiltY) > .004f) view.setTilt(tx, ty);
    }
    @Override public void onAccuracyChanged(Sensor s, int a) { }
    private static float clamp(float v) { return Math.max(-1, Math.min(1, v)); }

    // ---------- modo reposo ----------
    private void onWake() {
        startSensors();
        if (!testMode && view.r.charging && prefs.dimCharge()) {
            setDimNow(1f);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            return;
        }
        animateDim(0f, prefs.dimWake() || testMode ? 900 : 0, 120);
    }
    private void setDimNow(float d) { if (dimAnim != null) dimAnim.cancel(); view.setDim(d); }
    private void animateDim(float to, long ms, long delay) {
        if (dimAnim != null) dimAnim.cancel();
        if (ms == 0) { view.setDim(to); return; }
        dimAnim = ValueAnimator.ofFloat(view.dim, to);
        dimAnim.setDuration(ms);
        dimAnim.setStartDelay(delay);
        dimAnim.setInterpolator(new DecelerateInterpolator(1.6f));
        dimAnim.addUpdateListener(a -> view.setDim((float) a.getAnimatedValue()));
        dimAnim.start();
    }

    // ---------- gestos ----------
    private boolean onTouch(View v, MotionEvent e) {
        if (unlocking) return true;
        float dp = getResources().getDisplayMetrics().density;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = e.getX(); downY = e.getY(); downT = System.currentTimeMillis(); dragging = false;
                h.postDelayed(longPress, 650);
                return true;
            case MotionEvent.ACTION_MOVE: {
                float dy = e.getY() - downY, dx = e.getX() - downX;
                if (Math.abs(dy) > 10 * dp || Math.abs(dx) > 10 * dp) h.removeCallbacks(longPress);
                if (dy < -12 * dp) dragging = true;
                if (dragging && view.dim < .5f) {
                    float t = Math.min(0, dy);
                    view.setTranslationY(t);
                    view.setAlpha(1 + t / (view.getHeight() * .9f));
                }
                return true;
            }
            case MotionEvent.ACTION_UP: {
                h.removeCallbacks(longPress);
                float dy = e.getY() - downY, dx = e.getX() - downX;
                long dt = System.currentTimeMillis() - downT;
                if (view.dim > .05f) {
                    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    animateDim(0f, 700, 0); resetPosition();
                    return true;
                }
                boolean fling = dy < -60 * dp && dt < 300;
                if (dragging && (-dy > view.getHeight() * .18f || fling)) { unlockThen(null); return true; }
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

    private void resetPosition() { view.animate().translationY(0).alpha(1).setDuration(220).start(); }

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

    // ---------- desbloqueo con la "cara" ----------
    private Intent after;
    private int faceTicks;

    private void unlockThen(Intent afterUnlock) {
        after = afterUnlock;
        unlocking = true;
        view.animate().translationY(-view.getHeight()).alpha(0).setDuration(260).start();
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (testMode || km == null || !km.isKeyguardLocked()) {
            if (prefs.faceUnlock()) { showFace(); h.postDelayed(this::faceOk, 1100); }
            else h.postDelayed(() -> finishAndOpen(after), 260);
            return;
        }
        if (!prefs.faceUnlock()) { askXiaomi(); return; }
        showFace();
        faceTicks = 0;
        h.postDelayed(facePoll, 250);
    }

    /** Mira cada 250 ms si Xiaomi ya te reconoció la cara; a los 5 s pide el código. */
    private final Runnable facePoll = new Runnable() {
        @Override public void run() {
            KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
            if (km != null && !km.isDeviceLocked()) { faceOk(); return; }
            faceTicks++;
            if (faceTicks == 6) { // ~1.5 s sin reconocer: se sacude como en el iPhone
                faceText.setText("No se reconoce");
                faceText.animate().translationX(0).setDuration(0).start();
                shake();
            }
            if (faceTicks >= 20) { askXiaomi(); return; }
            h.postDelayed(this, 250);
        }
    };

    private void showFace() {
        Bitmap blur = view.r.faceBackground();
        if (blur != null) faceBg.setImageBitmap(blur);
        faceText.setText("Reconocimiento facial");
        face.setAlpha(0f);
        face.setVisibility(View.VISIBLE);
        face.animate().alpha(1f).setDuration(200).start();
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
        face.animate().alpha(0).setDuration(350).start();
        h.postDelayed(this::askXiaomi, 300);
    }

    /** Se quita Sunroof y queda el bloqueo de Xiaomi (PIN, patrón o la cara ya aceptada). */
    private void askXiaomi() {
        h.removeCallbacks(facePoll);
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (testMode || km == null || !km.isKeyguardLocked()) { finishAndOpen(after); return; }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override public void onDismissSucceeded() { finishAndOpen(after); }
            @Override public void onDismissCancelled() { resetFace(); resetPosition(); }
            @Override public void onDismissError() { finishAndOpen(after); }
        });
    }

    private void resetFace() {
        h.removeCallbacks(facePoll);
        unlocking = false;
        face.setVisibility(View.GONE);
        faceText.setTranslationX(0);
    }

    private void finishAndOpen(Intent i) {
        if (i != null) try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Exception ignored) { }
        finish();
        overridePendingTransition(0, android.R.anim.fade_out);
    }
}
