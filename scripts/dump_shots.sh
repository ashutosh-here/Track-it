#!/usr/bin/env bash
# Prints every device screenshot into the job log as a small JPEG in base64, so the pictures can be looked at
# without downloading the artifact. Each one sits between "==SHOT name" and "==END" lines.
set -u
dir="${1:-device-out}"
if ! command -v convert >/dev/null 2>&1; then sudo apt-get install -y -qq imagemagick >/dev/null 2>&1 || true; fi
tmp="$(mktemp -d)"
find "$dir" -name '*.png' | sort | while read -r f; do
  name="$(basename "$f" .png)"
  convert "$f" -resize 540x -quality 62 "$tmp/$name.jpg" 2>/dev/null || continue
  echo "==SHOT $name"
  base64 -w 120 "$tmp/$name.jpg"
  echo "==END"
done
echo "==SHOTS DONE"
