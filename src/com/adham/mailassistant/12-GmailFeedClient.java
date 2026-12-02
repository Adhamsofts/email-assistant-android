package com.adham.mailassistant;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

// Reads Gmail unread inbox over HTTPS (port 443) using the Atom feed with
// Basic auth (email + app password). No Google Cloud project required.
public class GmailFeedClient {
    private static final String FEED = "https://mail.google.com/mail/feed/atom";

    public static class AuthException extends Exception { AuthException(String m) { super(m); } }

    public void verify(String user, String pass) throws Exception {
        httpGet(user, pass);
    }

    public List<MailMessage> fetchUnread(String user, String pass, int limit) throws Exception {
        String xml = httpGet(user, pass);
        List<MailMessage> out = new ArrayList<MailMessage>();
        String[] entries = xml.split("<entry>");
        for (int i = 1; i < entries.length && out.size() < limit; i++) {
            String e = entries[i];
            MailMessage m = new MailMessage();
            m.subject = unescape(field(e, "title"));
            m.fromName = unescape(field(e, "name"));
            m.fromAddr = unescape(field(e, "email"));
            m.snippet = MimeCodec.snippet(unescape(field(e, "summary")), 220);
            m.date = unescape(field(e, "issued"));
            String id = unescape(field(e, "id"));
            m.uid = id.isEmpty() ? (m.fromAddr + "|" + m.subject) : id;
            m.messageId = "";
            if (m.fromAddr.isEmpty() && m.subject.isEmpty()) continue;
            out.add(m);
        }
        return out;
    }

    private String httpGet(String user, String pass) throws Exception {
        HttpURLConnection c = null;
        try {
            URL url = new URL(FEED);
            c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(25000);
            c.setReadTimeout(60000);
            c.setRequestProperty("Authorization", "Basic " +
                MimeCodec.Base64Compat.encode((user + ":" + pass).getBytes("UTF-8")));
            c.setRequestProperty("User-Agent", "EmailAssistant/1.0");
            int code = c.getResponseCode();
            if (code == 401 || code == 403) throw new AuthException("AUTHENTICATIONFAILED");
            if (code != 200) throw new Exception("HTTP " + code);
            InputStream in = c.getInputStream();
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] tmp = new byte[8192];
            int r;
            while ((r = in.read(tmp)) != -1) buf.write(tmp, 0, r);
            return new String(buf.toByteArray(), "UTF-8");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String field(String block, String tag) {
        Matcher m = Pattern.compile("<" + tag + "[^>]*>(.*?)</" + tag + ">", Pattern.DOTALL).matcher(block);
        return m.find() ? m.group(1).trim() : "";
    }

    private static String unescape(String s) {
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&");
    }
}
