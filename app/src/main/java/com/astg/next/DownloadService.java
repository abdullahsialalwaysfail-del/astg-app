package com.astg.next;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

/** Keeps downloads alive in the background and shows one progress notification. */
public class DownloadService extends Service {
    private static final int NOTIFICATION_ID = 2001;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private NotificationManager manager;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            final long[] s = Downloads.get(DownloadService.this).activeSummary();
            if (s[0] == 0) {
                ServiceCompat.stopForeground(DownloadService.this,
                        ServiceCompat.STOP_FOREGROUND_REMOVE);
                stopSelf();
                return;
            }
            manager.notify(NOTIFICATION_ID, build(s));
            handler.postDelayed(this, 1000);
        }
    };

    public static void start(final Context context) {
        ContextCompat.startForegroundService(context,
                new Intent(context, DownloadService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
    }

    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        final long[] s = Downloads.get(this).activeSummary();
        ServiceCompat.startForeground(this, NOTIFICATION_ID, build(s),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_NOT_STICKY;
    }

    private Notification build(final long[] s) {
        final int percent = s[2] > 0 ? (int) Math.min(100, s[1] * 100 / s[2]) : 0;
        final StringBuilder text = new StringBuilder();
        if (s[2] > 0) {
            text.append(percent).append("%");
        }
        if (s[3] > 0) {
            if (text.length() > 0) {
                text.append("  \u2022  ");
            }
            text.append(Fmt.bytes(s[3])).append("/s");
        }
        return new NotificationCompat.Builder(this, Downloads.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(getString(R.string.downloads_active, (int) s[0]))
                .setContentText(text.length() == 0 ? getString(R.string.downloading) : text)
                .setProgress(100, percent, s[2] <= 0)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }

    @Nullable
    @Override
    public IBinder onBind(final Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(tick);
    }
}
