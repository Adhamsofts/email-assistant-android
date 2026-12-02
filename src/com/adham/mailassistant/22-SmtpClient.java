package com.adham.mailassistant;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

public class SmtpClient {
    private SSLSocket sock;
    private BufferedReader in;
    private OutputStream out;

    public void send(String user, String pass, String to, String subject, String bodyText, String inReplyTo) throws Exception {
        SSLSocketFactory f = (SSLSocketFactory) SSLSocketFactory.getDefault();
        java.net.Socket plain = new java.net.Socket();
        plain.setSoTimeout(60000);
        plain.setKeepAlive(true);
        plain.setTcpNoDelay(true);
        plain.connect(new java.net.InetSocketAddress("smtp.gmail.com", 465), 25000);
        sock = (SSLSocket) f.createSocket(plain, "smtp.gmail.com", 465, true);
        sock.setSoTimeout(60000);
        sock.startHandshake();
        in = new BufferedReader(new InputStreamReader(sock.getInputStream(), "UTF-8"));
        out = sock.getOutputStream();
        try {
            expect(read(), "220");
            expect(cmd("EHLO mailassistant.local"), "250");
            expect(cmd("AUTH LOGIN"), "334");
            expect(cmd(MimeCodec.Base64Compat.encode(user.getBytes("UTF-8"))), "334");
            expect(cmd(MimeCodec.Base64Compat.encode(pass.getBytes("UTF-8"))), "235");
            expect(cmd("MAIL FROM:<" + user + ">"), "250");
            expect(cmd("RCPT TO:<" + to + ">"), "250");
            expect(cmd("DATA"), "354");

            String encSubject = "=?UTF-8?B?" + MimeCodec.Base64Compat.encode(subject.getBytes("UTF-8")) + "?=";
            StringBuilder msg = new StringBuilder();
            msg.append("From: ").append(user).append("\r\n");
            msg.append("To: ").append(to).append("\r\n");
            msg.append("Subject: ").append(encSubject).append("\r\n");
            msg.append("MIME-Version: 1.0\r\n");
            msg.append("Content-Type: text/plain; charset=UTF-8\r\n");
            msg.append("Content-Transfer-Encoding: base64\r\n");
            if (inReplyTo != null && !inReplyTo.isEmpty()) {
                msg.append("In-Reply-To: ").append(inReplyTo).append("\r\n");
                msg.append("References: ").append(inReplyTo).append("\r\n");
            }
            msg.append("\r\n");
            msg.append(MimeCodec.Base64Compat.encode(bodyText.getBytes("UTF-8")));
            msg.append("\r\n.\r\n");
            out.write(msg.toString().getBytes("UTF-8"));
            out.flush();
            expect(read(), "250");
            cmd("QUIT");
        } finally {
            try { sock.close(); } catch (Exception ignored) {}
        }
    }

    private String cmd(String s) throws Exception {
        out.write((s + "\r\n").getBytes("UTF-8"));
        out.flush();
        return read();
    }

    private String read() throws Exception {
        StringBuilder sb = new StringBuilder();
        String line;
        while ((line = in.readLine()) != null) {
            sb.append(line).append("\n");
            if (line.length() >= 4 && line.charAt(3) == ' ') break;
        }
        return sb.toString();
    }

    private void expect(String reply, String code) throws Exception {
        if (!reply.startsWith(code)) throw new Exception("SMTP expected " + code + " got: " + reply.trim());
    }
}
