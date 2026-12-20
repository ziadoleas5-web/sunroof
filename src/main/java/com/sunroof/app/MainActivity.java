package com.sunroof.app;

import android.Manifest;
import android.app.Activity;
import android.app.AppOpsManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.reflect.Method;

/** La app Sunroof: Inicio (permisos), Personalizar y Ajustes, con la barra de abajo. */
public class MainActivity extends Activity {
    private Prefs prefs;
    private FrameLayout page;
    private LinearLayout tabs;
    private String tab = "inicio";
    private LockScreenView preview;

    /** {clave, título, explicación, icono} */
    private static final String[][] PERMS = {
            {"overlay", "Mostrar sobre otras apps", "Para ponerse encima del bloqueo de Xiaomi"},
            {"miui", "Mostrar en pantalla de bloqueo", "Permiso especial de Xiaomi (y ventanas en segundo plano)"},
            {"camara", "Cámara y linterna", "Para los atajos de abajo"},
            {"llamadas", "Teléfono y llamadas", "Para el atajo de teléfono"},
            {"notif", "Notificaciones", "Aviso de que Sunroof está activo"},
            {"notifacc", "Acceso a notificaciones", "Para verlas en la pantalla de bloqueo, como en el iPhone"},
            {"bluetooth", "Bluetooth", "Para la batería de tus audífonos"},
            {"autostart", "Inicio automático", "Que siga funcionando al reiniciar"},
            {"bateria", "Batería sin restricciones", "Que Xiaomi no la cierre"},
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = new Prefs(this);
        getWindow().setStatusBarColor(Ui.CREAM);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        getWindow().setNavigationBarColor(Color.WHITE);

        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.CREAM);
        page = new FrameLayout(this);
        root.addView(page, new LinearLayout.LayoutParams(-1, 0, 1f));
        tabs = Ui.row(this);
        tabs.setBackgroundColor(Color.WHITE);
        tabs.setElevation(Ui.dp(this, 8));
        tabs.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        root.addView(tabs, new LinearLayout.LayoutParams(-1, -2));
        setContentView(root);
        if (prefs.enabled()) try { LockService.start(this); } catch (Exception ignored) { }
    }

    @Override protected void onResume() { super.onResume(); show(tab); }

    private void show(String t) {
        tab = t;
        page.removeAllViews();
        preview = null;
        ScrollView sv = new ScrollView(this);
        LinearLayout c = Ui.col(this);
        int p = Ui.dp(this, 18);
        c.setPadding(p, Ui.dp(this, 20), p, Ui.dp(this, 24));
        sv.addView(c);
        page.addView(sv);
        if (t.equals("inicio")) buildHome(c);
        else if (t.equals("personalizar")) buildCustomize(c);
        else buildSettings(c);
        buildTabs();
    }

    private void buildTabs() {
        tabs.removeAllViews();
        String[][] items = {{"inicio", "Inicio"}, {"personalizar", "Personalizar"}, {"ajustes", "Ajustes"}};
        int[] icons = {R.drawable.ic_home, R.drawable.ic_phone, R.drawable.ic_gear};
        for (int i = 0; i < 3; i++) {
            final String key = items[i][0];
            boolean on = key.equals(tab), mid = i == 1;
            LinearLayout cell = Ui.col(this);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView iv = new ImageView(this);
            iv.setImageResource(icons[i]);
            iv.setColorFilter(mid ? Ui.INK : (on ? Ui.INK : 0xFFA39D8E));
            int s = Ui.dp(this, mid ? 52 : 28);
            if (mid) {
                iv.setBackground(Ui.oval(Ui.SUN));
                iv.setElevation(Ui.dp(this, 6));
                int pd = Ui.dp(this, 13);
                iv.setPadding(pd, pd, pd, pd);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
            if (mid) lp.topMargin = -Ui.dp(this, 24);
            cell.addView(iv, lp);
            cell.addView(Ui.text(this, items[i][1], 11, on ? Ui.INK : 0xFFA39D8E, 600));
            cell.setOnClickListener(v -> show(key));
            tabs.addView(cell, new LinearLayout.LayoutParams(0, -2, 1f));
        }
    }

    private void title(LinearLayout c, String t, String sub, boolean logo) {
        LinearLayout r = Ui.row(this);
        if (logo) {
            ImageView iv = new ImageView(this);
            iv.setImageResource(R.mipmap.ic_launcher);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 34), Ui.dp(this, 34));
            lp.rightMargin = Ui.dp(this, 10);
            r.addView(iv, lp);
        }
        r.addView(Ui.text(this, t, 28, Ui.INK, 700));
        c.addView(r);
        TextView s = Ui.text(this, sub, 14, Ui.MUTED, 400);
        c.addView(s, Ui.mw(this, 2));
    }

    // ---------- Inicio: activar y permisos ----------
    private void buildHome(LinearLayout c) {
        title(c, "Sunroof", "Tu pantalla de bloqueo, a tu manera.", true);
        LinearLayout on = Ui.card(this);
        on.addView(Ui.labeled(this, "Sunroof activado",
                prefs.enabled() ? "Se pone encima del bloqueo de Xiaomi" : "Apagado: verás el bloqueo normal de Xiaomi",
                Ui.sw(this, prefs.enabled(), (b, v) -> {
                    prefs.put("enabled", v);
                    if (v) LockService.start(this); else LockService.stop(this);
                    show(tab);
                }), false));
        c.addView(on, Ui.mw(this, 16));

        LinearLayout card = Ui.card(this);
        int done = 0;
        for (String[] p : PERMS) if (granted(p[0])) done++;
        card.addView(Ui.text(this, "Permisos", 16, Ui.INK, 700));
        View bar = new View(this);
        bar.setBackground(Ui.round(0xFFEEE6D4, Ui.dp(this, 3)));
        FrameLayout barBox = new FrameLayout(this);
        barBox.addView(bar, new FrameLayout.LayoutParams(-1, Ui.dp(this, 6)));
        View fill = new View(this);
        fill.setBackground(Ui.round(Ui.SUN, Ui.dp(this, 3)));
        final int doneF = done;
        barBox.post(() -> {
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(barBox.getWidth() * doneF / PERMS.length, Ui.dp(this, 6));
            fill.setLayoutParams(lp);
        });
        barBox.addView(fill, new FrameLayout.LayoutParams(0, Ui.dp(this, 6)));
        card.addView(barBox, Ui.mw(this, 8));
        card.addView(Ui.text(this, done + " de " + PERMS.length + " listos" + (done == PERMS.length ? " · ¡todo listo!" : ""), 12, Ui.MUTED, 400), Ui.mw(this, 4));
        for (String[] p : PERMS) {
            boolean ok = granted(p[0]);
            LinearLayout row = Ui.row(this);
            row.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
            LinearLayout t = Ui.col(this);
            t.addView(Ui.text(this, p[1], 14, Ui.INK, 600));
            t.addView(Ui.text(this, p[2], 12, Ui.MUTED, 400));
            row.addView(t, Ui.weight1());
            TextView btn = Ui.text(this, ok ? "✓ Listo" : "Permitir", 13, ok ? 0xFF1F8A43 : Ui.INK, 700);
            btn.setBackground(Ui.round(ok ? 0xFFE8F6EC : Ui.SUN, Ui.dp(this, 16)));
            btn.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            btn.setOnClickListener(v -> request(p[0]));
            row.addView(btn);
            card.addView(row);
        }
        c.addView(card, Ui.mw(this, 14));
        c.addView(Ui.pill(this, "Permitir todo", Ui.SUN, Ui.INK, v -> {
            for (String[] p : PERMS) if (!granted(p[0])) { request(p[0]); return; }
            toast("Ya tienes todos los permisos");
        }), Ui.mw(this, 14));
        c.addView(Ui.text(this, "Consejo: en Recientes, mantén pulsado Sunroof y toca el candado para que Xiaomi nunca la cierre.", 12, Ui.MUTED, 400), Ui.mw(this, 12));
    }

    private boolean granted(String k) {
        switch (k) {
            case "overlay": return Settings.canDrawOverlays(this);
            case "miui": {
                Boolean a = miuiOp(10020), b = miuiOp(10021);
                return (a != null && b != null) ? (a && b) : prefs.flag("ok_miui");
            }
            case "camara": return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
            case "llamadas": return checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
            case "notif": return ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).areNotificationsEnabled();
            case "notifacc": return NotifService.enabled(this);
            case "bluetooth": return Build.VERSION.SDK_INT < 31 || checkSelfPermission("android.permission.BLUETOOTH_CONNECT") == PackageManager.PERMISSION_GRANTED;
            case "autostart": return prefs.flag("ok_autostart");
            case "bateria": return ((PowerManager) getSystemService(POWER_SERVICE)).isIgnoringBatteryOptimizations(getPackageName());
        }
        return false;
    }

    private void request(String k) {
        String pkg = getPackageName();
        switch (k) {
            case "overlay": open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + pkg))); break;
            case "miui": {
                prefs.put("ok_miui", true); // no siempre se puede comprobar: se marca al abrirlo
                Intent i = new Intent("miui.intent.action.APP_PERM_EDITOR");
                i.setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity");
                i.putExtra("extra_pkgname", pkg);
                if (!open(i)) appDetails();
                toast("Activa «Mostrar en pantalla de bloqueo» y «Ventanas emergentes en segundo plano»");
                break;
            }
            case "camara": requestPermissions(new String[]{Manifest.permission.CAMERA}, 1); break;
            case "llamadas": requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 2); break;
            case "notif":
                if (Build.VERSION.SDK_INT >= 33) requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3);
                else open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg));
                break;
            case "notifacc":
                open(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"));
                toast("Busca Sunroof en la lista y actívalo");
                break;
            case "bluetooth": if (Build.VERSION.SDK_INT >= 31) requestPermissions(new String[]{"android.permission.BLUETOOTH_CONNECT"}, 4); break;
            case "autostart": {
                prefs.put("ok_autostart", true);
                Intent i = new Intent();
                i.setComponent(new ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"));
                if (!open(i)) appDetails();
                toast("Busca Sunroof y activa el inicio automático");
                break;
            }
            case "bateria": open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + pkg))); break;
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) { super.onRequestPermissionsResult(code, p, r); show(tab); }

    private boolean open(Intent i) { try { startActivity(i); return true; } catch (Exception e) { return false; } }
    private void appDetails() { open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))); }

    private Boolean miuiOp(int op) {
        try {
            AppOpsManager ops = (AppOpsManager) getSystemService(APP_OPS_SERVICE);
            Method m = AppOpsManager.class.getMethod("checkOpNoThrow", int.class, int.class, String.class);
            return (int) m.invoke(ops, op, android.os.Process.myUid(), getPackageName()) == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) { return null; }
    }

    // ---------- Personalizar ----------
    private void buildCustomize(LinearLayout c) {
        title(c, "Personalizar", "Así se ve ahora tu pantalla de bloqueo.", false);
        preview = new LockScreenView(this, false);
        preview.r.battery = 82;
        preview.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), Ui.dp(MainActivity.this, 28)); }
        });
        preview.setClipToOutline(true);
        preview.setElevation(Ui.dp(this, 10));
        preview.setOnClickListener(v -> startActivity(new Intent(this, EditorActivity.class)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(this, 200), Ui.dp(this, 444));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Ui.dp(this, 14);
        c.addView(preview, lp);
        c.addView(Ui.pill(this, "Personalizar pantalla", Ui.SUN, Ui.INK, v -> startActivity(new Intent(this, EditorActivity.class))), Ui.mw(this, 18));

        c.addView(Ui.text(this, "Estilos rápidos", 15, Ui.INK, 700), Ui.mw(this, 20));
        LinearLayout pr = Ui.row(this);
        Object[][] presets = {
                {"Cristal alto", 0, 130, "vidrio", Prefs.COLOR_AUTO, 1f, 1f, 0xFF5A7FA8},
                {"Sólido del fondo", 0, 180, "solido", Prefs.COLOR_AUTO, 1.05f, .9f, 0xFFC9A6A0},
                {"Stencil largo", 4, 800, "vidrio", 0xFFFFFFFF, 2.4f, 1f, 0xFF3D3027}};
        for (Object[] p : presets) {
            TextView t = Ui.text(this, "9:41\n" + p[0], 12, Color.WHITE, 600);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.round((int) p[7], Ui.dp(this, 16)));
            t.setPadding(0, Ui.dp(this, 12), 0, Ui.dp(this, 12));
            t.setOnClickListener(v -> {
                prefs.edit().putInt("font", (int) p[1]).putInt("weight", (int) p[2]).putString("look", (String) p[3])
                        .putInt("color", (int) p[4]).putFloat("stretch", (float) p[5]).putFloat("opacity", (float) p[6]).apply();
                preview.reload();
                toast("Estilo aplicado");
            });
            LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(0, -2, 1f);
            l2.setMargins(Ui.dp(this, 4), 0, Ui.dp(this, 4), 0);
            pr.addView(t, l2);
        }
        c.addView(pr, Ui.mw(this, 8));
        c.addView(Ui.pill(this, "Probar el bloqueo", Ui.INK, Color.WHITE,
                v -> startActivity(new Intent(this, LockActivity.class).putExtra(LockActivity.EXTRA_TEST, true))), Ui.mw(this, 14));
    }

    // ---------- Ajustes ----------
    private void buildSettings(LinearLayout c) {
        title(c, "Ajustes", "Cómo funciona Sunroof en tu teléfono.", false);
        LinearLayout a = Ui.card(this);
        a.addView(Ui.text(this, "Desbloqueo", 16, Ui.INK, 700));
        a.addView(Ui.labeled(this, "Face ID", "Animación al deslizar hacia arriba para abrir",
                Ui.sw(this, prefs.faceUnlock(), (b, v) -> prefs.put("face", v)), false));
        a.addView(Ui.text(this, "La cara la reconoce el desbloqueo facial de tu Xiaomi (actívalo en Ajustes › Contraseñas y seguridad). Sunroof pone la animación encima; si en 5 segundos no te reconoce, sale tu PIN, patrón o huella de Xiaomi. Si te desbloqueas con la huella, sale un candado abierto arriba y al deslizar se abre directo.", 12, Ui.MUTED, 400), Ui.mw(this, 4));
        c.addView(a, Ui.mw(this, 16));

        LinearLayout d = Ui.card(this);
        d.addView(Ui.text(this, "Efecto 3D", 16, Ui.INK, 700));
        d.addView(Ui.labeled(this, "Intensidad", "Se mueve al inclinar el teléfono (solo con profundidad)", null, false));
        d.addView(Ui.slider(this, 0, 1, prefs.tilt3d(), 0xFFE0A800, v -> prefs.put("tilt3d", v)));
        c.addView(d, Ui.mw(this, 14));

        LinearLayout s = Ui.card(this);
        s.addView(Ui.text(this, "Pantalla", 16, Ui.INK, 700));
        s.addView(Ui.labeled(this, "Brillo del fondo", null, null, false));
        s.addView(Ui.slider(this, .3f, 1, prefs.bright(), 0xFFE0A800, v -> prefs.put("bright", v)));
        s.addView(Ui.labeled(this, "Botones y widgets", null, null, false));
        s.addView(Ui.seg(this, new String[]{"burbuja", "color"}, new String[]{"Burbuja", "Del fondo"}, prefs.btn(), false, v -> { prefs.put("btn", v); show(tab); }));
        s.addView(Ui.labeled(this, "Reposo al encender", "Oscuro, sin barra de arriba, hasta que la toques", Ui.sw(this, prefs.dimWake(), (b, v) -> prefs.put("dimWake", v)), false), Ui.mw(this, 6));
        s.addView(Ui.labeled(this, "Reposo mientras carga", "Se queda encendido y oscuro", Ui.sw(this, prefs.dimCharge(), (b, v) -> prefs.put("dimCharge", v)), false));
        c.addView(s, Ui.mw(this, 14));

        c.addView(Ui.pill(this, "Restablecer todo", Ui.INK, Color.WHITE, v -> {
            LockService.stop(this);
            prefs.resetAll();
            toast("Todo restablecido");
            show(tab);
        }), Ui.mw(this, 18));
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
