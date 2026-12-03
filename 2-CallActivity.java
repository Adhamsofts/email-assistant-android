package com.adham.mailassistant;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CallActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private EdgeSpeaker speaker2;
    private SpeechRecognizer recognizer;
    private boolean restarting = false;
    private String dictationBase = null;
    private int recogFails = 0;
    private final List<EditText> replyBoxes = new ArrayList<EditText>();
    private Ringtone ringtone;
    private LinearLayout root;
    private EditText activeReplyBox;
    private long callStart;
    private TextView timerView;
    private boolean muted = false, speaker = false;
    private TextView muteBtn, speakerBtn;
    // conversational state
    private boolean callActive = false;
    private boolean dictating = false;
    // v15: nothing sends without a deliberate step. A draft only becomes sendable by voice
    // after a fresh "reply"/mic dictation (sendArmed), and a trailing "send" only asks.
    private boolean sendArmed = false;
    private boolean awaitingSendConfirm = false;
    private int confirmGen = 0;
    private int currentIndex = 0;
    private List<MailMessage> msgs = new ArrayList<MailMessage>();
    private TextView speakingView;
    private TextView currentReplyBox;

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, CallActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(i);
    }

    private int dp(int d) { return (int) (d * getResources().getDisplayMetrics().density); }

    private GradientDrawable bg() {
        return new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{Color.rgb(8, 13, 30), Color.rgb(18, 34, 78)});
    }

    private GradientDrawable circle(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    private GradientDrawable cardBg(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView label(String text, float size, int color, int style, int gravity) {
        TextView t = new TextView(this);
        t.setText(text); t.setTextSize(size); t.setTextColor(color);
        t.setTypeface(Typeface.DEFAULT, style);
        t.setGravity(gravity); t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private TextView circleButton(String glyph, int color, int sizeDp, float textSize) {
        TextView b = new TextView(this);
        b.setText(glyph); b.setTextSize(textSize); b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(circle(color));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        lp.setMargins(dp(28), 0, dp(28), 0);
        b.setLayoutParams(lp);
        b.setElevation(dp(6));
        return b;
    }

    private TextView pill(String text, int color) {
        TextView b = new TextView(this);
        b.setText(text); b.setTextSize(15); b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(cardBg(color, 28));
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMargins(dp(6), dp(6), dp(6), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private View spacer(int weight) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, 0, weight));
        return v;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashLogger.install(this);
        getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        if (MailStore.current.isEmpty()) MailStore.current = MailStore.loadCache(this);
        showRinging();
    }

    private void showRinging() {
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24), dp(60), dp(24), dp(48));
        root.setBackground(bg());
        setContentView(root);

        try {
            ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE));
            if (ringtone != null) ringtone.play();
        } catch (Exception ignored) {}

        int n = MailStore.current.size();
        root.addView(label("Incoming call", 15, Color.rgb(150, 165, 200), Typeface.NORMAL, Gravity.CENTER));
        root.addView(spacer(1));

        PulseView pulse = new PulseView(this, "M", Color.rgb(46, 90, 172));
        root.addView(pulse, new LinearLayout.LayoutParams(dp(240), dp(240)));

        root.addView(label("Mail Assistant", 30, Color.WHITE, Typeface.BOLD, Gravity.CENTER));
        root.addView(label(n == 0 ? "Test call" : (n + " important emails"), 17, Color.rgb(170, 185, 215), Typeface.NORMAL, Gravity.CENTER));
        root.addView(spacer(1));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);

        LinearLayout decCol = new LinearLayout(this);
        decCol.setOrientation(LinearLayout.VERTICAL);
        decCol.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView decline = circleButton("✕", Color.rgb(214, 48, 49), 74, 30);
        decline.setOnClickListener(v -> { stopRing(); finish(); });
        decCol.addView(decline);
        decCol.addView(label("Decline", 14, Color.rgb(170, 185, 215), Typeface.NORMAL, Gravity.CENTER));
        row.addView(decCol);

        LinearLayout accCol = new LinearLayout(this);
        accCol.setOrientation(LinearLayout.VERTICAL);
        accCol.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView accept = circleButton("📞", Color.rgb(46, 174, 96), 74, 30);
        accept.setOnClickListener(v -> { stopRing(); checkAudioPermissionAndStart(); });
        accCol.addView(accept);
        accCol.addView(label("Answer", 14, Color.rgb(170, 185, 215), Typeface.NORMAL, Gravity.CENTER));
        row.addView(accCol);

        root.addView(row);
    }

    private void stopRing() { try { if (ringtone != null) ringtone.stop(); } catch (Exception ignored) {} }

    private void checkAudioPermissionAndStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 7);
        else startCall();
    }

    @Override
    public void onRequestPermissionsResult(int req, String[] perms, int[] grants) { startCall(); }

    private void startCall() {
        callStart = SystemClock.elapsedRealtime();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(40), dp(20), dp(28));
        root.setBackground(bg());
        setContentView(root);

        // top: avatar + name + timer
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView avatar = new TextView(this);
        avatar.setText("M"); avatar.setTextSize(22); avatar.setTextColor(Color.WHITE);
        avatar.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(circle(Color.rgb(46, 90, 172)));
        top.addView(avatar, new LinearLayout.LayoutParams(dp(46), dp(46)));
        LinearLayout nameCol = new LinearLayout(this);
        nameCol.setOrientation(LinearLayout.VERTICAL);
        nameCol.setPadding(dp(12), 0, dp(12), 0);
        nameCol.addView(label("Mail Assistant", 18, Color.WHITE, Typeface.BOLD, Gravity.LEFT));
        timerView = label("00:00", 14, Color.rgb(140, 220, 160), Typeface.NORMAL, Gravity.LEFT);
        nameCol.addView(timerView);
        top.addView(nameCol);
        root.addView(top);

        final TextView speaking = label("", 14, Color.rgb(140, 220, 160), Typeface.NORMAL, Gravity.CENTER);
        root.addView(speaking);
        root.addView(label("Commands: next · reply · send · cancel · repeat · end", 11, Color.rgb(120, 135, 170), Typeface.NORMAL, Gravity.CENTER));

        // emails area (scroll)
        ScrollView sv = new ScrollView(this);
        LinearLayout cards = new LinearLayout(this);
        cards.setOrientation(LinearLayout.VERTICAL);
        sv.addView(cards);
        LinearLayout.LayoutParams svp = new LinearLayout.LayoutParams(-1, 0, 1f);
        svp.setMargins(0, dp(10), 0, dp(10));
        root.addView(sv, svp);
        final List<MailMessage> msgs = MailStore.current;
        replyBoxes.clear();
        for (final MailMessage m : msgs) cards.addView(emailCard(m));
        if (msgs.isEmpty())
            cards.addView(label("No important emails right now. I will ring you when something arrives.", 16, Color.rgb(200, 210, 230), Typeface.NORMAL, Gravity.CENTER));

        // controls
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        muteBtn = circleButton("🎙", Color.rgb(70, 85, 120), 60, 22);
        muteBtn.setOnClickListener(v -> toggleMute());
        controls.addView(muteBtn);
        TextView end = circleButton("📵", Color.rgb(214, 48, 49), 68, 24);
        end.setOnClickListener(v -> finish());
        controls.addView(end);
        speakerBtn = circleButton("🔊", Color.rgb(70, 85, 120), 60, 22);
        speakerBtn.setOnClickListener(v -> toggleSpeaker());
        controls.addView(speakerBtn);
        root.addView(controls);

        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        } catch (Exception ignored) {}
        startTimer();
        startAssistantSpeech(msgs, speaking);
    }

    private final Runnable timerTick = new Runnable() {
        public void run() {
            long s = (SystemClock.elapsedRealtime() - callStart) / 1000;
            timerView.setText(String.format(Locale.US, "%02d:%02d", s / 60, s % 60));
            handler.postDelayed(this, 1000);
        }
    };
    private void startTimer() { handler.post(timerTick); }

    private void toggleMute() {
        muted = !muted;
        muteBtn.setText(muted ? "🔇" : "🎙");
        muteBtn.setBackground(circle(muted ? Color.rgb(150, 60, 60) : Color.rgb(70, 85, 120)));
        if (muted && recognizer != null) { try { recognizer.stopListening(); recognizer.destroy(); recognizer = null; } catch (Exception ignored) {} }
        if (!muted && callActive) startListenLoop();
    }

    private void toggleSpeaker() {
        speaker = !speaker;
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setMode(AudioManager.MODE_IN_COMMUNICATION);
            am.setSpeakerphoneOn(speaker);
        } catch (Exception ignored) {}
        speakerBtn.setBackground(circle(speaker ? Color.rgb(46, 90, 172) : Color.rgb(70, 85, 120)));
    }

    private void startAssistantSpeech(final List<MailMessage> list, final TextView speaking) {
        msgs = list;
        speakingView = speaking;
        currentIndex = 0;
        callActive = true;
        speaker2 = new EdgeSpeaker(this);
        if (msgs.isEmpty()) {
            speak("Hey boss. No important emails right now. I will ring you when something arrives.", speaking);
        } else {
            speak("Hey boss. You have " + msgs.size() + " important emails.", speaking);
            speakCurrent(speaking);
            speak("Say next for the next one, reply to answer, or end to hang up.", speaking);
        }
        startListenLoop();
    }

    private void speakCurrent(TextView speaking) {
        if (currentIndex < 0 || currentIndex >= msgs.size()) return;
        MailMessage m = msgs.get(currentIndex);
        String s = "Email from " + m.fromName + ". Subject: " + (m.subject.isEmpty() ? "no subject" : m.subject) + ".";
        if (!m.snippet.isEmpty()) s += " It says: " + m.snippet;
        speak(s, speaking);
    }

    private void startListenLoop() {
        if (!callActive || muted) return;
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { speakingView.setText("Speech recognition unavailable, use the buttons"); return; }
        if (recognizer == null) {
            try {
                recognizer = SpeechRecognizer.createSpeechRecognizer(this);
                recognizer.setRecognitionListener(loopListener);
                recogFails = 0;
            } catch (Throwable t) {
                MailStore.saveError(this, "recognizer: " + t);
                speakingView.setText("Mic not ready, retrying...");
                restartListeningSoon(1500);
                return;
            }
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 3000);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500);
        intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2500);
        try {
            recognizer.startListening(intent);
        } catch (Throwable t) {
            MailStore.saveError(this, "startListening: " + t);
            try { recognizer.destroy(); } catch (Throwable ignored) {}
            recognizer = null;
            restartListeningSoon(1500);
        }
    }

    private final RecognitionListener loopListener = new RecognitionListener() {
        public void onReadyForSpeech(Bundle b) {}
        public void onBeginningOfSpeech() {}
        public void onRmsChanged(float r) {}
        public void onBufferReceived(byte[] b) {}
        public void onEndOfSpeech() {}
        public void onEvent(int t, Bundle b) {}
        public void onError(int e) {
            // 6 = speech timeout, 7 = no match: normal, restart quietly on the same instance
            if (e == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || e == SpeechRecognizer.ERROR_NO_MATCH) {
                restartListeningSoon(300);
                return;
            }
            // 5 = client/busy, 9 = too many requests, 2 = network: back off and rebuild
            recogFails++;
            if (recogFails >= 2 && recognizer != null) {
                try { recognizer.destroy(); } catch (Throwable ignored) {}
                recognizer = null;
                recogFails = 0;
            }
            restartListeningSoon(e == SpeechRecognizer.ERROR_TOO_MANY_REQUESTS ? 3000 : 1200);
        }
        public void onPartialResults(Bundle p) {
            try {
                ArrayList<String> l = p.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (l != null && !l.isEmpty()) handleSpeech(l.get(0), false);
            } catch (Throwable t) { MailStore.saveError(CallActivity.this, "partial: " + t); }
        }
        public void onResults(Bundle r) {
            try {
                ArrayList<String> l = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (l != null && !l.isEmpty()) handleSpeech(l.get(0), true);
            } catch (Throwable t) { MailStore.saveError(CallActivity.this, "results: " + t); }
            restartListeningSoon(300);
        }
    };

    private void restartListeningSoon(long delay) {
        if (restarting) return;
        restarting = true;
        handler.postDelayed(() -> { restarting = false; if (callActive && !muted) startListenLoop(); }, delay);
    }

    private static String norm(String t) {
        return t.trim().toLowerCase()
            .replaceAll("\\s+", " ");
    }

    private boolean ttsSpeaking() { return speaker2 != null && speaker2.isSpeaking(); }

    private boolean assistantTalking() {
        return speaker2 != null && (speaker2.isSpeaking() || System.currentTimeMillis() - speaker2.lastActiveAt < 2500);
    }

    private static boolean isSend(String n) { return n.equals("send"); }
    private static boolean isCancel(String n) { return n.equals("cancel"); }
    private static boolean isNo(String n) { return n.equals("no") || n.equals("nope") || n.equals("la") || n.equals("لأ") || n.equals("لا"); }
    private static boolean isConfirmYes(String n) {
        return n.equals("send") || n.equals("yes") || n.equals("yeah") || n.equals("yep")
            || n.equals("أيوه") || n.equals("ايوه") || n.equals("أيوة") || n.equals("ايوة");
    }

    // v15: ask before sending. Only a following "send"/"yes"/"أيوه" dispatches.
    private void armSendConfirm() {
        awaitingSendConfirm = true;
        final int gen = ++confirmGen;
        speak("Send it?", speakingView);
        handler.postDelayed(() -> {
            if (awaitingSendConfirm && gen == confirmGen) {
                awaitingSendConfirm = false;
                sendArmed = false;
                speak("Not sent. Your draft is still there.", speakingView);
            }
        }, 12000);
    }

    private static String stripTrailingSend(String text) {
        String raw = text.trim();
        String n = norm(raw);
        String[] phrases = {"send"};
        for (String ph : phrases)
            if (n.endsWith(ph) && n.length() > ph.length())
                return raw.substring(0, Math.max(0, raw.length() - ph.length())).trim();
        return null;
    }

    private void handleSpeech(String raw, boolean isFinal) {
        String text = raw.trim();
        if (text.isEmpty()) return;
        // barge-in: any real speech stops the assistant (not while we wait for a yes/no answer)
        if (!awaitingSendConfirm && ttsSpeaking() && text.length() >= 3 && speaker2 != null) { speaker2.stop(); speakingView.setText("🎙 " + text); }
        String n = norm(text);

        // v15: pending "Send it?" confirmation. Handled before the general echo guard because
        // a short "yes" arrives right after the prompt; its own guard is a short quiet window.
        if (awaitingSendConfirm) {
            if (!isFinal) return;
            if (ttsSpeaking()) return; // still speaking the question: that is our own echo
            if (speaker2 != null && System.currentTimeMillis() - speaker2.lastActiveAt < 700) return; // echo tail
            if (isConfirmYes(n)) {
                awaitingSendConfirm = false;
                confirmGen++;
                if (currentIndex < msgs.size() && currentReplyBox != null)
                    sendReply(msgs.get(currentIndex), currentReplyBox.getText().toString().trim(), speakingView, activeReplyBox);
                return;
            }
            if (isCancel(n) || isNo(n)) {
                awaitingSendConfirm = false;
                confirmGen++;
                sendArmed = false;
                speak("OK, I will not send it. Your draft is still there.", speakingView);
                return;
            }
            return; // anything else: keep waiting for the answer
        }

        // ignore finals produced while the assistant was talking: that is TTS echo, not the user
        if (isFinal && assistantTalking()) return;

        if (dictating) {
            if (isFinal && isCancel(n)) {
                dictating = false;
                dictationBase = null;
                sendArmed = false; // v15: "send" needs a fresh reply after a cancel
                speak("OK, I will not send it. Your draft is still there. Say reply to change it, or next to move on.", speakingView);
                return;
            }
            if (isFinal && isSend(n)) {
                dictating = false;
                dictationBase = null;
                if (currentIndex < msgs.size() && currentReplyBox != null && !currentReplyBox.getText().toString().trim().isEmpty())
                    armSendConfirm();
                else
                    speak("Type or dictate your reply first.", speakingView);
                return;
            }
            String trailing = isFinal ? stripTrailingSend(text) : null;
            if (trailing != null) {
                if (!trailing.isEmpty() && currentReplyBox != null) {
                    if (dictationBase == null) {
                        String old = currentReplyBox.getText().toString().trim();
                        dictationBase = old.isEmpty() ? "" : old + " ";
                    }
                    currentReplyBox.setText((dictationBase + trailing).trim());
                }
                dictating = false;
                dictationBase = null;
                // v15: fill the box, then ask. Nothing leaves the phone yet.
                if (currentIndex < msgs.size() && currentReplyBox != null && !currentReplyBox.getText().toString().trim().isEmpty())
                    armSendConfirm();
                return;
            }
            // everything else in reply mode is dictation
            if (currentReplyBox != null) {
                if (dictationBase == null) {
                    String old = currentReplyBox.getText().toString().trim();
                    dictationBase = old.isEmpty() ? "" : old + " ";
                }
                if (isFinal) {
                    dictationBase = dictationBase + text + " ";
                    currentReplyBox.setText(dictationBase.trim());
                    MailStore.log(this, "dictation segment saved");
                } else {
                    currentReplyBox.setText((dictationBase + text).trim()); // live preview
                }
            }
            return;
        }

        if (!isFinal) return; // commands only on final results, exact whole phrases
        if (n.equals("next")) {
            if (currentIndex + 1 < msgs.size()) {
                currentIndex++;
                if (currentIndex < replyBoxes.size()) { activeReplyBox = replyBoxes.get(currentIndex); currentReplyBox = activeReplyBox; }
                speakCurrent(speakingView);
                speak("Say reply to answer, next for the next one, or end to hang up.", speakingView);
            } else {
                speak("That was the last email. Say end when you are done.", speakingView);
            }
            return;
        }
        if (n.equals("reply")) {
            if (currentIndex < msgs.size()) {
                if (currentIndex < replyBoxes.size()) { activeReplyBox = replyBoxes.get(currentIndex); currentReplyBox = activeReplyBox; }
                dictating = true;
                dictationBase = null;
                sendArmed = true;
                speak("Go ahead, I am listening. Say send when you finish.", speakingView);
            }
            return;
        }
        if (isSend(n)) {
            // v15: every voice send asks first. Only a draft armed by a reply/mic dictation qualifies.
            if (!sendArmed) { speak("Say reply first, or press Send.", speakingView); return; }
            if (currentIndex < msgs.size() && currentReplyBox != null && !currentReplyBox.getText().toString().trim().isEmpty())
                armSendConfirm();
            return;
        }
        if (isCancel(n)) return; // nothing to cancel outside reply mode
        if (n.equals("repeat")) { speakCurrent(speakingView); return; }
        if (n.equals("end")) {
            callActive = false;
            speak("Bye boss.", speakingView);
            handler.postDelayed(this::finish, 1500);
            return;
        }
        // anything else is ignored
    }

    private void speak(String text, TextView status) {
        if (speaker2 != null) speaker2.speak(text);
        status.setText("🔊 " + (text.length() > 70 ? text.substring(0, 70) + "..." : text));
    }

    private LinearLayout emailCard(final MailMessage m) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(cardBg(Color.rgb(27, 43, 87), 20));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(10), 0, 0);
        card.setLayoutParams(lp);

        card.addView(label(m.fromName, 17, Color.WHITE, Typeface.BOLD, Gravity.LEFT));
        card.addView(label(m.subject.isEmpty() ? "(no subject)" : m.subject, 15, Color.rgb(255, 220, 120), Typeface.NORMAL, Gravity.LEFT));

        final EditText reply = new EditText(this);
        reply.setHint("Your reply will appear here...");
        reply.setTextColor(Color.WHITE); reply.setHintTextColor(Color.GRAY);
        reply.setMinLines(2); reply.setGravity(Gravity.LEFT);
        reply.setBackground(cardBg(Color.rgb(16, 26, 56), 14));
        reply.setPadding(dp(12), dp(8), dp(12), dp(8));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.setMargins(0, dp(8), 0, 0);
        reply.setLayoutParams(rp);
        replyBoxes.add(reply);
        card.addView(reply);

        final TextView st = label("", 13, Color.rgb(140, 220, 160), Typeface.NORMAL, Gravity.LEFT);
        card.addView(st);

        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1f);
        wp.setMargins(dp(4), dp(6), dp(4), 0);
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.LEFT);
        TextView hear = pill("🔊 Listen", Color.rgb(50, 80, 150));
        hear.setLayoutParams(wp);
        hear.setOnClickListener(v -> speak("Email from " + m.fromName + ". Subject: " + m.subject + ". " + m.snippet, st));
        row1.addView(hear);
        TextView mic = pill("🎤 Voice reply", Color.rgb(50, 80, 150));
        mic.setLayoutParams(new LinearLayout.LayoutParams(wp));
        mic.setOnClickListener(v -> { if (muted) { st.setText("Mic is muted, unmute it first"); return; } activeReplyBox = reply; currentReplyBox = reply; currentIndex = msgs.indexOf(m) >= 0 ? msgs.indexOf(m) : currentIndex; dictating = true; dictationBase = null; sendArmed = true; st.setText("🎙 Speak now, I am writing. Say \"send\" when you finish"); });
        row1.addView(mic);
        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.LEFT);
        TextView doneBtn = pill("Done ✓", Color.rgb(70, 85, 120));
        doneBtn.setLayoutParams(new LinearLayout.LayoutParams(wp));
        doneBtn.setOnClickListener(v -> { if (dictating && currentReplyBox == reply) { dictating = false; dictationBase = null; st.setText("Done, review your reply and press Send"); } });
        row2.addView(doneBtn);
        TextView send = pill("Send ✓", Color.rgb(46, 174, 96));
        send.setLayoutParams(new LinearLayout.LayoutParams(wp));
        send.setOnClickListener(v -> sendReply(m, reply.getText().toString().trim(), st, reply));
        row2.addView(send);
        card.addView(row1);
        card.addView(row2);
        return card;
    }

    private void sendReply(final MailMessage m, final String text, final TextView st, final EditText box) {
        if (text.isEmpty()) { st.setText("Type or dictate your reply first"); return; }
        st.setText("Sending...");
        final String email = MailStore.getEmail(this), pass = MailStore.getPass(this);
        new Thread(() -> {
            String fail = null;
            try {
                String subj = m.subject.toLowerCase().startsWith("re:") ? m.subject : "Re: " + m.subject;
                new SmtpClient().send(email, pass, m.fromAddr, subj, text, m.messageId);
            } catch (Exception ex) { fail = ex.getMessage(); }
            final String f = fail;
            handler.post(() -> {
                if (f == null) {
                    st.setText("Sent ✓");
                    if (box != null) { box.setText(""); box.setEnabled(false); }
                    MailStore.log(this, "reply sent to " + m.fromAddr);
                    if (callActive) {
                        speak("Sent.", speakingView);
                        if (currentIndex + 1 < msgs.size()) {
                            currentIndex++;
                            if (currentIndex < replyBoxes.size()) { activeReplyBox = replyBoxes.get(currentIndex); currentReplyBox = activeReplyBox; }
                            speakCurrent(speakingView);
                            speak("Say reply to answer, next for the next one, or end to hang up.", speakingView);
                        } else {
                            speak("That was the last email. Say end when you are done.", speakingView);
                        }
                    }
                } else {
                    st.setText("Send failed (network is probably blocking SMTP): " + f);
                }
            });
        }).start();
    }

    @Override
    protected void onDestroy() {
        stopRing();
        callActive = false;
        handler.removeCallbacks(timerTick);
        if (speaker2 != null) speaker2.destroy();
        if (recognizer != null) { try { recognizer.destroy(); } catch (Throwable ignored) {} }
        try {
            AudioManager am = (AudioManager) getSystemService(AUDIO_SERVICE);
            am.setSpeakerphoneOn(false);
            am.setMode(AudioManager.MODE_NORMAL);
        } catch (Exception ignored) {}
        super.onDestroy();
    }
}
