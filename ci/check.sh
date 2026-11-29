#!/usr/bin/env bash
# The one command to run before pushing: guardrails, compile (app + emulator tests), all unit tests
# (~15 s warm; the emulator tests themselves only run in CI's UI tour).
#   bash ci/check.sh          guardrails + compile + unit tests
#   bash ci/check.sh --lint   …plus Android lint against the baseline (slower, ~1 min)
# Retries once if a download is rate-limited (Maven Central sometimes answers 429).
set -u
cd "$(dirname "$0")/.."
bash ci/guardrails.sh || exit 1
tasks=(compileDebugKotlin compileDebugAndroidTestKotlin testDebugUnitTest)
[ "${1:-}" = "--lint" ] && tasks+=(lintDebug)
log=$(mktemp)
for attempt in 1 2 3; do
  ./gradlew -q "${tasks[@]}" >"$log" 2>&1 && { echo "Check OK: ${tasks[*]}"; exit 0; }
  grep -q "status code 429" "$log" || break
  echo "Rate-limited download, retrying ($attempt)…"; sleep 20
done
grep -E "^e: |FAILED|What went wrong|Lint found" -A4 "$log" | head -60
echo "Full log: $log"
exit 1
