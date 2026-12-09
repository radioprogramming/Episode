#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
export ANDROID_HOME="${ANDROID_HOME:-$PWD/.toolchain/android-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
SDKMANAGER="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$SDKMANAGER" ]]; then
    mkdir -p "$ANDROID_HOME/cmdline-tools" .toolchain
    zip="$PWD/.toolchain/android-commandline-tools.zip"
    curl --fail --location --retry 3 https://dl.google.com/android/repository/commandlinetools-linux-11076708_latest.zip -o "$zip"
    echo "2d2d50857e4eb553af5a6dc3ad507a17adf43d115264b1afc116f95c92e5e258  $zip" | sha256sum --check
    tmp=$(mktemp -d)
    trap 'rm -rf "$tmp"' EXIT
    unzip -q "$zip" -d "$tmp"
    mv "$tmp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
fi
# Review and accept Google's SDK licences interactively.
"$SDKMANAGER" --sdk_root="$ANDROID_HOME" --licenses
"$SDKMANAGER" --sdk_root="$ANDROID_HOME" 'platforms;android-35' 'build-tools;35.0.0' 'platform-tools'
bash ./gradlew --no-daemon :app:assembleRelease
mkdir -p artifacts
cp app/build/outputs/apk/release/app-release.apk artifacts/episode.apk
printf '\nAPK: %s/artifacts/episode.apk\n' "$PWD"
stat --printf='Size: %s bytes\n' artifacts/episode.apk
sha256sum artifacts/episode.apk
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose artifacts/episode.apk
