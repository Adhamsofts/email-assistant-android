package com.adham.mailassistant;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private int fixedChildren = 0;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLogger.install(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        routeStart();
    }

    private LinearLayout page() {
        ScrollView sv = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 60, 48, 48);
        root.setBackgroundColor(Color.rgb(13, 27, 62));
        sv.addView(root);
        setContentView(sv);
        return root;
    }

    private TextView label(String text, float size, int color, int style) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT, style);
        t.setGravity(Gravity.RIGHT);
        t.setPadding(0, 12, 0, 12);
        return t;
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(18);
        b.setAllCaps(false);
        b.setPadding(16, 8, 16, 8);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 16, 0, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private void showSetup() {
        LinearLayout p = page();
        p.addView(label("Voice Mail Assistant", 26, Color.WHITE, Typeface.BOLD));
        p.addView(label("Connect your Gmail once. You need an App Password from your Google account: go to myaccount.google.com/apppasswords and create one (2-Step Verification must be on).", 16, Color.rgb(200, 210, 230), Typeface.NORMAL));

        final EditText email = new EditText(this);
        email.setHint("Gmail address");
        email.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        email.setTextColor(Color.WHITE);
        email.setHintTextColor(Color.GRAY);
        email.setGravity(Gravity.LEFT);
        p.addView(email);

        final EditText pass = new EditText(this);
        pass.setHint("App Password (16 characters)");
        pass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        pass.setTextColor(Color.WHITE);
        pass.setHintTextColor(Color.GRAY);
        pass.setGravity(Gravity.LEFT);
        p.addView(pass);

        final TextView err = label("", 15, Color.rgb(255, 120, 120), Typeface.NORMAL);
        p.addView(err);

        final TextView diag = label("", 12, Color.rgb(150, 170, 200), Typeface.MONOSPACE.getStyle() == 0 ? Typeface.NORMAL : Typeface.NORMAL);
        diag.setTypeface(Typeface.MONOSPACE);
        diag.setGravity(Gravity.LEFT);
        p.addView(diag);

        Button save = button("Save & connect");
        save.setOnClickListener(v -> {
            String e = email.getText().toString().trim();
            String pw = pass.getText().toString().replace(" ", "");
            if (!e.contains("@") || pw.length() < 8) { err.setText("Check the email and password"); return; }
            err.setText("Testing connection...");
            diag.setText("");
            save.setEnabled(false);
            new Thread(() -> {
                StringBuilder trace = new StringBuilder();
                String fail = null;
                try {
                    new GmailFeedClient().verify(e, pw);
                    trace.append("HTTPS: OK\n");
                } catch (GmailFeedClient.AuthException ae) {
                    fail = "Wrong email or App Password (Gmail rejected them). Copy the 16 characters again carefully.";
                    trace.append("HTTPS: 401 AUTH\n");
                } catch (Exception feedEx) {
                    trace.append("HTTPS: ").append(feedEx.getClass().getSimpleName()).append(": ").append(String.valueOf(feedEx.getMessage())).append("\n");
                    try {
                        new ImapClient().verify(e, pw);
                        trace.append("IMAP: OK\n");
                    } catch (Exception imapEx) {
                        trace.append("IMAP: ").append(imapEx.getClass().getSimpleName()).append(": ").append(String.valueOf(imapEx.getMessage()));
                        String im = String.valueOf(imapEx.getMessage()).toLowerCase();
                        if (im.contains("authenticationfailed") || im.contains("login failed"))
                            fail = "Wrong email or App Password (Gmail rejected them). Copy the 16 characters again carefully.";
                        else
                            fail = friendlyError(feedEx);
                    }
                }
                final String f = fail;
                final String tr = trace.toString();
                handler.post(() -> {
                    save.setEnabled(true);
                    if (f == null) { MailStore.saveCreds(this, e, pw); startPollService(); routeStart(); }
                    else { err.setText(f); diag.setText(tr); }
                });
            }).start();
        });
        p.addView(save);

        Button diagBtn = button("🩺 Network check");
        diagBtn.setOnClickListener(v -> {
            diag.setText("Checking...");
            runDiag(email.getText().toString().trim(), pass.getText().toString().replace(" ", ""), diag);
        });
        p.addView(diagBtn);
    }

    private void runDiag(final String e, final String pw, final TextView diag) {
        new Thread(() -> {
            final String result = Diag.format(Diag.run(this, e, pw));
            handler.post(() -> diag.setText(result));
        }).start();
    }

    private void showCrashBanner(LinearLayout p) {
        String crash = CrashLogger.read(this);
        if (crash != null) {
            p.addView(label("⚠ The app stopped last time — send a screenshot of this message:\n" + crash, 11, Color.rgb(255, 130, 130), Typeface.NORMAL));
            CrashLogger.clear(this);
        }
        String svcErr = MailStore.lastError(this);
        if (!svcErr.isEmpty())
            p.addView(label("ℹ " + svcErr, 11, Color.rgb(255, 200, 120), Typeface.NORMAL));
    }

    private void showInbox() {
        LinearLayout p = page();
        p.addView(label("Important emails", 26, Color.WHITE, Typeface.BOLD));
        showCrashBanner(p);
        status = label("...", 15, Color.rgb(180, 195, 220), Typeface.NORMAL);
        p.addView(status);

        p.addView(label("To ring by itself while the app is closed: enable Autostart for the app in Xiaomi settings, and exempt it from battery saving with the button below.", 14, Color.rgb(200, 210, 230), Typeface.NORMAL));

        Button call = button("📞 Call me now");
        call.setOnClickListener(v -> CallActivity.start(this));
        p.addView(call);

        Button refresh = button("🔄 Refresh");
        refresh.setOnClickListener(v -> refresh());
        p.addView(refresh);

        Button batt = button("🔋 Auto-ring permissions");
        batt.setOnClickListener(v -> showPermissions());
        p.addView(batt);

        Button cmdsBtn = button("🎙 Voice commands");
        cmdsBtn.setOnClickListener(v -> showCommands());
        p.addView(cmdsBtn);

        Button logBtn = button("📋 Service log");
        logBtn.setOnClickListener(v -> showLog());
        p.addView(logBtn);

        Button testRing = button("🔔 Test ring");
        testRing.setOnClickListener(v -> MailPoller.ringNow(this, 3));
        p.addView(testRing);

        Button change = button("Change account");
        change.setOnClickListener(v -> { stopService(new Intent(this, PollService.class)); MailStore.clearCreds(this); showSetup(); });
        p.addView(change);

        AlarmScheduler.scheduleNext(this);
        fixedChildren = root.getChildCount();
        renderList(MailStore.loadCache(this));
    }

    private void renderList(List<MailMessage> list) {
        // remove old cards, keep the fixed header/buttons
        while (root.getChildCount() > fixedChildren) root.removeViewAt(fixedChildren);
        if (list.isEmpty()) {
            root.addView(label("No important unread emails right now.", 16, Color.rgb(200, 210, 230), Typeface.NORMAL));
            return;
        }
        for (MailMessage m : list) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(24, 16, 24, 16);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(0, 16, 0, 0);
            card.setLayoutParams(lp);
            card.setBackgroundColor(Color.rgb(24, 42, 84));
            card.addView(label(m.fromName, 18, Color.WHITE, Typeface.BOLD));
            card.addView(label(m.subject.isEmpty() ? "(no subject)" : m.subject, 16, Color.rgb(255, 220, 120), Typeface.NORMAL));
            if (!m.snippet.isEmpty()) card.addView(label(m.snippet, 14, Color.rgb(180, 195, 220), Typeface.NORMAL));
            root.addView(card);
        }
    }

    private void showCommands() {
        LinearLayout p = page();
        p.addView(label("Voice commands", 26, Color.WHITE, Typeface.BOLD));
        p.addView(label("Say one command clearly, in English:", 14, Color.rgb(200, 210, 230), Typeface.NORMAL));
        p.addView(label("next - read the next email" + "\n\n" + "reply - start a voice reply, then just talk" + "\n\n" + "send - send your reply (you can also end your reply sentence with \"send\" and it sends itself)" + "\n\n" + "cancel - don't send, the draft stays" + "\n\n" + "repeat - read the current email again" + "\n\n" + "end - hang up", 15, Color.rgb(220, 230, 250), Typeface.NORMAL));
        p.addView(label("Anything else is ignored. While replying, everything else you say is written as your draft.", 13, Color.rgb(160, 175, 210), Typeface.NORMAL));
        Button back = button("Back");
        back.setOnClickListener(v -> routeStart());
        p.addView(back);
    }

    private void showLog() {
        LinearLayout p = page();
        p.addView(label("Service log", 26, Color.WHITE, Typeface.BOLD));
        String err = MailStore.lastError(this);
        p.addView(label("Status: " + (err.isEmpty() ? "no activity yet" : err), 14, Color.rgb(140, 220, 160), Typeface.NORMAL));
        String log = MailStore.readLog(this);
        p.addView(label(log.isEmpty() ? "No events logged yet." : log, 12, Color.rgb(200, 210, 230), Typeface.NORMAL));
        Button back = button("Back");
        back.setOnClickListener(v -> routeStart());
        p.addView(back);
    }

    private void refresh() {
        status.setText("Fetching emails...");
        final String email = MailStore.getEmail(this), pass = MailStore.getPass(this);
        new Thread(() -> {
            String fail = null;
            List<MailMessage> list = new ArrayList<MailMessage>();
            try {
                for (MailMessage m : new GmailFeedClient().fetchUnread(email, pass, 8))
                    if (isImportant(m, email)) list.add(m);
            } catch (GmailFeedClient.AuthException ae) {
                fail = "Login no longer works, change account and sign in again";
            } catch (Exception feedEx) {
                try {
                    for (MailMessage m : new ImapClient().fetchUnseen(email, pass, 8))
                        if (isImportant(m, email)) list.add(m);
                } catch (Exception imapEx) { fail = friendlyError(feedEx); }
            }
            final String f = fail;
            final List<MailMessage> finalList = list;
            handler.post(() -> {
                if (f != null) { status.setText(f); return; }
                MailStore.current = finalList;
                MailStore.saveCache(this, finalList);
                renderList(finalList);
                String last = MailStore.lastSeenUid(this);
                String newest = finalList.isEmpty() ? last : finalList.get(0).uid;
                boolean hasNew = !finalList.isEmpty() && !newest.equals(last) && !last.isEmpty();
                status.setText("You have " + finalList.size() + " important unread emails. Last update: " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT, java.util.Locale.US).format(new java.util.Date()));
                if (hasNew) CallActivity.start(this);
                if (!finalList.isEmpty()) MailStore.setLastSeenUid(this, newest);
            });
        }).start();
    }

    static String friendlyError(Exception ex) {
        String m = String.valueOf(ex.getMessage()).toLowerCase();
        if (m.contains("authenticationfailed") || m.contains("login failed") || m.contains("invalid credentials"))
            return "Wrong email or App Password. Make sure the App Password is copied correctly (16 characters, no spaces) and belongs to the same email.";
        if (ex instanceof java.net.SocketTimeoutException || m.contains("timed out"))
            return "Network is slow or unstable. Try again, and switch to Wi-Fi if mobile data is weak.";
        if (ex instanceof java.net.UnknownHostException || m.contains("unable to resolve") || m.contains("no address"))
            return "No internet. Turn on connectivity and try again.";
        if (ex instanceof java.net.ConnectException || m.contains("failed to connect") || m.contains("unreachable"))
            return "Cannot reach Gmail. The network may be blocking it, try another network.";
        if (m.contains("handshake") || m.contains("certificate") || m.contains("ssl"))
            return "Secure connection (SSL) problem. Try another network or toggle your VPN.";
        return "Connection failed: " + ex.getMessage();
    }

    static boolean isImportant(MailMessage m) { return true; } // legacy, unused

    static boolean isImportant(MailMessage m, String accountEmail) {
        // never treat the user's own sent mail as a new incoming message
        if (!accountEmail.isEmpty() && m.fromAddr.equalsIgnoreCase(accountEmail.trim())) return false;
        if (m.fromName.trim().equalsIgnoreCase("me")) return false;
        String f = (m.fromAddr + " " + m.fromName).toLowerCase();
        String s = (m.subject + " " + m.snippet).toLowerCase();
        if (f.matches(".*(no-?reply|donotreply|newsletter|mailer-daemon|notifications?@|promo|marketing|ads?@).*")) return false;
        if (s.contains("unsubscribe")) return false;
        return true;
    }

    private void routeStart() {
        if (!MailStore.hasCreds(this)) showSetup();
        else if (!permsDone()) showPermissions();
        else showInbox();
    }

    private boolean notifGranted() { return checkSelfPermission("android.permission.POST_NOTIFICATIONS") == 0; }
    private boolean fullScreenGranted() {
        if (android.os.Build.VERSION.SDK_INT < 34) return true;
        android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        return nm.canUseFullScreenIntent();
    }
    private boolean batteryGranted() {
        android.os.PowerManager pm = (android.os.PowerManager) getSystemService(POWER_SERVICE);
        return pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private boolean alarmGranted() {
        if (android.os.Build.VERSION.SDK_INT < 31) return true;
        android.app.AlarmManager am = (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }
    private boolean permsDone() {
        return notifGranted() && fullScreenGranted() && batteryGranted()
            && getSharedPreferences("mail_assistant", 0).getBoolean("autostart_confirmed", false);
    }

    private LinearLayout permRow(String title, boolean granted, Runnable action, String btnText) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(android.view.Gravity.CENTER_VERTICAL);
        TextView t = label((granted ? "✅ " : "⬜ ") + title, 16, Color.WHITE, Typeface.NORMAL);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(t);
        if (!granted) {
            Button b = new Button(this);
            b.setText(btnText); b.setAllCaps(false);
            b.setOnClickListener(v -> action.run());
            row.addView(b);
        }
        return row;
    }

    private void showPermissions() {
        LinearLayout p = page();
        p.addView(label("One last step: permissions", 26, Color.WHITE, Typeface.BOLD));
        p.addView(label("For the app to ring you by itself while closed, it needs these permissions. Tap each one and grant it.", 15, Color.rgb(200, 210, 230), Typeface.NORMAL));

        p.addView(permRow("Notifications (so it can ring)", notifGranted(),
            () -> requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 3), "Allow"));

        p.addView(permRow("Show over the screen like a call", fullScreenGranted(), () -> {
            try {
                startActivity(new Intent("android.settings.MANAGE_APP_USE_FULL_SCREEN_INTENT",
                    android.net.Uri.parse("package:" + getPackageName())));
            } catch (Exception e) { openAppDetails(); }
        }, "Open"));

        p.addView(permRow("Battery saver exemption", batteryGranted(), () -> {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:" + getPackageName())));
            } catch (Exception e) { openAppDetails(); }
        }, "Open"));

        p.addView(permRow("Exact alarms (so it rings on time)", alarmGranted(), () -> {
            try {
                startActivity(new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    android.net.Uri.parse("package:" + getPackageName())));
            } catch (Exception e) { openAppDetails(); }
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(this::showPermissions, 1500);
        }, "Open"));

        p.addView(permRow("Xiaomi Autostart", getSharedPreferences("mail_assistant", 0).getBoolean("autostart_confirmed", false), () -> {
            openMiuiAutostart();
            new android.app.AlertDialog.Builder(this)
                .setMessage("In the screen that opens: enable Autostart for Mail Assistant, then come back and confirm.")
                .setPositiveButton("Done, I enabled it", (d, w) -> {
                    getSharedPreferences("mail_assistant", 0).edit().putBoolean("autostart_confirmed", true).apply();
                    showPermissions();
                })
                .setNegativeButton("Not yet", null)
                .show();
        }, "Open & enable"));

        Button done = button("Continue to app ✓");
        done.setOnClickListener(v -> {
            if (!notifGranted() || !fullScreenGranted() || !batteryGranted()) {
                android.widget.Toast.makeText(this, "Some permissions above are still missing", android.widget.Toast.LENGTH_LONG).show();
            }
            routeStart();
        });
        p.addView(done);
    }

    private void openAppDetails() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) {}
    }

    private void openMiuiAutostart() {
        String[][] tries = {
            {"com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"},
            {"com.miui.securitycenter", "com.miui.powercenter.PowerSettings"},
        };
        for (String[] c : tries) {
            try {
                Intent i = new Intent();
                i.setComponent(new android.content.ComponentName(c[0], c[1]));
                startActivity(i);
                return;
            } catch (Exception ignored) {}
        }
        openAppDetails();
    }

    private void openBatterySettings() { showPermissions(); }

    private void startPollService() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(new Intent(this, PollService.class));
            else startService(new Intent(this, PollService.class));
        } catch (Throwable t) { MailStore.saveError(this, "start service: " + t); }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (MailStore.hasCreds(this)) startPollService();
        if (MailStore.hasCreds(this) && !permsDone()) showPermissions();
        else if (MailStore.hasCreds(this) && root != null) refresh();
    }
}
