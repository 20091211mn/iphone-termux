package io.github.termuxtwo;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

/** Keeps the terminal running while the app is not on screen. */
public class KeepAliveService extends Service {

    private static final String STOP = "io.github.termuxtwo.STOP";
    private static final String CHANNEL = "session";

    private PowerManager.WakeLock wakeLock;

    static void start(Context context) {
        Intent intent = new Intent(context, KeepAliveService.class);
        if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
        else context.startService(intent);
    }

    static void stop(Context context) {
        context.stopService(new Intent(context, KeepAliveService.class));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, notification());
        if (intent != null && STOP.equals(intent.getAction())) {
            MainActivity.quit();
            stopSelf();
            return START_NOT_STICKY;
        }
        boolean awake = getSharedPreferences("settings", MODE_PRIVATE).getBoolean("keepAwake", true);
        if (wakeLock == null) {
            wakeLock = ((PowerManager) getSystemService(POWER_SERVICE))
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "termux2:session");
            wakeLock.setReferenceCounted(false);
        }
        if (awake) wakeLock.acquire();
        else if (wakeLock.isHeld()) wakeLock.release();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onDestroy();
    }

    private Notification notification() {
        String saved = getSharedPreferences("settings", MODE_PRIVATE).getString("language", null);
        boolean arabic = "ar".equals(saved != null ? saved
            : getResources().getConfiguration().getLocales().get(0).getLanguage());

        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                CHANNEL, arabic ? "الجلسة" : "Session", NotificationManager.IMPORTANCE_LOW));
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this);
        }
        PendingIntent open = PendingIntent.getActivity(this, 0,
            new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 1,
            new Intent(this, KeepAliveService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return builder
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Termux 2")
            .setContentText(arabic ? "يعمل في الخلفية" : "Running in the background")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(new Notification.Action.Builder(null, arabic ? "إيقاف" : "Stop", stop).build())
            .build();
    }
}
