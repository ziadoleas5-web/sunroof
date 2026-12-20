package com.sunroof.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Vuelve a activar Sunroof cuando reinicias el teléfono. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        if (new Prefs(c).enabled()) {
            try { LockService.start(c); } catch (Exception ignored) { }
        }
    }
}
