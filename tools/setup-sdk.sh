#!/data/data/com.termux/files/usr/bin/bash
# Создаёт минимальный Android SDK из Termux-компонентов:
#   platforms/android-36/android.jar  (framework-классы из Robolectric android-all)
#   build-tools/36.0.0/{aapt2,d8,apksigner,aidl} -> симлинки на Termux-бинари
set -euo pipefail

ROOT=~/grokbot
SDK=$ROOT/tools/sdk
BT=$SDK/build-tools/36.0.0
PLAT=$SDK/platforms/android-36

mkdir -p "$BT" "$PLAT"

JAR=$PLAT/android.jar
if [ ! -s "$JAR" ]; then
    echo "== downloading android.jar (robolectric android-all, API 36)"
    V=16-robolectric-13921718-2
    curl -fL --retry 3 -o "$JAR" \
        "https://repo1.maven.org/maven2/org/robolectric/android-all/$V/android-all-$V.jar"
fi

for t in aapt2 d8 apksigner aidl; do
    if [ -x "$PREFIX/bin/$t" ]; then
        ln -sf "$PREFIX/bin/$t" "$BT/$t"
    else
        echo "WARN: Termux binary '$t' not found"
    fi
done

# AGP проверяет принятие лицензий SDK — эмулируем принятые лицензии
mkdir -p "$SDK/licenses"
printf '\n8933bad161af4178b1185d1a37fbf41ea5269c55\nd56f5187479451eabf01fb78af6df3fd5a1c6f64\n24333f8a63b6825ea9c5514f83c2829b004d1fee\n' \
    > "$SDK/licenses/android-sdk-license"
printf '\n50475b29c66b86f90eee39bbf1a8d6cc98a67f24\n' \
    > "$SDK/licenses/android-sdk-preview-license"

# package.xml платформы (AGP считает платформу установленной)
cat > "$PLAT/package.xml" <<'XML'
<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<ns2:repository xmlns:ns2="http://schemas.android.com/repository/android/common/01"
    xmlns:ns3="http://schemas.android.com/repository/android/common/02"
    xmlns:ns4="http://schemas.android.com/repository/android/generic/01"
    xmlns:ns5="http://schemas.android.com/repository/android/generic/02">
  <license id="android-sdk-license" type="text"/>
  <localPackage path="platforms;android-36" obsolete="false">
    <type-details xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
        xsi:type="ns5:platformDetailsType" api-level="36" codename="16"/>
    <revision><major>2</major></revision>
    <display-name>Android SDK Platform 36</display-name>
    <uses-license ref="android-sdk-license"/>
  </localPackage>
</ns2:repository>
XML

echo "SDK ready at $SDK"
ls -la "$BT" | tail -5
ls -la "$PLAT"