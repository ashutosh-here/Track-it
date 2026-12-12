#!/bin/bash
# Checks an APK file the way a phone's installer would, with the SDK's own tools.
# usage: scripts/check_apk.sh path/to/app.apk
set -u
APK="$1"
BT=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
echo "== build-tools $(basename "$BT")"
echo "== apksigner verify"
"$BT/apksigner" verify --verbose --print-certs "$APK"; SIG=$?
echo "== aapt2 dump badging"
"$BT/aapt2" dump badging "$APK" | grep -E "^(package|sdkVersion|targetSdkVersion|application-debuggable|testOnly|native-code|launchable)" ; BADGE=${PIPESTATUS[0]}
"$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" | grep -i testOnly && { echo "testOnly is set"; TO=1; } || TO=0
echo "== zipalign 4 KB and 16 KB pages"
"$BT/zipalign" -c -P 16 4 "$APK" && echo "zipalign ok (16 KB)"; ZA=$?
echo "== result sig=$SIG badging=$BADGE testOnly=$TO zipalign=$ZA"
[ $SIG -eq 0 ] && [ $BADGE -eq 0 ] && [ $TO -eq 0 ] && [ $ZA -eq 0 ]
