#!/bin/sh
# Gives the Home button and screensaver back and removes Hearth. Other accessibility services are left alone.
set -eu
serial=${1:-}
[ -n "$serial" ] || { echo "usage: $0 <serial>   (find the serial with: adb devices)" >&2; exit 2; }
root=$(cd "$(dirname "$0")/.." && pwd)
adb=${ADB:-adb}
on() { "$adb" -s "$serial" "$@"; }
get() { on shell settings get secure "$1" | tr -d '\r'; }
state=${STATE_DIR:-$root/.hearth-undo}/$(printf %s "$serial" | tr -c 'A-Za-z0-9._-' _)

rest=$(get enabled_accessibility_services | tr ':' '\n' | grep -v '^tv\.hearth\.launcher/' | grep -v '^null$' | paste -sd: -)
if [ -n "$rest" ]; then
  on shell settings put secure enabled_accessibility_services "$rest"
else
  on shell settings delete secure enabled_accessibility_services >/dev/null
  was=$(cat "$state.accessibility_enabled" 2>/dev/null || echo 0)
  [ "$was" = 1 ] || on shell settings put secure accessibility_enabled 0
fi

if [ -f "$state.screensaver_components" ]; then
  was=$(cat "$state.screensaver_components")
  if [ "$was" = null ] || [ -z "$was" ]; then
    on shell settings delete secure screensaver_components >/dev/null
  else
    on shell settings put secure screensaver_components "$was"
  fi
fi

on shell settings delete global hearth_remote_button >/dev/null
on shell cmd notification disallow_listener tv.hearth.launcher/tv.hearth.launcher.now.NowListenerService >/dev/null
on shell pm revoke tv.hearth.launcher android.permission.RECORD_AUDIO >/dev/null
on uninstall tv.hearth.launcher
rm -f "$state.accessibility_enabled" "$state.screensaver_components"
echo "Hearth is removed. Press Home for the TV's own home screen."
