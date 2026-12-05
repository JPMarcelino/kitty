#!/usr/bin/env bash
# Build and publish a GitHub release; installed apps see it as "Update available".
#   ./publish.sh "what changed"
# Bump versionCode and versionName in app/build.gradle.kts first.
set -euo pipefail
cd "$(dirname "$0")"
./build.sh
NAME=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts)
git -C .. diff --quiet HEAD || { echo "Commit first" >&2; exit 1; }
gh release create "v$NAME" artifacts/Kitty.apk --repo JPMarcelino/kitty --title "Kitty $NAME" --notes "${1:-Kitty $NAME}"
echo "Published v$NAME: https://github.com/JPMarcelino/kitty/releases/latest/download/Kitty.apk"
