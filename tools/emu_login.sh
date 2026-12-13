#!/usr/bin/env bash
# Logs the emulator app in against the mock Xtream server (10.0.2.2:8080, test/test) through the phone-entry screen,
# exactly like a phone would. Usage: tools/emu_login.sh   (app must be on its login screen)
set -euo pipefail
ADB="${ADB:-$HOME/Library/Android/sdk/platform-tools/adb -s emulator-5554}"
$ADB shell am force-stop com.tntv.app
$ADB shell am start -n com.tntv.app/com.borealis.tv.MainActivity >/dev/null
sleep 4
for _ in 1 2 3 4; do $ADB shell input keyevent KEYCODE_DPAD_DOWN; sleep 0.4; done   # down to "Envoyer depuis le téléphone"
$ADB shell input keyevent KEYCODE_DPAD_CENTER; sleep 2.5
$ADB shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1
CODE=$($ADB shell cat /sdcard/u.xml | grep -o 'text="[0-9 ]\{4,8\}"' | grep -o '[0-9]' | tr -d '\n')
PORT=$($ADB shell cat /sdcard/u.xml | grep -o 'text="http://[0-9.]*:[0-9]*"' | grep -o '[0-9]*"$' | tr -d '"')
$ADB forward tcp:"${PORT}" tcp:"${PORT}" >/dev/null
curl -s -m 30 -o /dev/null -w "phone entry -> HTTP %{http_code}\n" --data-urlencode "code=$CODE" \
  --data-urlencode "server=10.0.2.2:8080" --data-urlencode "user=test" --data-urlencode "pass=test" "http://127.0.0.1:${PORT}/xtream"
$ADB forward --remove tcp:"${PORT}"
sleep 6
