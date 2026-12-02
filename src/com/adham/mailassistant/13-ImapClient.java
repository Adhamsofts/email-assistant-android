package com.adham.mailassistant;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.net.InetSocketAddress;
import java.net.Socket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class ImapClient {
    private SSLSocket sock;
    private InputStream in;
    private OutputStream out;
    private int tagNum = 0;

    private static class Reply {
        String text = "";
        List<byte[]> literals = new ArrayList<byte[]>();
        boolean ok;
    }

    public List<MailMessage> fetchUnseen(String user, String pass, int limit) throws Exception {
        List<MailMessage> result = new ArrayList<MailMessage>();
        connect();
        try {
            login(user, pass);
            command("SELECT INBOX");
            Reply search = command("UID SEARCH UNSEEN");
            List<String> uids = parseUids(search.text);
            int from = Math.max(0, uids.size() - limit);
            for (int i = uids.size() - 1; i >= from; i--) {
                String uid = uids.get(i);
                try {
                    MailMessage m = fetchOne(uid);
                    if (m != null) result.add(m);
                } catch (Exception ignored) {}
            }
            command("LOGOUT");
        } finally {
            closeQuietly();
        }
        return result;
    }

    private static final int CONNECT_TIMEOUT = 25000;
    private static final int READ_TIMEOUT = 60000;

    private void connect() throws Exception {
        Exception first = null;
        try {
            connectSsl("imap.gmail.com", 993);
            return;
        } catch (Exception e) { first = e; }
        try {
            connectStartTls("imap.gmail.com", 143);
            return;
        } catch (Exception e) { first = e; }
        throw first;
    }

    private void tune(Socket s) throws Exception {
        s.setSoTimeout(READ_TIMEOUT);
        s.setKeepAlive(true);
        s.setTcpNoDelay(true);
    }

    private void connectSsl(String host, int port) throws Exception {
        SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        Socket plain = new Socket();
        tune(plain);
        plain.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT);
        sock = (SSLSocket) f.createSocket(plain, host, port, true);
        tune(sock);
        sock.startHandshake();
        in = sock.getInputStream();
        out = sock.getOutputStream();
        readReply(); // greeting
    }

    private void connectStartTls(String host, int port) throws Exception {
        Socket plain = new Socket();
        tune(plain);
        plain.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT);
        in = plain.getInputStream();
        out = plain.getOutputStream();
        readReply(); // greeting
        Reply r = command("STARTTLS");
        if (!r.ok) throw new Exception("STARTTLS refused");
        SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        sock = (SSLSocket) f.createSocket(plain, host, port, true);
        tune(sock);
        sock.startHandshake();
        in = sock.getInputStream();
        out = sock.getOutputStream();
    }

    public void verify(String user, String pass) throws Exception {
        connect();
        try {
            login(user, pass);
            command("LOGOUT");
        } finally {
            closeQuietly();
        }
    }

    private void login(String user, String pass) throws Exception {
        Reply r = command("LOGIN \"" + user + "\" \"" + pass.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
        if (!r.ok) throw new Exception("IMAP login failed: " + tail(r.text));
    }

    private MailMessage fetchOne(String uid) throws Exception {
        Reply h = command("UID FETCH " + uid + " (BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE MESSAGE-ID CONTENT-TYPE CONTENT-TRANSFER-ENCODING)])");
        if (h.literals.isEmpty()) return null;
        String headers = new String(h.literals.get(0), "UTF-8");
        String cte = MimeCodec.headerField(headers, "Content-Transfer-Encoding");
        try {
            Reply pm = command("UID FETCH " + uid + " (BODY.PEEK[1.MIME])");
            if (!pm.literals.isEmpty()) {
                String partCte = MimeCodec.headerField(new String(pm.literals.get(0), "UTF-8"), "Content-Transfer-Encoding");
                if (!partCte.isEmpty()) cte = partCte;
            }
        } catch (Exception ignored) {}

        Reply b = command("UID FETCH " + uid + " (BODY.PEEK[1]<0.900>)");
        String snippet = "";
        if (!b.literals.isEmpty()) {
            snippet = MimeCodec.snippet(MimeCodec.decodeBody(b.literals.get(0), cte), 220);
        }
        if (snippet.isEmpty()) {
            Reply t = command("UID FETCH " + uid + " (BODY.PEEK[TEXT]<0.900>)");
            if (!t.literals.isEmpty()) snippet = MimeCodec.snippet(MimeCodec.decodeBody(t.literals.get(0), cte), 220);
        }

        MailMessage m = new MailMessage();
        m.uid = uid;
        String fromRaw = MimeCodec.headerField(headers, "From");
        m.fromName = MimeCodec.nameOf(fromRaw);
        m.fromAddr = MimeCodec.addressOf(fromRaw);
        m.subject = MimeCodec.headerField(headers, "Subject");
        m.date = MimeCodec.headerField(headers, "Date");
        m.messageId = MimeCodec.headerField(headers, "Message-ID");
        m.snippet = snippet;
        return m;
    }

    private List<String> parseUids(String text) {
        List<String> uids = new ArrayList<String>();
        Matcher m = Pattern.compile("(?m)^\\* SEARCH(.*)$").matcher(text);
        if (m.find()) for (String s : m.group(1).trim().split("\\s+")) if (s.matches("\\d+")) uids.add(s);
        return uids;
    }

    private Reply command(String cmd) throws Exception {
        String tag = "A" + (++tagNum);
        out.write((tag + " " + cmd + "\r\n").getBytes("UTF-8"));
        out.flush();
        return readReply(tag);
    }

    private Reply readReply() throws Exception { return readReply(null); }

    private Reply readReply(String doneTag) throws Exception {
        Reply r = new Reply();
        StringBuilder sb = new StringBuilder();
        byte[] line;
        while ((line = readLine()) != null) {
            String s = new String(line, "UTF-8");
            sb.append(s).append("\n");
            int litLen = literalLength(s);
            if (litLen >= 0) {
                byte[] lit = readFully(litLen);
                r.literals.add(lit);
                sb.append(new String(lit, "ISO-8859-1")).append("\n");
                continue;
            }
            if (doneTag != null && s.startsWith(doneTag + " ")) {
                r.ok = s.length() > doneTag.length() + 2 && s.substring(doneTag.length() + 1).trim().startsWith("OK");
                r.text = sb.toString();
                return r;
            }
        }
        r.text = sb.toString();
        r.ok = doneTag == null;
        return r;
    }

    private int literalLength(String line) {
        int end = line.lastIndexOf('}');
        int start = line.lastIndexOf('{');
        if (start < 0 || end != line.length() - 1) return -1;
        try { return Integer.parseInt(line.substring(start + 1, end)); } catch (Exception e) { return -1; }
    }

    private byte[] readLine() throws Exception {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int prev = -1, c;
        while ((c = in.read()) != -1) {
            if (prev == '\r' && c == '\n') {
                byte[] b = buf.toByteArray();
                byte[] trimmed = new byte[b.length - 1];
                System.arraycopy(b, 0, trimmed, 0, trimmed.length);
                return trimmed;
            }
            buf.write(c);
            prev = c;
        }
        return null;
    }

    private byte[] readFully(int n) throws Exception {
        byte[] b = new byte[n];
        int off = 0;
        while (off < n) {
            int r = in.read(b, off, n - off);
            if (r == -1) throw new Exception("connection closed");
            off += r;
        }
        return b;
    }

    private String tail(String text) {
        String[] lines = text.split("\n");
        return lines.length == 0 ? "" : lines[lines.length - 1].trim();
    }

    private void closeQuietly() { try { sock.close(); } catch (Exception ignored) {} }
}
