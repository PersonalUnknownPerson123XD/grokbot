# Сборка GrokBot в Termux (Android/aarch64)

Всё собирается **на устройстве**: Rust-ядро (`.so`) + Gradle/AGP + APK.

## Требования (Termux)

```
pkg install rust rust-std-aarch64-linux-android gradle kotlin openjdk-17 \
           aapt2 d8 apksigner aidl ndk-multilib ndk-sysroot proot git curl jq python
```

- **Rust** компилируется в нативную цель `aarch64-linux-android` (Termux = Android,
  поэтому `cargo build --release` сразу даёт `.so` для arm64).
- **AGP 9.5.3 + Gradle 9.6**, `compileSdk = 37` + `compileSdkMinor = 2` (Android 17 QPR2 —
  так требуют свежие AndroidX/Compose). SDK-компоненты AGP доставляет сам (лицензии
  принимаются автоматически — `tools/setup-sdk.sh` больше не нужен).
- **UniFFI 0.29**: `strip = "debuginfo"` в release-профиле (иначе биндинги не
  генерируются — metadata читается из `.symtab`). Генератор биндингов —
  `tools/uniffi-gen` (library-mode `find_components`).

## aapt2: почему proot+Alpine

AGP тянет `aapt2` из Google Maven — это musl static-PIE бинарь, который
**не запускается под Android/bionic** (`TLS segment underaligned`, далее segfault
у musl-loader: static-PIE + NEEDED конфликт). Решение:

- `tools/alpine/` — Alpine minirootfs (настоящая musl-среда);
- `tools/bin/aapt2` — враппер: `proot -R alpine ... /lib/ld-musl-aarch64.so.1 ... aapt2 "$@"`;
- `android/gradle.properties`: `android.aapt2FromMavenOverride=<путь к врапперу>`.
- Терmux-овский `aapt2` (2.19) не подходит: не умеет современный платформенный
  `resources.arsc` (мультипакетный фреймворк API 36/37, чанк `0x206`).

## Команды

```bash
tools/build-rust.sh     # cargo build + копирование .so в jniLibs + генерация Kotlin-биндингов
tools/build-apk.sh      # rust + gradle assembleDebug
GITHUB_PAT=... tools/push.sh "feat(core): ..."   # коммит + пуш (conventional commits)
```

Результат: `android/app/build/outputs/apk/debug/app-debug.apk` (копируется в
`/sdcard/Download/grok/` для установки).

## Грабли (уже решённые)

| Проблема | Решение |
|---|---|
| `org.jetbrains.kotlin.android` больше не нужен | убран из плагинов (Kotlin встроен в AGP 9) |
| AndroidX требует compileSdk 37.1+ | `compileSdk = 37; compileSdkMinor = 2` |
| Лицензии SDK | `tools/setup-sdk.sh` пишет `licenses/*` + `package.xml` (вариант с ns5) |
| JNA + kotlinx-coroutines | зависимости добавлены (UniFFI-код их требует) |
| `.so` не попал в APK | `build-rust.sh` копирует в `app/src/main/jniLibs/arm64-v8a/` |