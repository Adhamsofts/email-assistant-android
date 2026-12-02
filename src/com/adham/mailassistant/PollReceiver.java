package com.adham.mailassistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

// Alarm-chain receiver: independent of the foreground service, so polling survives MIUI killing the service.
public class PollReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        CrashLogger.install(ctx);
        AlarmScheduler.scheduleNext(ctx); // chain the next wake first
        if (!MailStore.hasCreds(ctx)) return;
        MailStore.log(ctx, "alarm fired");
        // nudge the foreground service back to life if MIUI killed it
        try { ctx.startForegroundService(new Intent(ctx, PollService.class)); }
        catch (Throwable t) { MailStore.log(ctx, "service nudge: " + t); }
        final PendingResult pr = goAsync();
        new Thread(() -> {
            try { MailPoller.pollOnce(ctx); }
            catch (Throwable t) { MailStore.log(ctx, "receiver poll: " + t); }
            finally { pr.finish(); }
        }).start();
    }
}
