#!/usr/bin/env bash
# Probeert het meten met de camera in de emulator, met de virtuele kamer van Android als camerabeeld.
set -uo pipefail
mkdir -p shots
adb install -r ar.apk; adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant be.kamerplan.app android.permission.CAMERA; adb shell pm grant com.google.ar.core android.permission.CAMERA || true
adb shell am start -W -n be.kamerplan.app/.MainActivity; sleep 12
adb forward tcp:9222 "localabstract:webview_devtools_remote_$(adb shell pidof be.kamerplan.app | tr -d '\r')"
foto() { adb exec-out screencap -p > shots/$1.png; echo "FOTO $1 $(convert shots/$1.png -resize 300 -quality 55 jpg:- | base64 -w0)"; }
adb logcat -c; node tools/smoke.mjs ar; sleep 10
foto start
for m in "$ANDROID_HOME"/emulator/resources/macros/*; do echo "macro $m"; adb emu automation play "$m"; sleep 12; foto "$(basename "$m")"; done
echo "--- logboek"; adb logcat -d | grep -iE "arcore|tango|KamerAR|native  |third_party" | grep -viE "chatty" | head -150 | cut -c1-260; echo "--- einde"
adb logcat -d | grep -iE "KamerAR|AndroidRuntime|third_party/arcore.*(ERROR|FATAL)" | tail -60
adb shell dumpsys activity activities | grep -m1 -i ResumedActivity
