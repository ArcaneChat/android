#!/usr/bin/env bash
# Build an ancestor beta with this runner's existing debug key; never re-sign a distributed APK.
set -euo pipefail
ref="${1:-}"
[[ "$ref" =~ ^[0-9a-f]{40}$ ]] || { echo 'Expected a full baseline commit SHA' >&2; exit 2; }
git cat-file -e "$ref^{commit}" 2>/dev/null || git fetch --no-tags origin "$ref"
git merge-base --is-ancestor "$ref" HEAD || { echo 'Baseline must be an ancestor on this branch' >&2; exit 2; }
[ "$(git rev-parse "$ref:jni/deltachat-core-rust")" = "$(git rev-parse HEAD:jni/deltachat-core-rust)" ] || { echo 'Native core changed; baseline needs a separate native build' >&2; exit 2; }
for file in jni/Android.mk jni/Application.mk jni/dc_wrapper.c scripts/ndk-make.sh; do
  git diff --quiet "$ref" HEAD -- "$file" || { echo 'Native build inputs changed; cannot reuse libraries' >&2; exit 2; }
done
[ -f "$HOME/.android/debug.keystore" ] || { echo 'Build the candidate first to create the shared debug key' >&2; exit 2; }
OUT="$PWD/build/community-upgrade-baseline"
[ ! -e "$OUT" ] || { echo 'Baseline output already exists; use a fresh QA workspace' >&2; exit 2; }
mkdir -p "$OUT"
git archive "$ref" | tar -x -C "$OUT"
mkdir -p "$OUT/libs"
cp -R libs/x86_64 "$OUT/libs/"
(cd "$OUT" && ./gradlew --no-daemon -PABI_FILTER=x86_64 -PnoMinify assembleFossDebug)
