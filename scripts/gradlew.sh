#!/usr/bin/env bash
# Runs Gradle with the local JDK/Android SDK defaults when the caller hasn't set them.
set -euo pipefail

cd "$(dirname "$0")/.."

if [ -z "${JAVA_HOME:-}" ] && [ -x "$HOME/.local/share/jdk/jdk-17.0.21.1+2/bin/java" ]; then
  export JAVA_HOME="$HOME/.local/share/jdk/jdk-17.0.21.1+2"
fi
if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi
if [ -z "${ANDROID_HOME:-}" ] && [ -d "$HOME/Android/Sdk" ]; then
  export ANDROID_HOME="$HOME/Android/Sdk"
fi
if [ -n "${ANDROID_HOME:-}" ]; then
  export PATH="$ANDROID_HOME/platform-tools:$PATH"
fi

exec ./gradlew "$@"
