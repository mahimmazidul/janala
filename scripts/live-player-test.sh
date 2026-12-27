#!/usr/bin/env bash
# Runs LivePlayerTest and DownloadsTest on an Android 14 emulator (CI). The results also show as notes on the run's page.
set -euo pipefail
SDK="${ANDROID_HOME:?}"
IMG='system-images;android-34;default;x86_64'
PKG=net.janala.app
export PATH="$SDK/cmdline-tools/latest/bin:$SDK/platform-tools:$SDK/emulator:$PATH"

if [ -e /dev/kvm ]; then sudo chmod 666 /dev/kvm; fi
(yes || true) | sdkmanager --install emulator platform-tools "$IMG" >/dev/null 2>&1
export ANDROID_AVD_HOME="$HOME/.android/avd" # avdmanager and emulator otherwise look in different places
mkdir -p "$ANDROID_AVD_HOME"
echo no | avdmanager create avd --force -n live -k "$IMG" >/dev/null
printf 'hw.ramSize=3072\nhw.cpu.ncore=2\nhw.lcd.width=1280\nhw.lcd.height=720\nhw.lcd.density=160\n' >> "$ANDROID_AVD_HOME/live.avd/config.ini"
emulator -avd live -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect >emulator.log 2>&1 &

(cd apps/web/android && ./gradlew assembleDebug assembleDebugAndroidTest -PtestAbi=x86_64 --no-daemon -q)

timeout 300 adb wait-for-device shell 'while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 2; done' || { cat emulator.log; exit 1; }
adb shell settings put global window_animation_scale 0
adb shell locksettings set-disabled true || true
OUT=apps/web/android/app/build/outputs/apk
adb install -r -t "$OUT/debug/app-debug.apk"
adb install -r -t "$OUT/androidTest/debug/app-debug-androidTest.apk"
# without the internet for the app itself: it would otherwise download the page that is live now and test that one, not this PR's
adb root >/dev/null; sleep 3; adb wait-for-device
APP_UID=$(adb shell dumpsys package $PKG | grep -m1 -oE '(userId|appId)=[0-9]+' | cut -d= -f2)
for t in iptables ip6tables; do adb shell $t -I OUTPUT -p tcp --dport 443 -m owner --uid-owner "$APP_UID" -j REJECT; done
adb logcat -G 16M; adb logcat -c
adb shell am instrument -w -r -e class $PKG.LivePlayerTest,$PKG.DownloadsTest $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee live-test.log
adb logcat -d >live-logcat.log

grep -h 'RESULT' live-logcat.log | sed 's/.*RESULT /::notice::/' || true
if ! grep -q '^OK (' live-test.log; then
  awk -F'test=' '/STATUS: test=/{t=$2} /STATUS: stack=/{sub(/.*stack=/,"");print "::error::" t ": " $0}' live-test.log
  grep -h 'LiveTest' live-logcat.log | tail -40
  grep -hE 'FATAL|ANR in|AndroidRuntime' live-logcat.log | head -20
  # "Process crashed" without a Java stack: a crash in native code, or Android ended the process
  grep -hE 'Fatal signal|F DEBUG|chromium: \[(FATAL|ERROR)|lowmemorykiller|(ActivityManager|ActivityTaskManager).*(Killing|has died|crash)|Zygote.*exited due to signal' live-logcat.log | tail -80 || true
  exit 1
fi
