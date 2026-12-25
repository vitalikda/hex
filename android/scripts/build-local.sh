#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'HELP'
Usage: build-local.sh [--output DIR] [--install]

Run the Android unit tests and build the signed debug APK from this checkout.
  --output DIR  Copy the APK to DIR/hex-android.apk after the build succeeds.
  --install     Update a connected phone or emulator using adb install -r.
                Set ANDROID_SERIAL if more than one device is connected.

Uses JDK 21 and the existing Gradle debug signing key. On macOS it detects
JDK 21 if the current Java is older or newer. Set ANDROID_HOME to select an SDK.
HELP
}

fail() {
  printf '%s\n' "$*" >&2
  exit 1
}

output_dir=
install=false
while (( $# )); do
  case "$1" in
    --output)
      [[ -n "${2:-}" && "$2" != --* ]] || fail "--output requires a directory"
      output_dir=$2
      shift 2
      ;;
    --install)
      install=true
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      fail "Unknown argument: $1. Run with --help for usage."
      ;;
  esac
done

android_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
apk="$android_dir/app/build/outputs/apk/debug/app-debug.apk"

java=java
if [[ -n "${JAVA_HOME:-}" ]]; then
  java="$JAVA_HOME/bin/java"
fi
java_version=$("$java" -version 2>&1) || java_version=
if [[ "$java_version" != *'version "21.'* ]]; then
  [[ -x /usr/libexec/java_home ]] ||
    fail "JDK 21 is required. Set JAVA_HOME to its location."
  JAVA_HOME=$(/usr/libexec/java_home -F -v 21 2>/dev/null) ||
    fail "JDK 21 is required. Install it or set JAVA_HOME to its location."
  export JAVA_HOME
fi

if [[ -z "${ANDROID_HOME:-}" && -z "${ANDROID_SDK_ROOT:-}" && -d "$HOME/Library/Android/sdk" ]]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi

"$android_dir/gradlew" -p "$android_dir" :app:testDebugUnitTest :app:assembleDebug
[[ -s "$apk" ]] || fail "Gradle did not produce $apk"
printf 'Built %s\n' "$apk"

if [[ -n "$output_dir" ]]; then
  mkdir -p -- "$output_dir"
  [[ ! -d "$output_dir/hex-android.apk" ]] || fail "Output path is a directory: $output_dir/hex-android.apk"
  staged_apk=$(mktemp "$output_dir/.hex-android.XXXXXX")
  trap 'rm -f -- "$staged_apk"' EXIT
  cp -- "$apk" "$staged_apk"
  mv -f -- "$staged_apk" "$output_dir/hex-android.apk"
  printf 'Copied to %s/hex-android.apk\n' "$output_dir"
fi

if $install; then
  sdk_dir=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
  adb=adb
  if [[ -n "$sdk_dir" && -x "$sdk_dir/platform-tools/adb" ]]; then
    adb="$sdk_dir/platform-tools/adb"
  fi
  command -v "$adb" >/dev/null || fail "adb is missing. Install Android SDK Platform-Tools or set ANDROID_HOME."
  "$adb" install -r "$apk"
fi
