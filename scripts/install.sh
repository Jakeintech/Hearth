#!/bin/sh
# Installs Hearth on one TV. With --home, the Home button opens Hearth too.
set -eu
serial=${1:-}
[ -n "$serial" ] || { echo "usage: $0 <serial> [--home]   (find the serial with: adb devices)" >&2; exit 2; }
root=$(cd "$(dirname "$0")/.." && pwd)
adb=${ADB:-adb}
apk=${APK:-$root/app/build/outputs/apk/release/app-release.apk}
[ -f "$apk" ] || (cd "$root" && ./gradlew assembleRelease)
"$adb" -s "$serial" install -r "$apk"
# A sideloaded app starts out half-interpreted, which on a TV is the difference between stutter and smooth.
"$adb" -s "$serial" shell cmd package compile -m speed -f tv.hearth.launcher >/dev/null
[ "${2:-}" = "--home" ] || exit 0

get() { "$adb" -s "$serial" shell settings get secure "$1" | tr -d '\r'; }
ours=tv.hearth.launcher/tv.hearth.launcher.home.HomeKeyService
services=$(get enabled_accessibility_services)
# Remember how accessibility was before the first change, for uninstall.sh.
dir=${STATE_DIR:-$root/.hearth-undo}
state=$dir/$(printf %s "$serial" | tr -c 'A-Za-z0-9._-' _)
mkdir -p "$dir"
[ -f "$state" ] || get accessibility_enabled > "$state"
case ":$services:" in
  *":$ours:"*) ;;
  ::|:null:) services=$ours ;;
  *) services=$services:$ours ;;
esac
# A TV only starts the service of an app that has been opened once.
"$adb" -s "$serial" shell am start -n tv.hearth.launcher/.HomeActivity >/dev/null
"$adb" -s "$serial" shell settings put secure enabled_accessibility_services "$services"
"$adb" -s "$serial" shell settings put secure accessibility_enabled 1
echo "Press Home on the remote. Hearth should open."
