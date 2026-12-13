#!/data/data/com.termux/files/usr/bin/bash
# Сборка Rust-ядра -> .so в jniLibs + генерация Kotlin-биндингов UniFFI.
set -euo pipefail

ROOT=~/grokbot
JNI=$ROOT/android/app/src/main/jniLibs/arm64-v8a
mkdir -p "$JNI"

echo "== cargo build (aarch64-linux-android, Termux native)"
cd "$ROOT/core"
cargo build --release

echo "== copy libgrokbot_core.so"
cp -f target/release/libgrokbot_core.so "$JNI/libgrokbot_core.so"

echo "== uniffi bindings (kotlin)"
cd "$ROOT/tools/uniffi-gen"
cargo build --release
./target/release/uniffi-gen "$ROOT/core/target/release/libgrokbot_core.so" \
    "$ROOT/android/app/src/main/java"

echo "OK: $JNI/libgrokbot_core.so"