package com.adham.mailassistant;

import android.content.Context;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

// Speaks queued lines with Edge neural TTS (online); falls back to Android TTS when offline.
public class EdgeSpeaker {
    private final Context ctx;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<String>();
    private volatile boolean synthBusy = false, playing = false, destroyed = false;
    private volatile long gen = 0;
    public volatile long lastActiveAt = 0;
    private MediaPlayer player;
    private TextToSpeech fallback;
    private boolean fallbackReady = false;
    private Thread worker;

    public EdgeSpeaker(Context c) {
        ctx = c.getApplicationContext();
        worker = new Thread(this::loop);
        worker.start();
    }

    public void speak(String text) { if (!destroyed) queue.offer(text); }

    public boolean isSpeaking() { return synthBusy || playing || !queue.isEmpty(); }

    public void stop() {
        gen++;
        queue.clear();
        if (player != null) { try { player.stop(); } catch (Exception ignored) {} }
        if (fallbackReady && fallback != null) fallback.stop();
        playing = false;
    }

    public void destroy() {
        destroyed = true;
        queue.clear();
        stop();
        if (fallback != null) fallback.shutdown();
        if (worker != null) worker.interrupt();
    }

    private void loop() {
        while (!destroyed) {
            String text;
            try { text = queue.poll(500, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { continue; }
            if (text == null || destroyed) continue;
            long g = gen;
            if (!playEdge(text, g)) { if (gen == g && !destroyed) playFallbackBlocking(text); }
        }
    }

    private File cacheFile(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] h = md.digest((EdgeTts.DEFAULT_VOICE + "|" + text).getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format(Locale.US, "%02x", b));
            return new File(ctx.getCacheDir(), "tts_" + sb + ".mp3");
        } catch (Exception e) {
            return new File(ctx.getCacheDir(), "tts_" + Math.abs(text.hashCode()) + ".mp3");
        }
    }

    private boolean playEdge(String text, long g) {
        File f = cacheFile(text);
        synthBusy = true;
        try {
            if (!f.exists() || f.length() == 0) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                EdgeTts.synthesize(EdgeTts.DEFAULT_VOICE, text, buf);
                FileOutputStream fo = new FileOutputStream(f);
                fo.write(buf.toByteArray());
                fo.close();
            }
        } catch (Exception e) {
            synthBusy = false;
            return false;
        }
        synthBusy = false;
        if (gen != g || destroyed) return true; // barged in while synthesizing
        try {
            final MediaPlayer mp = new MediaPlayer();
            player = mp;
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            mp.start();
            playing = true;
            lastActiveAt = System.currentTimeMillis();
            while (!destroyed && playing && mp.isPlaying()) { lastActiveAt = System.currentTimeMillis(); Thread.sleep(80); }
            lastActiveAt = System.currentTimeMillis();
            playing = false;
            try { mp.stop(); } catch (Exception ignored) {}
            mp.release();
            if (player == mp) player = null;
            return true;
        } catch (Exception e) {
            playing = false;
            return false;
        }
    }

    private void playFallbackBlocking(final String text) {
        lastActiveAt = System.currentTimeMillis();
        final CountDownLatch latch = new CountDownLatch(1);
        main.post(() -> {
            if (fallback == null) {
                fallback = new TextToSpeech(ctx, st -> {
                    fallbackReady = (st == TextToSpeech.SUCCESS);
                    if (fallbackReady) {
                        fallback.setLanguage(Locale.US);
                        fallback.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                            public void onStart(String id) {}
                            public void onDone(String id) { latch.countDown(); }
                            public void onError(String id) { latch.countDown(); }
                        });
                        speakFallbackNow(text);
                    } else latch.countDown();
                });
            } else if (fallbackReady) speakFallbackNow(text);
            else latch.countDown();
        });
        long until = System.currentTimeMillis() + 120000;
        while (System.currentTimeMillis() < until) {
            try { if (latch.await(200, TimeUnit.MILLISECONDS)) break; } catch (Exception ignored) {}
            lastActiveAt = System.currentTimeMillis();
        }
    }

    private void speakFallbackNow(String text) {
        java.util.HashMap<String, String> params = new java.util.HashMap<String, String>();
        params.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "fb" + System.nanoTime());
        fallback.speak(text, TextToSpeech.QUEUE_FLUSH, params);
    }
}
