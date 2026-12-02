package com.adham.mailassistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.os.PowerManager;
import java.util.ArrayList;
import java.util.List;

// Shared poll + ring logic used by PollService (foreground loop) and PollReceiver (alarm chain).
public class MailPoller {
    private static final String CH_CALLS = "calls";

    public static void ensureChannels(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel calls = new NotificationChannel(CH_CALLS, "Email calls", NotificationManager.IMPORTANCE_HIGH);
        calls.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
            new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
        calls.enableVibration(true);
        calls.setVibrationPattern(new long[]{0, 800, 400, 800});
        calls.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        calls.setBypassDnd(true);
        nm.createNotificationChannel(calls);
    }

    public static void pollOnce(Context ctx) {
        MailStore.log(ctx, "poll start");
        PowerManager.WakeLock wl = ((PowerManager) ctx.getSystemService(Context.POWER_SERVICE))
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ma:poll");
        try { wl.acquire(2 * 60 * 1000L); } catch (Throwable t) { MailStore.log(ctx, "wakelock skipped: " + t); }
        try {
            String email = MailStore.getEmail(ctx), pass = MailStore.getPass(ctx);
            if (email.isEmpty()) { MailStore.log(ctx, "poll: no creds"); return; }
            List<MailMessage> list = new ArrayList<MailMessage>();
            String err = null;
            try {
                for (MailMessage m : new GmailFeedClient().fetchUnread(email, pass, 8))
                    if (MainActivity.isImportant(m, email)) list.add(m);
            } catch (Exception feedEx) {
                err = String.valueOf(feedEx.getMessage());
                try {
                    for (MailMessage m : new ImapClient().fetchUnseen(email, pass, 8))
                        if (MainActivity.isImportant(m, email)) list.add(m);
                    err = null;
                } catch (Exception imapEx) { err = err + " / imap: " + imapEx.getMessage(); }
            }
            if (err != null) { MailStore.log(ctx, "poll error: " + err); MailStore.saveError(ctx, "poll: " + err); return; }
            MailStore.saveError(ctx, "poll ok, " + list.size() + " important");
            if (list.isEmpty()) { MailStore.log(ctx, "poll: 0 important"); return; }
            MailStore.log(ctx, "poll: " + list.size() + " important");
            String newest = list.get(0).uid;
            String last = MailStore.lastSeenUid(ctx);
            MailStore.current = list;
            MailStore.saveCache(ctx, list);
            if (last.isEmpty()) {
                MailStore.setLastSeenUid(ctx, newest);
            } else if (!newest.equals(last)) {
                MailStore.setLastSeenUid(ctx, newest);
                ringNow(ctx, list.size());
            }
        } catch (Throwable t) {
            MailStore.log(ctx, "poll crash-guard: " + t);
        } finally {
            try { if (wl.isHeld()) wl.release(); } catch (Throwable ignored) {}
        }
    }

    public static void ringNow(Context ctx, int count) {
        try {
            ensureChannels(ctx);
            Intent call = new Intent(ctx, CallActivity.class);
            call.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent pi = PendingIntent.getActivity(ctx, 0, call,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification n = new Notification.Builder(ctx, CH_CALLS)
                .setContentTitle("📧 Email assistant ringing")
                .setContentText(count + " important emails - tap to answer")
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setCategory(Notification.CATEGORY_CALL)
                .setPriority(Notification.PRIORITY_MAX)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setFullScreenIntent(pi, true)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setOngoing(false)
                .build();
            ((NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE)).notify(7, n);
            MailStore.log(ctx, "RING posted (" + count + " important)");
        } catch (Throwable t) {
            MailStore.log(ctx, "ring failed: " + t);
        }
    }
}
