#!/bin/bash
set -e
export JAVA_HOME=$HOME/jdk17 PATH=$HOME/jdk17/bin:$PATH
SDK=$HOME/android-sdk
BT=$SDK/build-tools/35.0.0
AJAR=$SDK/platforms/android-35/android.jar
cd $HOME/mail_assistant
rm -rf build gen classes dex && mkdir -p build gen classes dex
$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/app.apk -I $AJAR --manifest AndroidManifest.xml --java gen build/res.zip
javac -encoding UTF-8 --release 8 -classpath $AJAR -d classes $(find gen src -name '*.java')
$BT/d8 --min-api 33 --lib $AJAR --output dex $(find classes -name '*.class')
(cd dex && zip -q ../build/app.apk classes.dex)
$BT/zipalign -f 4 build/app.apk build/aligned.apk
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -alias debug -keyalg RSA -keysize 2048 -validity 10950 -storepass android -keypass android -dname "CN=Adham Debug" 2>/dev/null
fi
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --out build/mail-assistant.apk build/aligned.apk
$BT/apksigner verify --print-certs build/mail-assistant.apk | head -2
$BT/aapt dump badging build/mail-assistant.apk | head -6
ls -la build/mail-assistant.apk
