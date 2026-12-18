#!/bin/sh
# Installs Hearth on one TV.
#   --home                the Home button opens Hearth (not on a Fire TV: Amazon keeps that button)
#   --aerial-screensaver  Aerial Views (installed first) is the screensaver
#   --now-playing         show what is playing (gives Hearth notification access; it reads no notifications)
#   --audio-reactive      the bars and waves follow the music (grants Hearth the audio permission Android needs for that)
#   --button CODE=PACKAGE a spare remote button opens that app (needs --home, now or before)
set -eu
usage() { echo "usage: $0 <serial> [--home] [--aerial-screensaver] [--button CODE=PACKAGE] [--now-playing] [--audio-reactive]   (find the serial with: adb devices)" >&2; exit 2; }
serial=${1:-}
[ -n "$serial" ] || usage
shift
home='' aerial='' button='' playing='' reactive=''
while [ $# -gt 0 ]; do
  case $1 in
    --home) home=1 ;;
    --aerial-screensaver) aerial=1 ;;
    --now-playing) playing=1 ;;
    --audio-reactive) reactive=1 ;;
    --button)
      shift
      printf %s "${1:-}" | grep -Eq '^[0-9]+=[A-Za-z0-9._]+$' || usage
      button=$1 ;;
    *) usage ;;
  esac
  shift
done

root=$(cd "$(dirname "$0")/.." && pwd)
adb=${ADB:-adb}
on() { "$adb" -s "$serial" "$@"; }
get() { on shell settings get secure "$1" | tr -d '\r'; }
# On a Fire TV the Home button is Amazon's, and Amazon's launcher stays as it is: nothing here touches either.
# The same two marks as isFireTv in the app.
fire=''
case $(on shell getprop ro.product.manufacturer | tr -d '\r') in [Aa]mazon) fire=1 ;; esac
[ -n "$fire" ] || ! on shell pm list features | tr -d '\r' | grep -qx 'feature:amazon.hardware.fire_tv' || fire=1
if [ -n "$fire" ]; then
  [ -z "$home" ] || echo "This is a Fire TV: its Home button stays with Amazon. Hearth opens like any other app." >&2
  [ -z "$button" ] || echo "This is a Fire TV: a spare button needs the Home button's service, so that is left out too." >&2
  home='' button=''
fi
# Remember how a setting was before the first change, for uninstall.sh.
dir=${STATE_DIR:-$root/.hearth-undo}
state=$dir/$(printf %s "$serial" | tr -c 'A-Za-z0-9._-' _)
remember() { mkdir -p "$dir"; [ -f "$state.$1" ] || get "$1" > "$state.$1"; }

apk=${APK:-$root/app/build/outputs/apk/release/app-release.apk}
# Without APK set, build from what is checked out, so an old build is never installed by mistake.
[ -n "${APK:-}" ] || (cd "$root" && ./gradlew assembleRelease)
on install -r "$apk"
# A sideloaded app starts out half-interpreted, which on a TV is the difference between stutter and smooth.
on shell cmd package compile -m speed -f tv.hearth.launcher >/dev/null ||
  echo "The TV would not compile Hearth ahead of time. It works, but may stutter for a while." >&2
# Lets Hearth read the posters apps publish. Turn them off in Hearth's own settings.
on shell pm grant tv.hearth.launcher android.permission.READ_TV_LISTINGS ||
  echo "The TV has no posters to share, so Hearth goes without them." >&2

if [ -n "$aerial" ]; then
  on shell pm list packages com.neilturner.aerialviews | grep -q aerialviews || {
    echo "Aerial Views is not on the TV yet: install it, then run this again." >&2; exit 1; }
  remember screensaver_components
  on shell settings put secure screensaver_components com.neilturner.aerialviews/.ui.screensaver.DreamActivity
  echo "Aerial Views is the screensaver."
fi

if [ -n "$home" ]; then
  ours=tv.hearth.launcher/tv.hearth.launcher.home.HomeKeyService
  services=$(get enabled_accessibility_services)
  remember accessibility_enabled
  case ":$services:" in
    *":$ours:"*) ;;
    ::|:null:) services=$ours ;;
    *) services=$services:$ours ;;
  esac
  # A TV only starts the service of an app that has been opened once.
  on shell am start -n tv.hearth.launcher/.HomeActivity >/dev/null
  on shell settings put secure enabled_accessibility_services "$services"
  on shell settings put secure accessibility_enabled 1
  echo "Press Home on the remote. Hearth should open."
fi

if [ -n "$button" ]; then
  on shell settings put global hearth_remote_button "$button"
  echo "That remote button now opens ${button#*=}."
fi

if [ -n "$playing" ]; then
  on shell cmd notification allow_listener tv.hearth.launcher/tv.hearth.launcher.now.NowListenerService
  echo "Home shows what is playing."
fi

if [ -n "$reactive" ]; then
  on shell pm grant tv.hearth.launcher android.permission.RECORD_AUDIO
  echo "The bars and waves follow the music."
fi
