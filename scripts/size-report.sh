#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Run after ./gradlew assembleRelease. In GitHub Actions the sizes also go on the run's summary page.
set -euo pipefail
cd "$(dirname "$0")/.."
report() {
  for apk in app/build/outputs/apk/release/*.apk; do
    echo "APK: $(stat -c %s "$apk") bytes  $apk"
    unzip -l "$apk" | awk '$4 ~ /\.(so|onnx|dex)$/ { printf "  %9d  %s\n", $1, $4 }'
  done
}
out=$(report)
echo "$out"
[ -z "${GITHUB_STEP_SUMMARY:-}" ] || echo "$out" | sed 's/^/    /' >> "$GITHUB_STEP_SUMMARY"
