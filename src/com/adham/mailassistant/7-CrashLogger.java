package com.adham.mailassistant;

import android.content.Context;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CrashLogger {
    private static boolean installed = false;

    public static void install(final Context ctx) {
        if (installed) return;
        installed = true;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                FileWriter w = new FileWriter(new File(ctx.getFilesDir(), "crash.txt"));
                w.write(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "\n" + sw.toString());
                w.close();
            } catch (Exception ignored) {}
            if (prev != null) prev.uncaughtException(t, e); else System.exit(1);
        });
    }

    public static String read(Context ctx) {
        try {
            File f = new File(ctx.getFilesDir(), "crash.txt");
            if (!f.exists()) return null;
            byte[] b = new byte[(int) Math.min(f.length(), 20000)];
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            int n = in.read(b); in.close();
            return new String(b, 0, n, "UTF-8");
        } catch (Exception e) { return null; }
    }

    public static void clear(Context ctx) {
        try { new File(ctx.getFilesDir(), "crash.txt").delete(); } catch (Exception ignored) {}
    }
}
