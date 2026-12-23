#!/usr/bin/env bash
# Probeert het meten met de camera in de emulator, met de virtuele kamer van Android als camerabeeld.
set -uo pipefail
mkdir -p shots
adb install -r ar.apk; adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant be.kamerplan.app android.permission.CAMERA; adb shell pm grant com.google.ar.core android.permission.CAMERA || true
adb shell am start -W -n be.kamerplan.app/.MainActivity; sleep 12
adb forward tcp:9222 "localabstract:webview_devtools_remote_$(adb shell pidof be.kamerplan.app | tr -d '\r')"
foto() { adb exec-out screencap -p > shots/$1.png; echo "FOTO $1 $(convert shots/$1.png -resize 300 -quality 55 jpg:- | base64 -w0)"; }
adb shell wm size 540x1200; adb shell wm density 210; sleep 8
adb logcat -c; node tools/smoke.mjs ar; sleep 3
foto start
M="$ANDROID_HOME/emulator/resources/macros"; W=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); echo "scherm $W"
for t in 1 2 3; do adb emu automation play "$M/Reset_position"; sleep 2; adb emu automation play "$M/Track_horizontal_plane"; for i in 1 2 3 4 5; do adb shell input tap 270 1005; sleep 2; done; foto vlak$t; done
adb emu automation play "$M/Reset_position"; sleep 2; adb emu automation play "$M/Walk_to_image_room"; for i in 1 2 3; do sleep 3; adb shell input tap 270 1005; foto loop$i; done
adb shell input tap 270 1095; sleep 2; foto hoogte; adb shell input tap 270 1095; sleep 1; adb shell input tap 440 1095; sleep 4; foto klaar; node tools/smoke.mjs arklaar
adb shell input keyevent 4; sleep 3; node tools/smoke.mjs artest; sleep 6; foto proef
echo "--- logboek"; adb logcat -d | grep -E "KamerAR|VIO_|not tracking" | grep -viE "chatty" | head -90 | cut -c1-260; echo "--- einde"
adb logcat -d | grep -iE "KamerAR|AndroidRuntime|third_party/arcore.*(ERROR|FATAL)" | tail -60
adb shell dumpsys activity activities | grep -m1 -i ResumedActivity
