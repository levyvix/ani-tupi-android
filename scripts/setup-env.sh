#!/usr/bin/env bash
# Bootstraps JDK 17, Android SDK, emulator and the AniTupi AVD (no sudo required).
set -euo pipefail

JDK_VERSION="17.0.21.1+2"
JDK_DIR="$HOME/.local/share/jdk/jdk-$JDK_VERSION"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"

if [ ! -x "$JDK_DIR/bin/java" ]; then
  echo "Baixando JDK 17 (Temurin)..."
  mkdir -p "$HOME/.local/share/jdk"
  cd "$HOME/.local/share/jdk"
  curl -sL https://api.adoptium.net/v3/binary/latest/17/ga/linux/x64/jdk/hotspot/normal/eclipse -o jdk17.tar.gz
  tar xzf jdk17.tar.gz
  rm -f jdk17.tar.gz
fi
export JAVA_HOME="$JDK_DIR"
export PATH="$JAVA_HOME/bin:$PATH"

if [ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]; then
  echo "Baixando Android command-line tools..."
  mkdir -p "$ANDROID_HOME/cmdline-tools"
  cd /tmp
  curl -sLo cmdline-tools.zip https://dl.google.com/android/repository/commandlinetools-linux-13114758_latest.zip
  unzip -q -o cmdline-tools.zip -d "$ANDROID_HOME/cmdline-tools"
  mv "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
  rm -f cmdline-tools.zip
fi

yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --licenses >/dev/null 2>&1 || true
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" \
  "platform-tools" "emulator" "platforms;android-37.1" "build-tools;37.0.0" \
  "platforms;android-36" "build-tools;36.0.0" \
  "system-images;android-36;google_apis;x86_64"

if ! "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" list avd 2>/dev/null | grep -q "AniTupi"; then
  echo no | "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd \
    -n AniTupi -k "system-images;android-36;google_apis;x86_64" -d pixel_7 --force
  cat >> "$HOME/.android/avd/AniTupi.avd/config.ini" <<'EOF'
hw.ramSize=4096
hw.keyboard=yes
EOF
fi

echo "Ambiente pronto. Use ./scripts/run-emulator.sh e ./scripts/build-install.sh."
