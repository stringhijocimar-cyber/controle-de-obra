#!/usr/bin/env bash
set -eu

table_test_result=0
./gradlew :app:connectedDebugAndroidTest -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true || table_test_result=$?

mkdir -p app/build/ui-screenshots
# Build the archive on the device before transferring it; a streamed exec-out
# can close before all binary stdout is flushed even when the tests pass.
capture_archive=/data/local/tmp/obracontrol-screenshots.tar
adb shell "run-as br.com.obracontrol.app tar -C files -cf - screenshots > $capture_archive"
adb pull "$capture_archive" app/build/ui-screenshots/screenshots.tar
tar -tf app/build/ui-screenshots/screenshots.tar
adb shell rm "$capture_archive"
exit "$table_test_result"
