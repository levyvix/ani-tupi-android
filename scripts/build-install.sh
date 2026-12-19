#!/usr/bin/env bash
# Builds the debug APK, installs it on the running emulator/device and opens the app.
set -euo pipefail

cd "$(dirname "$0")/.."
export JAVA_HOME="${JAVA_HOME:-$HOME/.local/share/jdk/jdk-17.0.21.1+2}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/platform-tools:$JAVA_HOME/bin:$PATH"

LOCAL_KEYSTORE="${RELEASE_KEYSTORE_PATH:-$HOME/.local/share/ani-tupi-android/release.jks}"
LOCAL_PASSWORD_FILE="$HOME/.local/share/ani-tupi-android/release-password.txt"
if [[ -f "$LOCAL_KEYSTORE" && -f "$LOCAL_PASSWORD_FILE" ]]; then
  export RELEASE_KEYSTORE_PATH="$LOCAL_KEYSTORE"
  export RELEASE_STORE_PASSWORD="${RELEASE_STORE_PASSWORD:-$(<"$LOCAL_PASSWORD_FILE")}"
  export RELEASE_KEY_ALIAS="${RELEASE_KEY_ALIAS:-anitupi}"
  export RELEASE_KEY_PASSWORD="${RELEASE_KEY_PASSWORD:-$RELEASE_STORE_PASSWORD}"
  ./gradlew :app:assemblePreview --console=plain -q
  APK="app/build/outputs/apk/preview/app-preview.apk"
else
  echo "Aviso: chave de release local não encontrada; instalando build debug (não atualiza por cima da release)." >&2
  ./gradlew :app:assembleDebug --console=plain -q
  APK="app/build/outputs/apk/debug/app-debug.apk"
fi
adb install -r "$APK"
adb shell am force-stop dev.levyvix.anitupi
adb shell am start -n dev.levyvix.anitupi/.MainActivity >/dev/null
echo "Instalado e aberto."
