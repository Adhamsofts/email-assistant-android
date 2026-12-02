package com.adham.mailassistant;

import android.content.Context;
import android.content.pm.PackageManager;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class Diag {
    public static class Line {
        public String step; public boolean ok; public String detail;
        Line(String s, boolean o, String d) { step = s; ok = o; detail = d; }
    }

    public static List<Line> run(Context ctx, String user, String pass) {
        List<Line> out = new ArrayList<Line>();

        // 1. INTERNET permission
        int perm = ctx.getPackageManager().checkPermission("android.permission.INTERNET", ctx.getPackageName());
        out.add(new Line("Internet permission", perm == PackageManager.PERMISSION_GRANTED, perm == PackageManager.PERMISSION_GRANTED ? "present" : "missing!"));

        // 2. DNS
        String ip = "";
        try {
            InetAddress[] addrs = InetAddress.getAllByName("mail.google.com");
            ip = addrs[0].getHostAddress();
            out.add(new Line("DNS", true, ip + " (+" + (addrs.length - 1) + ")"));
        } catch (Exception e) {
            out.add(new Line("DNS", false, err(e)));
            out.add(new Line("TCP 443 connection", false, "skipped"));
            out.add(new Line("TLS", false, "skipped"));
            out.add(new Line("HTTPS", false, "skipped"));
            return out;
        }

        // 3. TCP 443
        Socket tcp = new Socket();
        try {
            tcp.connect(new InetSocketAddress("mail.google.com", 443), 15000);
            out.add(new Line("TCP 443 connection", true, ip + ":443"));
        } catch (Exception e) {
            out.add(new Line("TCP 443 connection", false, err(e)));
            out.add(new Line("TLS", false, "skipped"));
            out.add(new Line("HTTPS", false, "skipped"));
            try { tcp.close(); } catch (Exception ignored) {}
            return out;
        }

        // 4. TLS
        try {
            SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket s = (SSLSocket) f.createSocket(tcp, "mail.google.com", 443, true);
            s.setSoTimeout(20000);
            s.startHandshake();
            out.add(new Line("TLS", true, s.getSession().getProtocol()));
            s.close();
        } catch (Exception e) {
            out.add(new Line("TLS", false, err(e)));
            out.add(new Line("HTTPS", false, "skipped"));
            try { tcp.close(); } catch (Exception ignored) {}
            return out;
        }

        // 5. HTTPS GET with Basic auth
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://mail.google.com/mail/feed/atom").openConnection();
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            if (user != null && !user.isEmpty())
                c.setRequestProperty("Authorization", "Basic " + MimeCodec.Base64Compat.encode((user + ":" + pass).getBytes("UTF-8")));
            int code = c.getResponseCode();
            String note = code == 200 ? "OK" : code == 401 ? "wrong credentials (401)" : "HTTP " + code;
            out.add(new Line("Gmail HTTPS", code == 200, note));
        } catch (Exception e) {
            out.add(new Line("Gmail HTTPS", false, err(e)));
        } finally { if (c != null) c.disconnect(); }

        // 6. IMAP TCP 993 reachability (info only)
        Socket im = new Socket();
        try {
            im.connect(new InetSocketAddress("imap.gmail.com", 993), 10000);
            out.add(new Line("IMAP 993", true, "reachable"));
            im.close();
        } catch (Exception e) {
            out.add(new Line("IMAP 993", false, err(e)));
        }
        return out;
    }

    public static String format(List<Line> lines) {
        StringBuilder sb = new StringBuilder();
        for (Line l : lines) sb.append(l.ok ? "✅ " : "❌ ").append(l.step).append(": ").append(l.detail).append("\n");
        return sb.toString().trim();
    }

    private static String err(Exception e) {
        String m = e.getMessage();
        return e.getClass().getSimpleName() + (m == null ? "" : ": " + (m.length() > 90 ? m.substring(0, 90) : m));
    }
}
