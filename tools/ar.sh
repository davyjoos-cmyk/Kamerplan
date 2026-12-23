#!/usr/bin/env bash
# Probeert het meten met de camera in de emulator, met de virtuele kamer van Android als camerabeeld.
set -uo pipefail
mkdir -p shots
adb install -r ar.apk; adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant be.kamerplan.app android.permission.CAMERA; adb shell pm grant com.google.ar.core android.permission.CAMERA || true
adb shell am start -W -n be.kamerplan.app/.MainActivity; sleep 12
adb forward tcp:9222 "localabstract:webview_devtools_remote_$(adb shell pidof be.kamerplan.app | tr -d '\r')"
adb emu help; adb emu help automation; adb emu help physics; adb emu help sensor; adb emu help virtualscene-image
ls "$ANDROID_HOME/emulator/resources" "$ANDROID_HOME/emulator/resources/macros" 2>/dev/null
adb logcat -c; node tools/smoke.mjs ar; sleep 10
adb exec-out screencap -p > shots/ar1.png
for m in Track_horizontal_plane Walk_to_image_room; do echo "macro $m"; F=$(ls "$ANDROID_HOME"/emulator/resources/macros/*orizontal* 2>/dev/null | head -1); adb emu automation play-macro $m; adb emu automation play "$F"; sleep 15; adb exec-out screencap -p > shots/ar-$m.png; done
adb logcat -d | grep -iE "KamerAR|AndroidRuntime|third_party/arcore.*(ERROR|FATAL)" | tail -60
adb shell dumpsys activity activities | grep -m1 -i ResumedActivity
