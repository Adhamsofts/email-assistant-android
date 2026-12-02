package com.adham.mailassistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

public class MailStore {
    private static final String PREF = "mail_assistant";
    public static List<MailMessage> current = new ArrayList<MailMessage>();

    public static boolean hasCreds(Context c) {
        return !getEmail(c).isEmpty() && !getPass(c).isEmpty();
    }
    public static String getEmail(Context c) { return prefs(c).getString("email", ""); }
    public static String getPass(Context c) { return prefs(c).getString("pass", ""); }
    public static void saveCreds(Context c, String email, String pass) {
        prefs(c).edit().putString("email", email.trim()).putString("pass", pass.trim()).apply();
    }
    public static void clearCreds(Context c) { prefs(c).edit().remove("email").remove("pass").apply(); }

    public static String lastSeenUid(Context c) { return prefs(c).getString("lastUid", ""); }
    public static void setLastSeenUid(Context c, String uid) { prefs(c).edit().putString("lastUid", uid).apply(); }

    public static void saveCache(Context c, List<MailMessage> list) {
        StringBuilder sb = new StringBuilder();
        for (MailMessage m : list) { if (sb.length() > 0) sb.append("\u0002"); sb.append(m.serialize()); }
        prefs(c).edit().putString("cache", sb.toString()).apply();
    }
    public static List<MailMessage> loadCache(Context c) {
        List<MailMessage> out = new ArrayList<MailMessage>();
        String s = prefs(c).getString("cache", "");
        if (!s.isEmpty()) for (String row : s.split("\u0002")) out.add(MailMessage.parse(row));
        return out;
    }
    public static void saveError(Context c, String err) {
        prefs(c).edit().putString("lastError", new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date()) + " " + err).apply();
    }
    public static String lastError(Context c) { return prefs(c).getString("lastError", ""); }

    public static void log(Context c, String msg) {
        String ts = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(new java.util.Date());
        String cur = prefs(c).getString("log", "");
        String[] lines = cur.isEmpty() ? new String[0] : cur.split("\\u0003");
        StringBuilder sb = new StringBuilder(ts + "  " + msg);
        int keep = Math.min(lines.length, 39);
        for (int i = 0; i < keep; i++) sb.append("\\u0003").append(lines[i]);
        prefs(c).edit().putString("log", sb.toString()).apply();
    }
    public static String readLog(Context c) { return prefs(c).getString("log", "").replace("\\u0003", "\n"); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, Context.MODE_PRIVATE); }
}
