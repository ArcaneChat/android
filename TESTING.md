# Testing

This document describes how to run the Android tests.

## Unit Tests

Plain JUnit tests without Android Framework dependencies are in `src/test/java/`.
They do not need a device to run:

```
./gradlew testFossDebugUnitTest
```

## Robolectric Tests

(to be added)

## Instrumented Tests

(to be added)

## Community badge prototype

The protocol tests use a fixed, injected clock and public interoperability vectors:

```
./gradlew testFossDebugUnitTest --tests 'org.thoughtcrime.securesms.community.*'
node scripts/check-community-badge-vectors.mjs
```

Persistence, profile isolation, consent and Android Keystore tests require an API 26+
device/emulator. They do not use production issuer credentials:

```
./gradlew connectedFossDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.package=org.thoughtcrime.securesms.community
```

See `docs/community-badges-interoperability.md` for manual two-device acceptance
cases and the distinction between host protocol tests and a full Android build.

Current sandbox checks: 35 pure-Java tests; 24 store tests using a temporary
in-memory Context/SharedPreferences host adapter (not Android instrumentation).
The 27 offline instrumented tests plus one opt-in network test, full Android build and actual two-device transport
remain pending. Node also verifies public Java migration request/handover vectors.

## APK upgrade preflight

```sh
python3 -m unittest discover -s scripts/tests -v
python3 scripts/check-apk-upgrade.py current.apk candidate.apk --device-sdk 35 --device-abi arm64-v8a
```

The second command needs official Android SDK apkanalyzer/apksigner on PATH.
The 12 Python tests use synthetic data/tool responses; they do not verify real
APKs. See `docs/community-apk-compatibility.md` for limitations, release versus
debug package IDs, outbox retry semantics and required device acceptance tests.

The existing preview workflow now supports manual dispatch. Its artifact is a
Foss debug beta APK, not a release update for the currently installed app. No
GitHub Actions workflow has been executed as part of the sandbox checks.

## Disposable network QA

`CommunityNetworkE2eTest` requires `communityNetworkE2e=true` and the exact beta
package. It provisions two profiles on the existing CI test relay, exercises real
automatic delivery, and removes their local data/temporary key afterwards. It
does not delete server accounts, test UI consent dialogs or prove two-device
synchronization. It has not been executed in this sandbox.

```sh
bash scripts/run-community-qa.sh --help
bash scripts/run-community-qa.sh --device --network
```

Run only on a disposable emulator: instrumentation clears app data. See
`docs/community-qa-runbook.md` for local and GitHub Actions requirements,
current blockers, artifacts and the outstanding acceptance matrix.
