#!/usr/bin/env bash
set -euo pipefail
mkdir -p shots
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n be.kamerplan.app/.MainActivity
sleep 12
adb exec-out screencap -p > shots/1-start.png
PID=$(adb shell pidof be.kamerplan.app | tr -d '\r')
adb forward tcp:9222 "localabstract:webview_devtools_remote_$PID"
R=0; node tools/smoke.mjs || R=1
adb exec-out screencap -p > shots/2-menu.png
adb shell input keyevent KEYCODE_BACK; sleep 2
adb exec-out screencap -p > shots/3-na-terug.png
adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity" | tee shots/actief.txt
grep -q kamerplan shots/actief.txt || { echo "FOUT: de terugknop sloot de app in plaats van het menu"; R=1; }
adb shell input keyevent KEYCODE_HOME; for i in $(seq 20); do sleep 1; adb shell ls /sdcard/Download/Kamerplan | grep -q kamerplan-auto- && break; done; adb shell am start -W -n be.kamerplan.app/.MainActivity; sleep 2
echo "Bewaarde bestanden:"; adb shell ls -l /sdcard/Download/Kamerplan || R=1
adb shell ls /sdcard/Download/Kamerplan | grep -q kamerplan-auto- || { echo "FOUT: geen automatische back-up"; R=1; }
# Bij de allereerste build is er nog geen release om naar bij te werken.
if curl -sI "https://github.com/${GITHUB_REPOSITORY:-davyjoos-cmyk/Kamerplan}/releases/latest" | grep -qi '^location:.*/tag/v1\.0\.'; then
  echo "Updateknop:"
  adb shell appops set be.kamerplan.app REQUEST_INSTALL_PACKAGES allow
  node tools/smoke.mjs update || R=1
  sleep 4
  adb exec-out screencap -p > shots/4-update.png
  adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity" | tee shots/actief2.txt
  grep -qi install shots/actief2.txt || { echo "FOUT: het installatiescherm ging niet open"; R=1; }
else
  echo "Nog geen release: updateknop niet getest"
fi
adb logcat -d | grep -iE "AndroidRuntime|Kamerplan|chromium.*(CONSOLE|ERROR)" | tail -60 > shots/log.txt || true
cat shots/log.txt
exit $R
