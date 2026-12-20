package com.sunroof.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.IBinder;

/** Se queda vigilando: cuando apagas la pantalla, pone Sunroof encima del bloqueo. */
public class LockService extends Service {
    private static final String CHANNEL = "sunroof";

    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (!new Prefs(c).enabled()) return;
            preload(c);
            Intent lock = new Intent(c, LockActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                            | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
            try { c.startActivity(lock); } catch (Exception ignored) { }
        }
    };

    /** Deja la pantalla de bloqueo calculada en memoria, para que aparezca al instante. */
    static void preload(Context c) {
        new Thread(() -> {
            try {
                android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
                ((android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(dm);
                LockRenderer.shared(c).ensure(dm.widthPixels, dm.heightPixels);
            } catch (Throwable ignored) { }
        }).start();
    }

    public static void start(Context c) {
        c.startForegroundService(new Intent(c, LockService.class));
    }

    public static void stop(Context c) {
        c.stopService(new Intent(c, LockService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "Sunroof activo", NotificationManager.IMPORTANCE_MIN);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);

        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Sunroof está activo")
                .setContentText("Tu pantalla de bloqueo personalizada está lista")
                .setContentIntent(open)
                .setOngoing(true)
                .build();
        startForeground(1, n);

        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        preload(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) { return START_STICKY; }

    @Override public void onDestroy() {
        try { unregisterReceiver(screenOff); } catch (Exception ignored) { }
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
