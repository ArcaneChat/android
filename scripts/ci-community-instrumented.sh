#!/usr/bin/env bash
# Emulator-runner executes each input line separately; keep multiline shell here.
set -euo pipefail
case "${COMMUNITY_NETWORK_E2E:-false}" in
  true|false) ;;
  *) echo 'Invalid community network-test flag' >&2; exit 2 ;;
esac
bash scripts/ci-emulator-settle.sh
if [ -n "${COMMUNITY_UPGRADE_BASELINE:-}" ]; then
  mapfile -t baseline < <(find build/community-upgrade-baseline/build/outputs/apk/foss/debug -maxdepth 1 -name '*.apk')
  mapfile -t candidate < <(find build/outputs/apk/foss/debug -maxdepth 1 -name '*.apk')
  mapfile -t tests < <(find build/outputs/apk/androidTest/foss/debug -maxdepth 1 -name '*.apk')
  [ "${#baseline[@]}" -eq 1 ] && [ "${#candidate[@]}" -eq 1 ] && [ "${#tests[@]}" -eq 1 ]
  set +e
  bash scripts/test-community-apk-upgrade.sh "${baseline[0]}" "${candidate[0]}" "${tests[0]}" 2>&1 | tee "$RUNNER_TEMP/community-upgrade.log"
  upgrade_result=${PIPESTATUS[0]}
  set -e
  if [ "$upgrade_result" -ne 0 ]; then
    python3 - "$RUNNER_TEMP/community-upgrade.log" <<'PYCODE'
import pathlib, sys
text = pathlib.Path(sys.argv[1]).read_text(errors="replace")[-3000:]
print("::error title=Community upgrade fixture failure::" + text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A"))
PYCODE
    exit "$upgrade_result"
  fi
fi
log_file="${RUNNER_TEMP:?Expected a GitHub Actions runner}/community-instrumented.log"
set +e
./gradlew --no-daemon -PABI_FILTER=x86_64 -PnoMinify \
  -Pandroid.testInstrumentationRunnerArguments.communityNetworkE2e="${COMMUNITY_NETWORK_E2E:-false}" \
  connectedFossDebugAndroidTest 2>&1 | tee "$log_file"
result=${PIPESTATUS[0]}
set -e
if [ "$result" -ne 0 ]; then
  python3 - "$log_file" <<'PY'
import pathlib, re, sys
text = pathlib.Path(sys.argv[1]).read_text(errors="replace")[-3000:]
text = re.sub(r"[\w.+-]+@[\w.-]+", "[redacted-address]", text)
text = re.sub(r"(?i)(password|token|secret)([\"\s:=]+)[^\s,}\"]+", r"\1\2[redacted]", text)
text = text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
print("::error title=Instrumented Gradle failure::" + text)
PY
fi
exit "$result"
