#!/usr/bin/env bash
# Builds disposable debug APKs; device runs require a single disposable emulator.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
DEVICE=false
NETWORK=false
usage() {
  cat <<'HELP'
Usage: bash scripts/run-community-qa.sh [--device] [--network]

No flags: compile the native core, JVM tests and an arm64-v8a beta APK.
--device: also build x86_64 and run community instrumentation on ONE disposable
          API26+ emulator. Android Test Orchestrator clears test-app data.
--network: requires --device; also creates TWO disposable profiles on
           ci-chatmail.testrun.org and tests actual grant/renewal/withdrawal
           delivery. Removes local profiles and keys, NOT remote relay accounts.

Requires Java21, Android SDK platform37, the project's Gradle dependencies,
NDK (ANDROID_NDK_ROOT), Rust/rustup, Node, Python3, and adb for --device.
Never use a real phone or your everyday beta installation for this test.
Outputs: build/community-qa/ (APKs, checksums and reports). No release signing.
HELP
}
for arg in "$@"; do
  case "$arg" in
    --device) DEVICE=true ;;
    --network) NETWORK=true ;;
    --help|-h) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
  esac
done
if $NETWORK && ! $DEVICE; then echo '--network requires --device' >&2; exit 2; fi
for cmd in java python3 node rustup; do
  command -v "$cmd" >/dev/null || { echo "Missing tool: $cmd" >&2; exit 2; }
done
: "${ANDROID_HOME:?Set ANDROID_HOME to the Android SDK}"
: "${ANDROID_NDK_ROOT:?Set ANDROID_NDK_ROOT to the NDK}"
[ -d "$ANDROID_HOME/platforms/android-37" ] || { echo 'Android SDK platform37 is required' >&2; exit 2; }
[ -x "$ANDROID_NDK_ROOT/ndk-build" ] || { echo 'Invalid ANDROID_NDK_ROOT' >&2; exit 2; }
if $DEVICE; then
  command -v adb >/dev/null || { echo 'adb is required' >&2; exit 2; }
  mapfile -t devices < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
  [ "${#devices[@]}" -eq 1 ] || { echo 'Connect exactly one disposable emulator and no physical devices' >&2; exit 2; }
  export ANDROID_SERIAL="${devices[0]}"
  qemu="$(adb -s "$ANDROID_SERIAL" shell getprop ro.kernel.qemu | tr -d '\r')"
  [ "$qemu" = 1 ] || { echo 'Refusing to run destructive QA on a physical device' >&2; exit 2; }
  sdk="$(adb -s "$ANDROID_SERIAL" shell getprop ro.build.version.sdk | tr -d '\r')"
  [ "$sdk" -ge 26 ] || { echo 'API26+ emulator required' >&2; exit 2; }
  abis="$(adb -s "$ANDROID_SERIAL" shell getprop ro.product.cpu.abilist | tr -d '\r')"
  [[ ",$abis," == *,x86_64,* ]] || { echo 'x86_64 emulator required by this script' >&2; exit 2; }
fi
git submodule update --init --recursive
OUT="$ROOT/build/community-qa"
mkdir -p "$OUT/apk"
python3 -m unittest discover -s scripts/tests -v
node scripts/check-community-badge-vectors.mjs
./gradlew --no-daemon testFossDebugUnitTest --tests 'org.thoughtcrime.securesms.community.*'
scripts/install-toolchains.sh
scripts/ndk-make.sh arm64-v8a
./gradlew --no-daemon -PABI_FILTER=arm64-v8a assembleFossDebug
find build/outputs/apk/foss/debug -name '*arm64-v8a*.apk' -exec cp '{}' "$OUT/apk/" \;
compgen -G "$OUT/apk/*arm64-v8a*.apk" >/dev/null || { echo 'arm64 APK not produced' >&2; exit 1; }
if $DEVICE; then
  scripts/ndk-make.sh x86_64
  ./gradlew --no-daemon -PABI_FILTER=x86_64 -PnoMinify assembleFossDebug assembleFossDebugAndroidTest
  find build/outputs/apk/foss/debug -name '*x86_64*.apk' -exec cp '{}' "$OUT/apk/" \;
  ./gradlew --no-daemon -PABI_FILTER=x86_64 -PnoMinify \
    -Pandroid.testInstrumentationRunnerArguments.package=org.thoughtcrime.securesms.community \
    connectedFossDebugAndroidTest
  mkdir -p "$OUT/offline"
  cp -R build/reports/androidTests/connected "$OUT/offline/"
  if $NETWORK; then
    ./gradlew --no-daemon -PABI_FILTER=x86_64 -PnoMinify \
      -Pandroid.testInstrumentationRunnerArguments.class=org.thoughtcrime.securesms.community.CommunityNetworkE2eTest \
      -Pandroid.testInstrumentationRunnerArguments.communityNetworkE2e=true \
      connectedFossDebugAndroidTest
    mkdir -p "$OUT/network"
    cp -R build/reports/androidTests/connected "$OUT/network/"
  fi
fi
(cd "$OUT/apk" && sha256sum -- *.apk > SHA256SUMS)
echo "QA commands completed. Inspect APKs and reports in $OUT"
echo 'Debug beta APKs do not update release installations. A green build is not exhaustive verification.'
