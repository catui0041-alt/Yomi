#!/usr/bin/env bash
# Executed by android-emulator-runner on GitHub only.
set -euo pipefail
test "${GITHUB_ACTIONS:-}" = true
locale="${1:?English or Arabic locale required}"
mkdir -p build/ui-evidence

collect_evidence() {
    result=$?
    adb logcat -d > build/ui-evidence/logcat.txt
    # The two things that usually explain a picker failure, without reading all of logcat.
    adb logcat -d -b crash > build/ui-evidence/logcat-crash.txt 2>&1 || true
    grep -i -E "documentsui|M1Documents|AndroidRuntime|FATAL|ANR in" build/ui-evidence/logcat.txt \
        > build/ui-evidence/logcat-picker.txt || true
    adb pull /sdcard/Pictures/Yomi-UI build/ui-evidence/ > build/ui-evidence/screenshots.log 2>&1 || true
    printf 'EXIT=%s\n' "$result"
    exit "$result"
}
trap collect_evidence EXIT

# The entire M1 journey, including the system document picker, runs offline.
adb shell svc wifi disable
adb shell svc data disable
sh gradlew :app:connectedReleaseAndroidTest --console=plain \
    -PyomiUiTest=true \
    -Pandroid.testInstrumentationRunnerArguments.ciDevice=true \
    -Pandroid.testInstrumentationRunnerArguments.locale="$locale"
python3 tools/ci_test_report.py app/build/outputs/androidTest-results/connected
