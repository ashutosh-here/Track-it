#!/bin/bash
# Installs APK files on the running emulator the way a phone's file manager does (copy to the phone,
# then a package-installer session), starts the app and takes a screenshot.
# usage: scripts/install_check.sh outdir name=file.apk [name=file.apk ...]
set -u
OUT="$1"; shift; mkdir -p "$OUT"; FAIL=0
adb shell getprop ro.build.version.release | sed 's/^/Android /'
adb shell getconf PAGE_SIZE | sed 's/^/page size /'
for PAIR in "$@"; do
  NAME="${PAIR%%=*}"; APK="${PAIR#*=}"
  [ -f "$APK" ] || { echo "INSTALL $NAME: no file"; continue; }
  adb uninstall app.trackit >/dev/null 2>&1 || true
  adb logcat -c || true
  adb push "$APK" /data/local/tmp/check.apk >/dev/null
  R=$(adb shell pm install -r /data/local/tmp/check.apk 2>&1 | tr -d '\r')
  echo "INSTALL $NAME: $R"
  if [ "${R#Success}" = "$R" ]; then
    adb logcat -d | grep -i -E "PackageManager|PackageInstaller|apk|signature" | tail -40
    [ "$NAME" = new ] && FAIL=1
    continue
  fi
  adb shell monkey -p app.trackit -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 10
  PID=$(adb shell pidof app.trackit | tr -d '\r')
  echo "LAUNCH $NAME: ${PID:+running (pid $PID)}${PID:-not running}"
  adb exec-out screencap -p > "$OUT/$NAME-first-screen.png"
  adb logcat -d '*:E' | grep -i trackit | tail -20
  [ "$NAME" = new ] && [ -z "$PID" ] && FAIL=1
done
# Upgrade: the new file installed over the one published before, keeping its data, as on a phone that has it.
BEFORE=""; NEW=""
for PAIR in "$@"; do case "${PAIR%%=*}" in before) BEFORE="${PAIR#*=}";; new) NEW="${PAIR#*=}";; esac; done
if [ -f "$BEFORE" ] && [ -f "$NEW" ]; then
  adb uninstall app.trackit >/dev/null 2>&1 || true
  adb push "$BEFORE" /data/local/tmp/old.apk >/dev/null
  adb shell pm install /data/local/tmp/old.apk >/dev/null 2>&1
  adb shell monkey -p app.trackit -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 10
  adb shell am force-stop app.trackit
  adb logcat -c || true
  adb push "$NEW" /data/local/tmp/new.apk >/dev/null
  R=$(adb shell pm install -r /data/local/tmp/new.apk 2>&1 | tr -d '\r')
  echo "UPGRADE over the published file: $R"
  adb shell monkey -p app.trackit -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  sleep 10
  PID=$(adb shell pidof app.trackit | tr -d '\r')
  # Only this app's crashes count; other apps on the emulator (such as the keyboard) can crash on their own.
  adb logcat -d -b crash > "$OUT/upgrade-crash-buffer.txt" 2>/dev/null || true
  echo "crash buffer:"; cat "$OUT/upgrade-crash-buffer.txt" | head -40
  CRASH=$(grep -c "Process: app.trackit" "$OUT/upgrade-crash-buffer.txt" || true)
  echo "UPGRADE LAUNCH: ${PID:+running (pid $PID)}${PID:-not running}, crashes: $CRASH"
  adb exec-out screencap -p > "$OUT/upgrade-first-screen.png"
  { [ "${R#Success}" = "$R" ] || [ -z "$PID" ] || [ "$CRASH" != 0 ]; } && { adb logcat -d '*:E' | tail -30; FAIL=1; }
fi
exit $FAIL
