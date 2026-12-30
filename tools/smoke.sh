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
# Back-up in een zelfgekozen bestand: hier in Downloads, op een echt toestel in Google Drive. Zelfde weg in Android.
echo "Zelfgekozen bestand:"
tik() { # tekst op het scherm aantikken
  for i in $(seq 12); do
    adb shell uiautomator dump /sdcard/w.xml >/dev/null 2>&1 || true
    P=$(adb shell cat /sdcard/w.xml 2>/dev/null | tr '>' '\n' | grep -iE "text=\"$1\"" | grep -oE '\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]' | head -1 | tr -c '0-9\n' ' ')
    if [ -n "$P" ]; then set -- $P; adb shell input tap $((($1+$3)/2)) $((($2+$4)/2)); return 0; fi
    sleep 2
  done; return 1
}
node tools/smoke.mjs drive1 || R=1; sleep 4; adb exec-out screencap -p > shots/5-kiezen.png
tik save || { echo "FOUT: knop Opslaan van Android niet gevonden"; adb shell cat /sdcard/w.xml | head -c 3000; R=1; }
node tools/smoke.mjs drive2 || R=1
F=$(adb shell "find /storage/emulated/0/ -name 'kamerplan*.json' 2>/dev/null" | tr -d '\r' | grep -v /Kamerplan/ | head -1); echo "bestand: $F"
if [ -n "$F" ]; then
  adb shell cat "$F" > /tmp/k.json
  node -e 'const f=require("fs"),d=JSON.parse(f.readFileSync("/tmp/k.json"));const r=JSON.parse(JSON.stringify(d.rooms[0]));r.id="toestel2";r.name="Van toestel 2";d.rooms.push(r);d.seen=[...(d.seen||[]),d.v];d.v="toestel2v";f.writeFileSync("/tmp/k.json",JSON.stringify(d))'
  adb push /tmp/k.json /sdcard/k.json >/dev/null; adb shell "cat /sdcard/k.json > '$F'"
  node tools/smoke.mjs drive3 || R=1
else echo "FOUT: het gekozen bestand bestaat niet"; R=1; fi
echo "Foto delen:"
node tools/smoke.mjs foto || R=1
sleep 3; adb exec-out screencap -p > shots/6-delen.png
adb shell dumpsys activity activities | grep -iE "ResumedActivity" | tee shots/deel.txt
grep -qiE "chooser|resolver|intentresolver" shots/deel.txt || { echo "FOUT: het deelvenster ging niet open"; R=1; }
adb shell ls /sdcard/Download/Kamerplan | grep -q 'voor-foto' || { echo "FOUT: beeld voor de foto niet bewaard"; R=1; }
adb shell input keyevent KEYCODE_BACK; sleep 2
echo "Kamer uit foto's:"
node tools/smoke.mjs ai || R=1
sleep 1; adb exec-out screencap -p > shots/7-kamer.png
echo "Prijzen en stappen:"
node tools/smoke.mjs prijzen || R=1
adb exec-out screencap -p > shots/9-stappen.png
echo "Tabletweergave:"
adb shell wm size 1280x800; adb shell wm density 160; sleep 5
node tools/smoke.mjs tablet || R=1
adb exec-out screencap -p > shots/12-tablet.png
adb shell wm size reset; adb shell wm density reset; sleep 5
node tools/smoke.mjs telefoon || R=1
echo "Claude met een sleutel:"
node tools/smoke.mjs claude || R=1
echo "Antwoord delen met de app:"
DEEL='{"hoogte":250,"muren":[{"letter":"A","lengte":400,"hoek":"rechts"},{"letter":"B","lengte":300,"hoek":"rechts"},{"letter":"C","lengte":400,"hoek":"rechts"},{"letter":"D","lengte":300,"hoek":"rechts"}],"op_de_muur":[],"meubels":[]}'
deel() { adb shell "am start -W -a android.intent.action.SEND -t text/plain -n be.kamerplan.app/.MainActivity --es android.intent.extra.TEXT '$DEEL'" >/dev/null; sleep "$1"; }
deel 2; node tools/smoke.mjs gedeeld || R=1
adb shell am force-stop be.kamerplan.app; sleep 1; deel 10
PID=$(adb shell pidof be.kamerplan.app | tr -d '\r'); adb forward tcp:9222 "localabstract:webview_devtools_remote_$PID"
adb exec-out screencap -p > shots/10-gedeeld.png; node tools/smoke.mjs gedeeld || R=1
node tools/smoke.mjs claude2 || R=1
echo "Camera zonder AR-dienst:"
adb shell pm grant be.kamerplan.app android.permission.CAMERA; node tools/smoke.mjs ar || R=1; sleep 6; adb exec-out screencap -p > shots/8-camera.png; adb logcat -d | grep -E "KamerAR" | tail -5
adb shell pidof be.kamerplan.app >/dev/null || { echo "FOUT: de app sloot af bij het meten met de camera"; R=1; }
adb shell am start -W -n be.kamerplan.app/.MainActivity >/dev/null; sleep 2
echo "Foto voor een kleur:"
node tools/smoke.mjs kleur || R=1; sleep 6; adb exec-out screencap -p > shots/11-camera-app.png
adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity" | tee shots/camera.txt
grep -qi "camera" shots/camera.txt || { echo "FOUT: de camera-app ging niet open"; R=1; }
adb shell input keyevent KEYCODE_BACK; sleep 2
adb shell am force-stop com.android.vending 2>/dev/null || true; adb shell am start -W -n be.kamerplan.app/.MainActivity >/dev/null; sleep 3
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
