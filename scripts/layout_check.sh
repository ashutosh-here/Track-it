#!/usr/bin/env bash
# Round 3 layout check: runs LayoutAuditTest at two screen widths (411 and 360 dp) and two font sizes (1.0 and 1.3)
# on the emulator, and collects each run's report. Exits non-zero if any run found a problem.
set -u
out="${1:-device-out}"
mkdir -p "$out/layout"
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >/dev/null
fail=0
adb shell rm -rf /sdcard/Download/trackit-shots
for cfg in 411-1.0 411-1.3 360-1.0 360-1.3; do
  w=${cfg%-*}; f=${cfg#*-}
  # The Pixel 6 screen is 1080 px wide: 420 dpi gives 411 dp, 480 dpi gives 360 dp.
  if [ "$w" = 360 ]; then adb shell wm density 480; else adb shell wm density 420; fi
  adb shell settings put system font_scale "$f"
  sleep 3
  adb shell am force-stop app.trackit || true
  adb shell am instrument -w -r -e class app.trackit.layout.LayoutAuditTest -e cfg "$cfg" \
    app.trackit.test/androidx.test.runner.AndroidJUnitRunner > "$out/layout/instrument-$cfg.txt" 2>&1
  adb shell cat "/sdcard/Download/trackit-shots/layout-$cfg.txt" > "$out/layout/layout-$cfg.txt" 2>/dev/null || true
  echo "===== $cfg"; cat "$out/layout/layout-$cfg.txt" || true
  if ! grep -q "OK (1 test)" "$out/layout/instrument-$cfg.txt"; then
    echo "Layout check failed at $cfg"; grep -E "FAILURES|Error|Exception|at app.trackit" "$out/layout/instrument-$cfg.txt" | head -20
    fail=1
  fi
done
adb shell wm density reset
adb shell settings put system font_scale 1.0
adb pull /sdcard/Download/trackit-shots "$out/layout/shots" >/dev/null 2>&1 || true
exit $fail
