package com.adham.mailassistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;

public class PollService extends Service {
    private static final long INTERVAL_MS = 15 * 1000; // 15 seconds
    private static final String CH_SERVICE = "service";
    private HandlerThread thread;
    private Handler worker;
    private int ticks = 0;
    private final Runnable loop = new Runnable() {
        public void run() {
            MailStore.saveError(PollService.this, "service alive, polling");
            if (++ticks % 4 == 1) MailStore.log(PollService.this, "service alive, polling");
            try { MailPoller.pollOnce(PollService.this); }
            catch (Throwable t) { MailStore.saveError(PollService.this, "poll: " + t); }
            if (worker != null) worker.postDelayed(this, INTERVAL_MS);
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLogger.install(this);
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel svc = new NotificationChannel(CH_SERVICE, "Assistant service", NotificationManager.IMPORTANCE_MIN);
        nm.createNotificationChannel(svc);
        MailPoller.ensureChannels(this);
        thread = new HandlerThread("poll");
        thread.start();
        worker = new Handler(thread.getLooper());
        AlarmScheduler.scheduleNext(this);
        MailStore.log(this, "service created");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        Notification n = new Notification.Builder(this, CH_SERVICE)
            .setContentTitle("Email assistant running")
            .setContentText("I\u2019ll ring when important mail arrives")
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setOngoing(true)
            .build();
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34)
                startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            else
                startForeground(1, n);
        } catch (Throwable t) {
            MailStore.saveError(this, "startForeground: " + t);
            try { startForeground(1, n); } catch (Throwable ignored) {}
        }
        if (worker != null) {
            worker.removeCallbacks(loop);
            worker.postDelayed(loop, 3000);
        }
        MailStore.log(this, "service startCommand");
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        MailStore.log(this, "service destroyed");
        if (worker != null) worker.removeCallbacks(loop);
        if (thread != null) thread.quitSafely();
        AlarmScheduler.scheduleNext(this); // receiver will nudge the service back
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        MailStore.log(this, "app swiped away — arming restart alarm");
        try {
            android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
            android.app.PendingIntent pi = android.app.PendingIntent.getBroadcast(this, 0,
                new Intent(this, PollReceiver.class),
                android.app.PendingIntent.FLAG_UPDATE_CURRENT | android.app.PendingIntent.FLAG_IMMUTABLE);
            long at = System.currentTimeMillis() + 3000;
            if (android.os.Build.VERSION.SDK_INT >= 31 && am.canScheduleExactAlarms())
                am.setExactAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi);
            else
                am.setAndAllowWhileIdle(android.app.AlarmManager.RTC_WAKEUP, at, pi);
        } catch (Throwable t) { MailStore.saveError(this, "taskRemoved restart: " + t); }
        super.onTaskRemoved(rootIntent);
    }
    @Override
    public IBinder onBind(Intent i) { return null; }
}
