#!/usr/bin/env bash
# Builds the debug APK, installs it on the running emulator/device and opens the app.
set -euo pipefail

cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/share/jdk/jdk-17.0.21.1+2}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/platform-tools:$JAVA_HOME/bin:$PATH"

./gradlew :app:assembleDebug --console=plain -q
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am force-stop dev.levyvix.anitupi
adb shell am start -n dev.levyvix.anitupi/.MainActivity >/dev/null
echo "Instalado e aberto."
