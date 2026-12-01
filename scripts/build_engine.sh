#!/usr/bin/env bash
# Builds libakkhor.so for the app from an engine checkout (docs/phases/A1.md).
# The CI cache key hashes this file: change it and the libraries are rebuilt.
#
# Usage: build_engine.sh ENGINE_DIR OUT_DIR
# Needs stable Rust with the three Android targets and an NDK in
# ANDROID_NDK_HOME (or ANDROID_NDK_LATEST_HOME on a GitHub runner).
set -euo pipefail

src=$(cd "$1" && pwd)
mkdir -p "$2"
out=$(cd "$2" && pwd)

export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-${ANDROID_NDK_LATEST_HOME:-}}"
if [ -z "$ANDROID_NDK_HOME" ]; then
  echo "No NDK: set ANDROID_NDK_HOME" >&2
  exit 1
fi

command -v cargo-ndk >/dev/null || cargo install cargo-ndk --locked

cd "$src"
# Native.version() names the commit the library is built from. The
# engine's build script reads GITHUB_SHA, which on CI is the app's commit,
# so set it to the engine's own.
GITHUB_SHA=$(git rev-parse HEAD)
export GITHUB_SHA

# Every format the engine has (its default features), API 26 like the app.
cargo ndk -t arm64-v8a -t armeabi-v7a -t x86_64 -P 26 -o "$out" \
  build --release --locked -p akkhor-android

for abi in arm64-v8a armeabi-v7a x86_64; do
  test -s "$out/$abi/libakkhor.so" || { echo "missing $abi/libakkhor.so" >&2; exit 1; }
done
ls -l "$out"/*/libakkhor.so
