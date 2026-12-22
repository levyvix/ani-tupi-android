#!/usr/bin/env bash
# Full local/CI verification: Kotlin lint + unit tests + debug APK.
set -euo pipefail

cd "$(dirname "$0")/.."
./scripts/gradlew.sh :app:ktlintCheck :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --console=plain "$@"
