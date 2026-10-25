#!/usr/bin/env bash
# M2 runtime gate. Runs on the GitHub emulator, never on the owner's phone.
#
# Installs the compatibility host plus its test APK and drives the three pinned
# Keiyoushi extensions through the TachiyomiX 1.6 code path. The gate is only
# green when JUnit reports OK *and* no test failed; the per-gate evidence lines
# are written to build/compatibility/runtime for the artifact.
set -euo pipefail

OUT="$PWD/build/compatibility/runtime"
mkdir -p "$OUT"

APP_APK=$(find compatibility/host/build/outputs/apk/release -maxdepth 1 -name '*.apk' | head -n 1)
TEST_APK=$(find compatibility/host/build/outputs/apk/androidTest/release -maxdepth 1 -name '*.apk' | head -n 1)
if [ -z "$APP_APK" ] || [ -z "$TEST_APK" ]; then
  echo "Missing compatibility host APKs" >&2
  exit 1
fi
echo "host=$APP_APK"
echo "test=$TEST_APK"

adb wait-for-device
adb shell settings put global window_animation_scale 0
adb shell settings put global transition_animation_scale 0
adb shell settings put global animator_duration_scale 0

adb install -r -t "$APP_APK"
adb install -r -t "$TEST_APK"

# The emulator reports boot_completed before its DNS resolver is usable; the
# first run of this gate failed every network call with UnknownHostException.
echo "Waiting for the emulator's DNS resolver"
for attempt in $(seq 1 60); do
  if adb shell 'ping -c 1 -W 2 dns.google' >/dev/null 2>&1; then
    echo "network ready after $attempt attempt(s)"
    break
  fi
  sleep 3
done
adb shell 'ping -c 1 -W 2 dns.google' >/dev/null || echo "WARNING: DNS still unresolved"

adb logcat -c

set +e
timeout 1800 adb shell am instrument -w -r \
  -e class app.yomi.compat.M2RuntimeTest \
  app.yomi.compat.test/androidx.test.runner.AndroidJUnitRunner \
  | tee "$OUT/instrumentation.txt"
STATUS=$?
set -e

adb logcat -d -v brief > "$OUT/logcat.txt" || true
grep -h 'M2EVIDENCE' "$OUT/logcat.txt" > "$OUT/evidence.jsonl" || true
echo "--- gate evidence ---"
cat "$OUT/evidence.jsonl" || true

if [ "$STATUS" -ne 0 ]; then
  echo "Instrumentation exited $STATUS" >&2
  exit 1
fi
if grep -q 'FAILURES' "$OUT/instrumentation.txt"; then
  echo "Instrumentation reported failures" >&2
  exit 1
fi
if ! grep -q 'OK (' "$OUT/instrumentation.txt"; then
  echo "Instrumentation did not report a passing run" >&2
  exit 1
fi
echo "EXIT=0"
