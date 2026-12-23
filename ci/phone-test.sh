#!/bin/bash
# Installs the app on an emulator, fakes car motion through the accelerometer and takes screenshots.
set -euo pipefail
PKG=com.combustionrobotics.motiondots
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/$1.png"; }
accel() { adb emu sensor set acceleration "$1"; }
# Reads all output before matching: "adb | grep -q" would fail under pipefail when grep stops early.
shows() { local out; out=$(adb shell dumpsys "${@:2}"); grep -q "$1" <<< "$out"; }
# The emulator can be slow, so give things up to 40 s to happen.
until_shows() { for _ in $(seq 20); do shows "$@" && return; sleep 2; done; return 1; }
until_gone() { for _ in $(seq 20); do shows "$@" || return 0; sleep 2; done; return 1; }
trap 'shot last; adb logcat -d > shots/logcat.txt; adb shell dumpsys window windows > shots/windows.txt' EXIT
tap() { # taps the first row with this exact text
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null
  local b
  b=$(adb shell cat /sdcard/ui.xml | grep -o "text=\"$1\"[^>]*bounds=\"[^\"]*\"" | head -1 | grep -o '\[.*\]' | tr -c '0-9\n' ' ') || true
  [ -n "$b" ] || { echo "No '$1' on screen"; shot "missing-$1"; exit 1; }
  read -r x1 y1 x2 y2 <<< "$b"
  adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
}

# The emulator's own launcher can hang after boot and cover the app. Our crashes are caught in the log below.
adb shell settings put global hide_error_dialogs 1
sleep 30
adb install "$1"
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
adb shell pm grant $PKG android.permission.ACTIVITY_RECOGNITION
accel 0:9.81:0
adb logcat -c

adb shell am start -W -n $PKG/.MainActivity
sleep 3
shot settings
tap On
until_shows 'Window{.*MotionDots}' window windows || { echo 'Overlay window missing'; exit 1; }

adb shell input keyevent HOME
sleep 4
shot rest
adb shell screenrecord --time-limit 14 /sdcard/ride.mp4 &
sleep 1
accel 0:9.81:-2.5; sleep 1.5; shot speed-up; accel 0:9.81:0; sleep 1.5
accel 2.5:9.81:0; sleep 1.5; shot turn-right; accel 0:9.81:0; sleep 1.5
accel 0:9.81:3; sleep 1.5; shot brake; accel 0:9.81:0
wait
adb pull /sdcard/ride.mp4 shots/
sleep 3
shot rest-after

adb shell cmd uimode night yes
sleep 3
shot rest-dark
adb shell am start -W -n $PKG/.MainActivity
sleep 2
shot settings-dark
tap Dynamic
sleep 1
adb shell input swipe 500 1800 500 600
sleep 1
tap 'Larger Dots'
tap 'More Dots'
sleep 1
shot settings-dynamic
adb shell input keyevent HOME
sleep 3
shot rest-dynamic

# Off removes the dots and stops the service.
adb shell am start -W -n $PKG/.MainActivity
sleep 1
adb shell input swipe 500 600 500 1900
sleep 1
tap Automatic
until_gone 'Window{.*MotionDots}' window windows || { echo 'Dots shown in Automatic while parked'; exit 1; }
shows 'ServiceRecord.*OverlayService' activity services $PKG || { echo 'Service not running in Automatic'; exit 1; }
tap Off
until_gone 'ServiceRecord.*OverlayService' activity services $PKG || { echo 'Service still running when Off'; exit 1; }

adb logcat -d > shots/logcat.txt
if grep -A5 'FATAL EXCEPTION' shots/logcat.txt | grep $PKG; then echo 'App crashed'; exit 1; fi
echo 'Phone test passed'
