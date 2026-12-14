#!/bin/sh
# Gives the Home button back and removes Hearth. Other accessibility services are left alone.
set -eu
serial=${1:-}
[ -n "$serial" ] || { echo "usage: $0 <serial>   (find the serial with: adb devices)" >&2; exit 2; }
root=$(cd "$(dirname "$0")/.." && pwd)
adb=${ADB:-adb}
get() { "$adb" -s "$serial" shell settings get secure "$1" | tr -d '\r'; }

rest=$(get enabled_accessibility_services | tr ':' '\n' | grep -v '^tv\.hearth\.launcher/' | grep -v '^null$' | paste -sd: -)
if [ -n "$rest" ]; then
  "$adb" -s "$serial" shell settings put secure enabled_accessibility_services "$rest"
else
  "$adb" -s "$serial" shell settings delete secure enabled_accessibility_services >/dev/null
  state=${STATE_DIR:-$root/.hearth-undo}/$(printf %s "$serial" | tr -c 'A-Za-z0-9._-' _)
  was=$(cat "$state" 2>/dev/null || echo 0)
  [ "$was" = 1 ] || "$adb" -s "$serial" shell settings put secure accessibility_enabled 0
fi
"$adb" -s "$serial" uninstall tv.hearth.launcher
echo "Hearth is removed. Press Home for Google TV."
