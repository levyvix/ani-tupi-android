#!/usr/bin/env bash
# Starts the AniTupi Android emulator and waits for it to boot.
set -euo pipefail

export JAVA_HOME="${JAVA_HOME:-$HOME/.local/share/jdk/jdk-17.0.21.1+2}"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$JAVA_HOME/bin:$PATH"

AVD="${AVD:-AniTupi}"
DISPLAY_VALUE="${DISPLAY:-:1}"

if adb devices | grep -q "emulator-.*device"; then
  echo "Emulador já está rodando."
else
  echo "Iniciando AVD $AVD..."
  DISPLAY="$DISPLAY_VALUE" QT_QPA_PLATFORM=xcb nohup "$ANDROID_HOME/emulator/emulator" \
    -avd "$AVD" -no-snapshot -no-boot-anim -gpu host -no-audio \
    -camera-back none -camera-front none -no-metrics -cores 3 -memory 3072 \
    > /tmp/opencode/emulator.log 2>&1 &
fi

adb wait-for-device
echo "Aguardando o boot terminar..."
for _ in $(seq 1 120); do
  if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
    break
  fi
  sleep 2
done
adb shell wm size
echo "Emulador pronto."
