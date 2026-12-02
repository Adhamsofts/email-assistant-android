package com.adham.mailassistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        try {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction()) && MailStore.hasCreds(ctx)) {
                AlarmScheduler.scheduleNext(ctx);
                ctx.startForegroundService(new Intent(ctx, PollService.class));
            }
        } catch (Throwable t) {
            try { MailStore.saveError(ctx, "boot: " + t); } catch (Throwable ignored) {}
        }
    }
}
