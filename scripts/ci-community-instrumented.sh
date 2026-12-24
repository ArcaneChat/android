#!/usr/bin/env bash
# Emulator-runner executes each input line separately; keep multiline shell here.
set -euo pipefail
case "${COMMUNITY_NETWORK_E2E:-false}" in
  true|false) ;;
  *) echo 'Invalid community network-test flag' >&2; exit 2 ;;
esac
bash scripts/ci-emulator-settle.sh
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
text = pathlib.Path(sys.argv[1]).read_text(errors="replace")[-8000:]
text = re.sub(r"[\w.+-]+@[\w.-]+", "[redacted-address]", text)
text = re.sub(r"(?i)(password|token|secret)([\"\s:=]+)[^\s,}\"]+", r"\1\2[redacted]", text)
text = text.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A")
print("::error title=Instrumented Gradle failure::" + text)
PY
fi
exit "$result"
