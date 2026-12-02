package com.adham.mailassistant;

import java.io.ByteArrayOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

public class EdgeTts {
    public static final String DEFAULT_VOICE = "en-US-ChristopherNeural";
    private static final String TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";
    private static final String GEC_VERSION = "2-143.0.3650.75";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0";

    private static String secMsGec() {
        return EdgeTtsToken.generate();
    }

    private static String uuid32() {
        byte[] b = new byte[16];
        new java.security.SecureRandom().nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) sb.append(String.format(java.util.Locale.US, "%02x", x));
        return sb.toString();
    }

    private static String ts() {
        SimpleDateFormat f = new SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    // Streams synthesized MP3 bytes into out. Blocking; call off the UI thread.
    public static void synthesize(String voice, String text, ByteArrayOutputStream out) throws Exception {
        String connId = uuid32();
        String path = "/consumer/speech/synthesize/readaloud/edge/v1?TrustedClientToken=" + TOKEN
            + "&Sec-MS-GEC=" + secMsGec() + "&Sec-MS-GEC-Version=" + GEC_VERSION
            + "&ConnectionId=" + connId;

        WsClient ws = new WsClient();
        ws.connect("speech.platform.bing.com", 443, path, WsClient.headers(
            "Pragma", "no-cache",
            "Cache-Control", "no-cache",
            "Origin", "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold",
            "User-Agent", UA,
            "Accept-Encoding", "gzip, deflate, br, zstd",
            "Accept-Language", "en-US,en;q=0.9",
            "Cookie", "muid=" + uuid32().toUpperCase(java.util.Locale.US) + ";"
        ), 25000);
        try {
            String config = "{\"context\":{\"synthesis\":{\"audio\":{\"metadataoptions\":{"
                + "\"sentenceBoundaryEnabled\":\"false\",\"wordBoundaryEnabled\":\"false\"},"
                + "\"outputFormat\":\"audio-24khz-48kbitrate-mono-mp3\"}}}}";
            ws.sendText("X-Timestamp:" + ts() + "\r\nContent-Type:application/json; charset=utf-8\r\nPath:speech.config\r\n\r\n" + config);

            String reqId = connId;
            String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&apos;");
            String ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>"
                + "<voice name='" + voice + "'><prosody pitch='+0Hz' rate='+0%' volume='+0%'>"
                + escaped + "</prosody></voice></speak>";
            ws.sendText("X-RequestId:" + reqId + "\r\nContent-Type:application/ssml+xml\r\nX-Timestamp:" + ts() + "Z\r\nPath:ssml\r\n\r\n" + ssml);

            boolean done = false;
            while (!done) {
                WsClient.Frame fr = ws.readFrame();
                if (fr.opcode == 8) throw new Exception("edge closed connection");
                if (fr.opcode == 2) {
                    // binary: 2-byte header length, headers, then audio bytes
                    if (fr.data.length < 2) continue;
                    int hlen = ((fr.data[0] & 0xFF) << 8) | (fr.data[1] & 0xFF);
                    if (2 + hlen > fr.data.length) continue;
                    String headers = new String(fr.data, 2, hlen, "ISO-8859-1");
                    if (headers.contains("Path:audio"))
                        out.write(fr.data, 2 + hlen, fr.data.length - 2 - hlen);
                } else if (fr.opcode == 1) {
                    String msg = new String(fr.data, "UTF-8");
                    if (msg.contains("Path:turn.end")) done = true;
                }
            }
        } finally {
            ws.close();
        }
        if (out.size() == 0) throw new Exception("no audio received");
    }
}
