package com.asoft.ios;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.IBinder;

/** Keeps this app alive in the background so the provider the hooked apps read from is not killed. */
public class AnnounceKeepAlive extends Service {
    private static final String CHANNEL = "announce_keep";
    private static final int ID = 9101;

    static void set(Context c, boolean on) {
        Intent i = new Intent(c, AnnounceKeepAlive.class);
        if (on) {
            c.startForegroundService(i);
        } else {
            c.stopService(i);
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Announce mic", NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, CHANNEL)
                .setContentTitle("Announce mic is running")
                .setContentText("Kept active in the background for the mic injection")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .build();
        startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        return START_STICKY;
    }
}
