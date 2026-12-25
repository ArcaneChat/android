#!/usr/bin/env bash
# Install-over test only on ONE disposable emulator. Never clear/uninstall/downgrade/re-sign.
set -euo pipefail
if [ "$#" -ne 3 ]; then
  echo 'Usage: bash scripts/test-community-apk-upgrade.sh baseline.apk candidate.apk candidate-test.apk' >&2
  exit 2
fi
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
for apk in "$@"; do [ -f "$apk" ] || { echo 'APK file missing' >&2; exit 2; }; done
mapfile -t devices < <(adb devices | awk 'NR>1 && $2=="device" {print $1}')
[ "${#devices[@]}" -eq 1 ] || { echo 'Exactly one disposable emulator required' >&2; exit 2; }
export ANDROID_SERIAL="${devices[0]}"
[ "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" = 1 ] || { echo 'Physical devices are not allowed' >&2; exit 2; }
sdk="$(adb shell getprop ro.build.version.sdk | tr -d '\r')"
[[ "$sdk" =~ ^[0-9]+$ ]] && [ "$sdk" -ge 26 ] || { echo 'API26+ required' >&2; exit 2; }
abis="$(adb shell getprop ro.product.cpu.abilist | tr -d '\r')"
IFS=',' read -ra supported_abis <<< "$abis"
abi_args=()
for abi in "${supported_abis[@]}"; do abi_args+=(--device-abi "$abi"); done
analyzer="${APKANALYZER:-$(command -v apkanalyzer)}"
signer="${APKSIGNER:-$(find "${ANDROID_HOME:?}/build-tools" -maxdepth 2 -type f -name apksigner | sort -V | tail -n 1)}"
[ -x "$signer" ] && [ -x "$analyzer" ] || { echo 'Android inspection tools required' >&2; exit 2; }
for apk in "$1" "$2"; do
  [ "$("$analyzer" manifest application-id "$apk")" = chat.delta.lite.beta ] || { echo 'Only Foss debug beta APKs permitted' >&2; exit 2; }
done
[ "$("$analyzer" manifest application-id "$3")" = chat.delta.lite.beta.test ] || { echo 'Unexpected instrumentation package' >&2; exit 2; }
OUT="${COMMUNITY_UPGRADE_RESULTS:-$ROOT/build/community-upgrade-results}"
mkdir -p "$OUT"
# Static mismatch aborts BEFORE modifying the emulator. The original signatures are preserved.
python3 scripts/check-apk-upgrade.py "$1" "$2" --apkanalyzer "$analyzer" --apksigner "$signer" \
  --device-sdk "$sdk" "${abi_args[@]}" > "$OUT/preflight.json"
phase() {
  local method="$1"
  adb shell am instrument -w -r -e communityUpgradeFixture true \
    -e class "org.thoughtcrime.securesms.community.CommunityUpgradeFixtureTest#$method" \
    chat.delta.lite.beta.test/androidx.test.runner.AndroidJUnitRunner | tee "$OUT/$method.txt"
  # adb can return zero even when instrumentation fails or crashes.
  if grep -Eq 'FAILURES!!!|INSTRUMENTATION_FAILED|shortMsg=|INSTRUMENTATION_ABORTED' "$OUT/$method.txt"; then return 1; fi
  grep -Eq '^OK \(1 test\)' "$OUT/$method.txt"
}
adb install -r "$1"
adb install -r "$3"
phase prepareBaseline
adb shell am force-stop chat.delta.lite.beta
adb install -r "$2"
phase verifyAfterUpgrade
printf '{"installed_over_baseline":true,"fixture_passed":true,"resigned":false,"cleared_data":false,"device_sdk":%s}\n' "$sdk" > "$OUT/result.json"
echo '::notice title=Community APK upgrade::Install-over and legacy preferences/Keystore fixture passed; no resigning, data clearing or downgrade.'
