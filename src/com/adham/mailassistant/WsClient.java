package com.adham.mailassistant;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class WsClient {
    private SSLSocket sock;
    private InputStream in;
    private OutputStream out;
    private final SecureRandom rnd = new SecureRandom();

    public void connect(String host, int port, String path, Map<String, String> headers, int timeoutMs) throws Exception {
        Socket plain = new Socket();
        plain.setSoTimeout(timeoutMs);
        plain.setTcpNoDelay(true);
        plain.connect(new InetSocketAddress(host, port), timeoutMs);
        sock = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
        sock.setSoTimeout(timeoutMs);
        sock.startHandshake();
        in = sock.getInputStream();
        out = sock.getOutputStream();

        byte[] keyBytes = new byte[16];
        rnd.nextBytes(keyBytes);
        String key = MimeCodec.Base64Compat.encode(keyBytes);

        StringBuilder req = new StringBuilder();
        req.append("GET ").append(path).append(" HTTP/1.1\r\n");
        req.append("Host: ").append(host).append("\r\n");
        req.append("Upgrade: websocket\r\nConnection: Upgrade\r\n");
        req.append("Sec-WebSocket-Key: ").append(key).append("\r\n");
        req.append("Sec-WebSocket-Version: 13\r\n");
        if (headers != null) for (Map.Entry<String, String> h : headers.entrySet())
            req.append(h.getKey()).append(": ").append(h.getValue()).append("\r\n");
        req.append("\r\n");
        out.write(req.toString().getBytes("ISO-8859-1"));
        out.flush();

        String status = readHttpLine();
        if (!status.contains(" 101")) throw new Exception("WS handshake failed: " + status);
        String line;
        while (!(line = readHttpLine()).isEmpty()) { /* skip headers */ }
    }

    private String readHttpLine() throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int c, prev = -1;
        while ((c = in.read()) != -1) {
            if (prev == '\r' && c == '\n') {
                byte[] raw = b.toByteArray();
                return new String(raw, 0, raw.length - 1, "ISO-8859-1");
            }
            b.write(c); prev = c;
        }
        throw new Exception("connection closed during handshake");
    }

    public void sendText(String text) throws Exception {
        byte[] payload = text.getBytes("UTF-8");
        sendFrame(0x1, payload);
    }

    private void sendFrame(int opcode, byte[] payload) throws Exception {
        ByteArrayOutputStream f = new ByteArrayOutputStream();
        f.write(0x80 | opcode);
        int len = payload.length;
        if (len < 126) f.write(0x80 | len);
        else if (len < 65536) { f.write(0x80 | 126); f.write((len >> 8) & 0xFF); f.write(len & 0xFF); }
        else { f.write(0x80 | 127); for (int i = 7; i >= 0; i--) f.write((int) ((len >> (8 * i)) & 0xFF)); }
        byte[] mask = new byte[4];
        rnd.nextBytes(mask);
        f.write(mask);
        for (int i = 0; i < len; i++) f.write(payload[i] ^ mask[i % 4]);
        out.write(f.toByteArray());
        out.flush();
    }

    public static class Frame {
        public int opcode; // 1=text, 2=binary, 8=close, 9=ping
        public byte[] data;
    }

    public Frame readFrame() throws Exception {
        ByteArrayOutputStream acc = new ByteArrayOutputStream();
        int firstOpcode = -1;
        while (true) {
            int b0 = in.read();
            if (b0 == -1) throw new Exception("connection closed");
            int b1 = in.read();
            boolean fin = (b0 & 0x80) != 0;
            int opcode = b0 & 0x0F;
            boolean masked = (b1 & 0x80) != 0;
            long len = b1 & 0x7F;
            if (len == 126) len = (in.read() << 8) | in.read();
            else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | in.read(); }
            byte[] mask = null;
            if (masked) { mask = new byte[4]; readFully(mask); }
            byte[] payload = new byte[(int) len];
            readFully(payload);
            if (masked) for (int i = 0; i < payload.length; i++) payload[i] ^= mask[i % 4];

            if (opcode == 9) { sendFrame(0xA, payload); continue; } // ping -> pong
            if (opcode == 8) { Frame fr = new Frame(); fr.opcode = 8; fr.data = payload; return fr; }
            if (opcode != 0) firstOpcode = opcode;
            acc.write(payload);
            if (fin) {
                Frame fr = new Frame();
                fr.opcode = firstOpcode;
                fr.data = acc.toByteArray();
                return fr;
            }
        }
    }

    private void readFully(byte[] b) throws Exception {
        int off = 0;
        while (off < b.length) {
            int r = in.read(b, off, b.length - off);
            if (r == -1) throw new Exception("connection closed");
            off += r;
        }
    }

    public void close() { try { sock.close(); } catch (Exception ignored) {} }

    public static Map<String, String> headers(String... kv) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }
}
