#!/bin/bash
# Runs inside the emulator step: installs the app + walkthrough, runs it, pulls the screenshots.
set -x
mkdir -p screens
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb logcat -c
adb shell am instrument -w -e class com.kharcha.app.Walkthrough com.kharcha.app.test/androidx.test.runner.AndroidJUnitRunner | tee screens/instrument.txt
adb exec-out run-as com.kharcha.app tar -cf - -C files screens > screens.tar
tar -xf screens.tar || true
adb logcat -d -v time > screens/logcat-full.txt
grep -E "AndroidRuntime|FATAL|kharcha" screens/logcat-full.txt | head -300 > screens/logcat-errors.txt
ls -la screens
cat screens/steps.txt || true
