# Email Assistant (Android)

Voice-first email assistant for Gmail on Android 13+ (tested on Xiaomi/Redmi MIUI).

When an important unread email arrives, the phone rings like an incoming call. Answer, and the assistant reads the email aloud (Microsoft Edge neural TTS), listens to your voice commands, and sends voice-dictated replies — fully hands-free.

## Voice commands (English)

- `next` — read the next email
- `reply` — start a voice reply, then just talk
- `send` — send your reply (you can also end your reply sentence with "send")
- `cancel` — don't send, keep the draft
- `repeat` — read the current email again
- `end` — hang up

## Features

- Background ringing: foreground service (15s poll) + exact-alarm backup chain (60s), boot receiver, swipe-away restart, full-screen call-style notification
- Gmail read via HTTPS Atom feed (works on networks that block IMAP/SMTP), IMAP fallback, SMTP send for replies
- Edge neural TTS (en-US-ChristopherNeural) with on-device Android TTS fallback
- Continuous-listening conversation with barge-in, echo suppression, live dictation preview
- Built-in permission wizard (notifications, full-screen intent, battery exemption, exact alarms, MIUI autostart), service log screen, crash logger
- Importance filter: rings for all unread mail except your own messages, automated senders (no-reply, newsletters, notifications@, ...) and bulk mail

## Setup

1. Install the APK (see Releases).
2. Enter your Gmail address and a Gmail App Password (create one at myaccount.google.com/apppasswords — 2-Step Verification must be on). Credentials are stored only on your device.
3. Grant the permissions in the wizard. On Xiaomi/MIUI also enable Autostart and set Battery saver to "No restrictions".

## Build

Manual pipeline, no Android Studio needed: JDK 17 + Android SDK (platform-35, build-tools 35.0.0). Edit the paths in `build.sh`, then run it. Output: `build/mail-assistant.apk` signed with a debug key you generate on first build.

## Notes

- `EdgeTts.java` embeds Microsoft's public Edge Read-Aloud client token, the same constant published in the open-source edge-tts project. It is not a user credential.
- The Sec-MS-GEC v2 token generator in `EdgeTtsToken.java` is a Java port of the reference implementation in edge-tts 7.4.x.
