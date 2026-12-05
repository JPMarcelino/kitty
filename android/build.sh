#!/usr/bin/env bash
# Build Kitty: unit tests + signed release -> artifacts/Kitty.apk
# Needs ~/keystores/kitty.properties (signing, never regenerate) and android/firebase.properties
# (Firebase client config; kept out of git, see README).
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/android-sdk}"
BT="$SDK/build-tools/36.0.0"
[ -f local.properties ] || echo "sdk.dir=$SDK" > local.properties
[ -f firebase.properties ] || { echo "Missing android/firebase.properties" >&2; exit 1; }
[ -f "${KITTY_SIGNING_PROPERTIES:-$HOME/keystores/kitty.properties}" ] || { echo "Missing signing properties" >&2; exit 1; }
mkdir -p artifacts
./gradlew :app:testDebugUnitTest :app:assembleRelease --console=plain -q
cp app/build/outputs/apk/release/app-release.apk artifacts/Kitty.apk
"$BT/apksigner" verify --print-certs artifacts/Kitty.apk | grep -E 'SHA-1 digest'
"$BT/aapt2" dump badging artifacts/Kitty.apk | grep -E "^package:"
ls -lh artifacts/Kitty.apk
