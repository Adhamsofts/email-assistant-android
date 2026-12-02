package com.adham.mailassistant;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MimeCodec {
    private static final Pattern ENCODED_WORD = Pattern.compile("=\\?([^?]+)\\?([BbQq])\\?([^?]*)\\?=");

    public static String decodeWords(String s) {
        if (s == null) return "";
        Matcher m = ENCODED_WORD.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String charset = m.group(1);
            String enc = m.group(2);
            String text = m.group(3);
            String decoded;
            try {
                if (enc.equalsIgnoreCase("B")) {
                    decoded = new String(Base64Compat.decode(text), charset);
                } else {
                    decoded = new String(qpDecode(text.replace('_', ' ').getBytes("ISO-8859-1")), charset);
                }
            } catch (Exception e) { decoded = text; }
            m.appendReplacement(sb, Matcher.quoteReplacement(decoded));
        }
        m.appendTail(sb);
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    public static byte[] qpDecode(byte[] in) {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        for (int i = 0; i < in.length; i++) {
            byte b = in[i];
            if (b == '=' && i + 2 < in.length) {
                if (in[i+1] == '\r' || in[i+1] == '\n') {
                    i += (in[i+1] == '\r' && i + 2 < in.length && in[i+2] == '\n') ? 2 : 1;
                    continue;
                }
                try {
                    int hi = Character.digit((char) in[i+1], 16), lo = Character.digit((char) in[i+2], 16);
                    if (hi >= 0 && lo >= 0) { out.write(hi * 16 + lo); i += 2; continue; }
                } catch (Exception ignored) {}
            }
            out.write(b);
        }
        return out.toByteArray();
    }

    public static String decodeBody(byte[] raw, String cte) {
        try {
            if (cte != null && cte.toLowerCase().contains("base64")) {
                String compact = new String(raw, "ISO-8859-1").replaceAll("\\s+", "");
                return new String(Base64Compat.decode(compact), "UTF-8");
            }
            if (cte != null && cte.toLowerCase().contains("quoted-printable")) {
                return new String(qpDecode(raw), "UTF-8");
            }
        } catch (Exception ignored) {}
        try {
            String asText = new String(raw, "ISO-8859-1").trim();
            if (asText.length() > 20 && asText.matches("[A-Za-z0-9+/=\\s]+")) {
                byte[] bytes = Base64Compat.decode(asText);
                java.nio.charset.CharsetDecoder dec = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
                String decoded = dec.decode(java.nio.ByteBuffer.wrap(bytes)).toString();
                boolean nonAscii = decoded.chars().anyMatch(ch -> ch > 127);
                long ctrl = decoded.chars().filter(ch -> ch < 32 && ch != 10 && ch != 13 && ch != 9).count();
                if (nonAscii && ctrl < 3) return decoded;
            }
        } catch (Exception ignored2) {}
        try { return new String(raw, "UTF-8"); } catch (Exception e) { return new String(raw); }
    }

    public static String stripHtml(String s) {
        if (s == null) return "";
        String t = s.replaceAll("(?is)<(script|style).*?</\\1>", " ")
                    .replaceAll("(?s)<br\\s*/?>", "\n")
                    .replaceAll("(?s)</p>", "\n")
                    .replaceAll("(?s)<[^>]+>", " ")
                    .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                    .replaceAll("[ \\t]+", " ").replaceAll("\\n\\s*\\n+", "\n");
        return t.trim();
    }

    public static String snippet(String body, int max) {
        String t = stripHtml(body).replaceAll("\\s+", " ").trim();
        if (t.length() <= max) return t;
        int cut = t.lastIndexOf(' ', max);
        return t.substring(0, cut > 40 ? cut : max).trim() + "...";
    }

    public static String headerField(String headers, String name) {
        Matcher m = Pattern.compile("(?im)^" + Pattern.quote(name) + ":\\s*(.*?)(?=\\r?\\n[A-Za-z\\-]+:|\\r?\\n\\r?\\n|$)").matcher(headers);
        if (!m.find()) return "";
        return decodeWords(m.group(1).replaceAll("\\r?\\n[ \\t]+", " ").trim());
    }

    public static String addressOf(String fromHeader) {
        Matcher m = Pattern.compile("<([^>]+)>").matcher(fromHeader);
        if (m.find()) return m.group(1).trim();
        Matcher e = Pattern.compile("[\\w.+%\\-]+@[\\w.\\-]+").matcher(fromHeader);
        return e.find() ? e.group() : fromHeader;
    }

    public static String nameOf(String fromHeader) {
        String s = decodeWords(fromHeader);
        int lt = s.indexOf('<');
        if (lt > 0) s = s.substring(0, lt).replace("\"", "").trim();
        if (s.isEmpty()) s = addressOf(fromHeader);
        return s;
    }

    public static class Base64Compat {
        public static byte[] decode(String s) {
            return java.util.Base64.getMimeDecoder().decode(s);
        }
        public static String encode(byte[] b) {
            return java.util.Base64.getEncoder().encodeToString(b);
        }
    }
}
