#!/usr/bin/env bash
# Stops the local redroid container cleanly, preserving /var/tmp/redroid-anitupi-data.
set -euo pipefail

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"

adb disconnect localhost:15555 >/dev/null 2>&1 || true
if docker ps --format '{{.Names}}' | grep -qx 'anitupi-redroid-test'; then
  docker stop -t 20 anitupi-redroid-test >/dev/null
fi
echo "Redroid parado. Dados preservados em /var/tmp/redroid-anitupi-data."
