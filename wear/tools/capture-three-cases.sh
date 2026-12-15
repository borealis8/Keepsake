#!/usr/bin/env bash
# Regenerates the three adaptive-dim screenshots from scratch on a Wear OS
# emulator, then composes them side by side:
#
#   adaptive-scrim-bright.png        pale sky            -> dim on
#   adaptive-scrim-sun-in-lane.png   dark, sun in lane   -> dim on
#   adaptive-scrim-dark.png          dark                -> no dim
#   adaptive-scrim-three-cases.png   all three, captioned
#
# Needs the release APK (`./gradlew :wear:assembleRelease`) and the fixtures
# from make-photo-fixtures.ps1, which it builds into .tmp/fixtures if missing.
#
# Overridable: EMU_PORT, AVD, APK, FIXTURES, SHOTS, ANDROID_SDK_ROOT, JAVA_HOME.
set -euo pipefail
export MSYS2_ARG_CONV_EXCL='*'

here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/AppData/Local/Android/Sdk}}
adb="$sdk/platform-tools/adb.exe"
emulator="$sdk/emulator/emulator.exe"
avdmanager="$sdk/cmdline-tools/latest/bin/avdmanager.bat"
emulator_port=${EMU_PORT:-5564}
avd=${AVD:-keepsake-shots}
apk=${APK:-$root/wear/build/outputs/apk/release/wear-release.apk}
fixtures=${FIXTURES:-$root/.tmp/fixtures}
shots=${SHOTS:-$root/screenshots}
serial=emulator-$emulator_port
mkdir -p "$fixtures" "$shots"

# The adb and PowerShell binaries are native Windows, so they need C:\ paths;
# Git Bash hands them /c/... unless we translate.
winpath() {
  if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else printf '%s' "$1"; fi
}
apk_win=$(winpath "$apk")
fixtures_win=$(winpath "$fixtures")
shots_win=$(winpath "$shots")
here_win=$(winpath "$here")

if [ ! -f "$apk" ]; then
  echo "no APK at $apk — run ./gradlew :wear:assembleRelease first" >&2
  exit 1
fi
if [ ! -f "$fixtures/sun.png" ]; then
  powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$here_win\make-photo-fixtures.ps1" -OutDir "$fixtures_win"
fi

if [ ! -d "$HOME/.android/avd/$avd.avd" ]; then
  export JAVA_HOME=${JAVA_HOME:-"/c/Program Files/Eclipse Adoptium/jdk-21.0.2.13-hotspot"}
  echo no | "$avdmanager" create avd -n "$avd" -k "system-images;android-33;android-wear;x86_64" --force >/dev/null
  cfg="$HOME/.android/avd/$avd.avd/config.ini"
  sed -i -E '/^(hw\.lcd\.(width|height|density|circular)|hw\.gpu\.mode|hw\.ramSize|hw\.keyboard)=/d' "$cfg"
  printf 'hw.lcd.width=454\nhw.lcd.height=454\nhw.lcd.density=320\nhw.lcd.circular=yes\nhw.gpu.mode=swiftshader_indirect\nhw.ramSize=1536\nhw.keyboard=yes\n' >>"$cfg"
fi

"$emulator" -avd "$avd" -port "$emulator_port" -no-window -no-audio -gpu swiftshader_indirect \
  -no-snapshot -no-boot-anim >"$root/.tmp/emulator.log" 2>&1 &
emu_pid=$!
trap 'kill "$emu_pid" 2>/dev/null || true' EXIT

booted=''
for _ in $(seq 1 60); do
  if [ "$("$adb" -s "$serial" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r\n')" = 1 ]; then booted=1; break; fi
  sleep 5
done
if [ -z "$booted" ]; then
  echo "emulator $serial never booted — see .tmp/emulator.log" >&2
  exit 1
