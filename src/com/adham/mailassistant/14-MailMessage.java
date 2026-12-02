package com.adham.mailassistant;

public class MailMessage {
    public String uid = "";
    public String fromName = "";
    public String fromAddr = "";
    public String subject = "";
    public String date = "";
    public String messageId = "";
    public String snippet = "";

    public String serialize() {
        return esc(uid) + "\u0001" + esc(fromName) + "\u0001" + esc(fromAddr) + "\u0001"
             + esc(subject) + "\u0001" + esc(date) + "\u0001" + esc(messageId) + "\u0001" + esc(snippet);
    }
    public static MailMessage parse(String s) {
        String[] p = s.split("\u0001", -1);
        MailMessage m = new MailMessage();
        if (p.length >= 7) {
            m.uid = unesc(p[0]); m.fromName = unesc(p[1]); m.fromAddr = unesc(p[2]);
            m.subject = unesc(p[3]); m.date = unesc(p[4]); m.messageId = unesc(p[5]); m.snippet = unesc(p[6]);
        }
        return m;
    }
    private static String esc(String s) { return s == null ? "" : s.replace("\\", "\\\\").replace("\u0001", "\\u1").replace("\n", " "); }
    private static String unesc(String s) { return s.replace("\\u1", "\u0001").replace("\\\\", "\\"); }
}
