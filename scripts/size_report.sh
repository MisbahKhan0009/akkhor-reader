#!/usr/bin/env bash
# Markdown size table of every APK and of the arm64 engine library, for the
# CI job summary. Run from the repository root after assembling.
set -euo pipefail
shopt -s nullglob

mb() { awk -v b="$1" 'BEGIN { printf "%.2f MB", b / 1048576 }'; }

echo "### Sizes"
echo
echo "| File | Size | Bytes |"
echo "|---|---|---|"
for apk in app/build/outputs/apk/release/*.apk app/build/outputs/apk/debug/*.apk; do
  b=$(stat -c %s "$apk")
  echo "| \`$(basename "$apk")\` | $(mb "$b") | $b |"
done
so=engine/src/main/jniLibs/arm64-v8a/libakkhor.so
if [ -f "$so" ]; then
  b=$(stat -c %s "$so")
  echo "| \`libakkhor.so\` (arm64-v8a, uncompressed) | $(mb "$b") | $b |"
fi
echo
echo "Target: the arm64 release APK under 12 MB (docs/PLAN.md, section 6)."
arm64=app/build/outputs/apk/release/app-arm64-v8a-release.apk
if [ -f "$arm64" ] && [ "$(stat -c %s "$arm64")" -gt $((12 * 1048576)) ]; then
  echo
  echo "**The arm64 release APK is over 12 MB.**"
  exit 1
fi