fi
"$adb" -s "$serial" root >/dev/null 2>&1 || true
sleep 3
"$adb" -s "$serial" wait-for-device
"$adb" -s "$serial" emu power ac off >/dev/null 2>&1 || true
"$adb" -s "$serial" install -r "$apk_win" | tail -1
uid=$("$adb" -s "$serial" shell pm list packages -U com.keepsake | tr -d '\r' | sed -n 's/.*uid:\([0-9]*\).*/\1/p' | head -1)
if [ -z "$uid" ]; then
  echo "cannot read com.keepsake's uid on $serial" >&2
  exit 1
fi

printf '{"name":"Keepsake","handColor":4293437322,"complications":["Battery","Date","Day","Notifications","WorldClock"],"complication":"Battery","dimAmbient":true,"minuteResolution":true,"flatAmbient":false,"updatedAt":1795000000000}' >"$fixtures/face.json"
"$adb" -s "$serial" push "$fixtures_win\bright.png" /data/data/com.keepsake/files/face.png >/dev/null
"$adb" -s "$serial" push "$fixtures_win\face.json" /data/data/com.keepsake/files/face.json >/dev/null
"$adb" -s "$serial" shell "touch /data/data/com.keepsake/files/face.png; chown $uid:$uid /data/data/com.keepsake/files/face.png /data/data/com.keepsake/files/face.json"
"$adb" -s "$serial" shell cmd notification post -S bigtext -t "Keepsake test" n1 >/dev/null 2>&1 || true
"$adb" -s "$serial" shell cmd notification post -S bigtext -t "Keepsake test" n2 >/dev/null 2>&1 || true
"$adb" -s "$serial" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
sleep 2
"$adb" -s "$serial" shell am start -n com.google.android.wearable.sysui/com.google.android.clockwork.sysui.mainui.module.watchfacepicker2.WatchFacePickerAllFacesActivity >/dev/null 2>&1
sleep 6

# Scroll the picker to Keepsake and apply it; the face only draws the pushed
# photo once it is applied, and applying it also creates the slot bindings.
applied=''
for _ in $(seq 1 30); do
  "$adb" -s "$serial" shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1 || true
  line=$("$adb" -s "$serial" shell cat /sdcard/u.xml | tr -d '\r' | sed 's/></>\n</g' | grep -E 'text="Keepsake"' | head -1 || true)
  if [ -n "$line" ]; then
    bounds=$(echo "$line" | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/')
    set -- $bounds
    "$adb" -s "$serial" shell input tap $((($1 + $3) / 2)) $((($2 + $4) / 2))
    applied=1
    break
  fi
  "$adb" -s "$serial" shell input swipe 227 400 227 120 400
  sleep 2
done
if [ -z "$applied" ]; then
  echo "could not find Keepsake in the watch face picker on $serial" >&2
  exit 1
fi
sleep 5

capture() {
  "$adb" -s "$serial" push "$(winpath "$1")" /data/data/com.keepsake/files/face.png >/dev/null
  "$adb" -s "$serial" shell "touch /data/data/com.keepsake/files/face.png; chown $uid:$uid /data/data/com.keepsake/files/face.png"
  # Sleep/wake forces a redraw; the photo loads when its stamp changes.
  for _ in 1 2 3 4; do
    "$adb" -s "$serial" shell input keyevent KEYCODE_SLEEP
    sleep 2
    "$adb" -s "$serial" shell input keyevent KEYCODE_WAKEUP
    sleep 6
  done
  "$adb" -s "$serial" exec-out screencap -p >"$2"
  echo "captured $2"
}

capture "$fixtures/bright.png" "$shots/adaptive-scrim-bright.png"
capture "$fixtures/sun.png" "$shots/adaptive-scrim-sun-in-lane.png"
capture "$fixtures/dark.png" "$shots/adaptive-scrim-dark.png"

# Two photos can share a screenshot only if the face never picked them up.
first=$(md5sum "$shots/adaptive-scrim-bright.png" | cut -d' ' -f1)
last=$(md5sum "$shots/adaptive-scrim-dark.png" | cut -d' ' -f1)
if [ "$first" = "$last" ]; then
  echo "bright and dark captured the same frame — the face is not showing the photos" >&2
  exit 1
fi

powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$here_win\compose-three-cases.ps1" -Shots "$shots_win"
