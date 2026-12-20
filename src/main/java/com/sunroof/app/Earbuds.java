package com.sunroof.app;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;

import java.lang.reflect.Method;

/**
 * Batería de los audífonos Bluetooth conectados.
 * Android la avisa con un mensaje del sistema; no todos los audífonos la envían.
 */
public final class Earbuds {
    public interface Listener { void onLevel(int level, String name); }

    private static final String ACTION = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final String EXTRA = "android.bluetooth.device.extra.BATTERY_LEVEL";

    private final Context ctx;
    private final Listener listener;
    private final BroadcastReceiver rx = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            int lvl = i.getIntExtra(EXTRA, -1);
            BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (lvl >= 0) listener.onLevel(lvl, name(d));
        }
    };

    public Earbuds(Context c, Listener l) { ctx = c; listener = l; }

    public void start() {
        try { ctx.registerReceiver(rx, new IntentFilter(ACTION)); } catch (Exception ignored) { }
        readNow();
    }

    public void stop() {
        try { ctx.unregisterReceiver(rx); } catch (Exception ignored) { }
    }

    /** Intenta leer el nivel de los audífonos ya conectados. */
    private void readNow() {
        try {
            BluetoothManager bm = (BluetoothManager) ctx.getSystemService(Context.BLUETOOTH_SERVICE);
            BluetoothAdapter ad = bm != null ? bm.getAdapter() : null;
            if (ad == null || !ad.isEnabled()) return;
            Method connected = BluetoothDevice.class.getMethod("isConnected");
            Method level = BluetoothDevice.class.getMethod("getBatteryLevel");
            for (BluetoothDevice d : ad.getBondedDevices()) {
                if ((boolean) connected.invoke(d)) {
                    int l = (int) level.invoke(d);
                    if (l >= 0) { listener.onLevel(l, name(d)); return; }
                }
            }
        } catch (Throwable ignored) { }
    }

    private String name(BluetoothDevice d) {
        try { String n = d != null ? d.getName() : null; return n != null ? n : "Mis audífonos"; }
        catch (Throwable t) { return "Mis audífonos"; }
    }
}
