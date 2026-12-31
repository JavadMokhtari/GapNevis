#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
# Signs the release APK into dist/. Android refuses to install an unsigned APK ("App not installed").
# With KEYSTORE_BASE64, KEYSTORE_PASSWORD, KEY_ALIAS (and optionally KEY_PASSWORD) set, your key is
# used. Without them a throwaway key is used and the file name says TEST: never publish that one.
set -euo pipefail
cd "$(dirname "$0")/.."
# build-tools 34.0.0 on purpose: F-Droid cannot verify signatures made by 35 and later.
tools="$ANDROID_HOME/build-tools/34.0.0"
[ -x "$tools/apksigner" ] || yes | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" "build-tools;34.0.0" >/dev/null || true
version=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts | head -1)
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p dist
if [ -n "${KEYSTORE_BASE64:-}" ]; then
  printf '%s' "$KEYSTORE_BASE64" | base64 -d > "$work/release.jks"
  : "${KEYSTORE_PASSWORD:?}" "${KEY_ALIAS:?}"
  export KEY_PASSWORD="${KEY_PASSWORD:-$KEYSTORE_PASSWORD}"
  out="dist/dictation-$version.apk"
else
  export KEYSTORE_PASSWORD=throwaway KEY_PASSWORD=throwaway KEY_ALIAS=test
  keytool -genkeypair -keystore "$work/release.jks" -storepass:env KEYSTORE_PASSWORD -keypass:env KEY_PASSWORD \
    -alias test -keyalg RSA -keysize 2048 -validity 30 -dname CN=throwaway
  out="dist/dictation-$version-TEST-SIGNED.apk"
  echo "::warning::No release key secrets: signed with a throwaway key. Uninstall it before installing another build."
fi
"$tools/apksigner" sign --ks "$work/release.jks" --ks-key-alias "$KEY_ALIAS" \
  --ks-pass env:KEYSTORE_PASSWORD --key-pass env:KEY_PASSWORD --out "$out" "$unsigned"
rm -f "$out.idsig"
"$tools/apksigner" verify --print-certs "$out" | grep -i 'SHA-256'
(cd dist && sha256sum "$(basename "$out")" > "$(basename "$out").sha256")
