#!/data/data/com.termux/files/usr/bin/bash
# Сборка APK: Rust-ядро + Gradle.
set -euo pipefail

ROOT=~/grokbot
bash "$ROOT/tools/build-rust.sh"

if [ ! -d "$ROOT/tools/sdk/platforms/android-36" ]; then
    bash "$ROOT/tools/setup-sdk.sh"
fi

echo "== gradle assembleDebug"
cd "$ROOT/android"
gradle assembleDebug --console=plain -x lint "$@"

APK=$ROOT/android/app/build/outputs/apk/debug/app-debug.apk
echo "== APK: $APK"
ls -la "$APK"