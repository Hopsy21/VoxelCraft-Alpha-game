package cz.voxelcraft;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/**
 * 4.0 VoxelCraft Server: keeps the app's process alive while a server runs, also when the app is in the
 * background or its window was closed. It shows a notification with the room code; the native side keeps
 * ticking the world (see main.cpp: the server keeper). Only the server app declares this service.
 */
public class ServerService extends Service {
    static final String CHANNEL = "vc_server";
    static final int ID = 4000;
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifi;

    static void update(Context ctx, boolean running, String status) {
        Intent i = new Intent(ctx, ServerService.class);
        if (!running) {
            ctx.stopService(i);
            return;
        }
        i.putExtra("status", status);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String status = intent != null ? intent.getStringExtra("status") : null;
        Notification n = build(status == null ? "" : status);
        try {
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else
                startForeground(ID, n);
        } catch (RuntimeException e) {
            // Not allowed right now (rare): the server still runs while the app is open.
        }
        if (wake == null) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VoxelCraft:Server");
                wake.setReferenceCounted(false);
                wake.acquire();
            }
            WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm != null) {
                wifi = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "VoxelCraft:Server");
                wifi.setReferenceCounted(false);
                wifi.acquire();
            }
        }
        return START_STICKY;
    }

    private Notification build(String status) {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            if (nm != null && nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "VoxelCraft Server", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        Intent open = new Intent(this, VoxelActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);
        return b.setContentTitle("VoxelCraft Server běží")
                .setContentText(status)
                .setSmallIcon(android.R.drawable.stat_sys_upload_done)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        if (wake != null) wake.release();
        if (wifi != null) wifi.release();
        wake = null;
        wifi = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
