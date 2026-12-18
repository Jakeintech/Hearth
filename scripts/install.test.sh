#!/bin/sh
# The install and uninstall scripts against a pretend adb that keeps settings in files.
cd "$(dirname "$0")" || exit 1
fail() { echo "FAIL: $1"; exit 1; }
work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir "$work/settings"; : > "$work/app.apk"
cat > "$work/adb" <<'FAKE'
#!/bin/sh
dir=$(dirname "$0")
echo "$*" >> "$dir/calls"
shift 2 # -s <serial>
if [ "$1 $2 $3 $4" = "shell pm list features" ]; then cat "$dir/features" 2>/dev/null; exit 0; fi
if [ "$1 $2 $3" = "shell pm list" ]; then cat "$dir/packages" 2>/dev/null; exit 0; fi
if [ "$1 $2" = "shell getprop" ]; then cat "$dir/maker" 2>/dev/null; exit 0; fi
if [ "$1 $2 $3" = "shell pm grant" ] && [ -f "$dir/no-listings" ]; then case $5 in *READ_TV_LISTINGS) exit 255 ;; esac; fi
[ "$1 $2" = "shell settings" ] || exit 0
file="$dir/settings/$5"
case $3 in
  get) if [ -f "$file" ]; then cat "$file"; else echo null; fi ;;
  put) printf '%s\n' "$6" > "$file" ;;
  delete) rm -f "$file" ;;
esac
FAKE
chmod +x "$work/adb"
export ADB="$work/adb" APK="$work/app.apk" STATE_DIR="$work/state"
ours=tv.hearth.launcher/tv.hearth.launcher.home.HomeKeyService
value() { cat "$work/settings/$1" 2>/dev/null || echo unset; }

./install.sh 2>/dev/null && fail "installed without a serial"
./uninstall.sh 2>/dev/null && fail "uninstalled without a serial"
[ -f "$work/calls" ] && fail "adb ran without a serial"

./install.sh tv1 >/dev/null || fail "plain install"
grep -q "install -r" "$work/calls" || fail "did not install"
grep -q "shell cmd package compile -m speed -f tv.hearth.launcher" "$work/calls" || fail "did not compile ahead of time"
[ "$(value enabled_accessibility_services)" = unset ] || fail "changed Home without --home"
grep -q "shell pm grant tv.hearth.launcher android.permission.READ_TV_LISTINGS" "$work/calls" || fail "did not allow posters"
[ "$(value screensaver_components)" = unset ] || fail "changed the screensaver unasked"

./install.sh tv1 --nonsense >/dev/null 2>&1 && fail "accepted an unknown option"
./install.sh tv1 --aerial-screensaver >/dev/null 2>&1 && fail "chose a screensaver that is not installed"
listener=tv.hearth.launcher/tv.hearth.launcher.now.NowListenerService
grep -q "allow_listener" "$work/calls" && fail "asked for notification access unasked"
./install.sh tv1 --now-playing >/dev/null || fail "now playing"
grep -q "shell cmd notification allow_listener $listener" "$work/calls" || fail "did not allow now playing"
./uninstall.sh tv1 >/dev/null || fail "uninstall after now playing"
grep -q "shell cmd notification disallow_listener $listener" "$work/calls" || fail "left notification access behind"
grep -q "pm grant tv.hearth.launcher android.permission.RECORD_AUDIO" "$work/calls" && fail "asked for the audio permission unasked"
./install.sh tv1 --audio-reactive >/dev/null || fail "audio reactive"
grep -q "shell pm grant tv.hearth.launcher android.permission.RECORD_AUDIO" "$work/calls" || fail "did not grant the audio permission"
./uninstall.sh tv1 >/dev/null || fail "uninstall after audio reactive"
grep -q "shell pm revoke tv.hearth.launcher android.permission.RECORD_AUDIO" "$work/calls" || fail "left the audio permission granted"
./install.sh tv1 --button >/dev/null 2>&1 && fail "accepted a button without an app"
./install.sh tv1 --button '1=a;reboot' >/dev/null 2>&1 && fail "passed a command through to the TV"
./install.sh tv1 --button 4184=com.example.globe >/dev/null || fail "button"
[ "$(value hearth_remote_button)" = 4184=com.example.globe ] || fail "button not set"
./uninstall.sh tv1 >/dev/null || fail "uninstall after button"
[ "$(value hearth_remote_button)" = unset ] || fail "button left behind"
echo package:com.neilturner.aerialviews > "$work/packages"
echo stock/.Dream > "$work/settings/screensaver_components"
./install.sh tv1 --aerial-screensaver >/dev/null || fail "aerial screensaver"
./install.sh tv1 --aerial-screensaver >/dev/null
[ "$(value screensaver_components)" = com.neilturner.aerialviews/.ui.screensaver.DreamActivity ] || fail "screensaver not set"
./uninstall.sh tv1 >/dev/null || fail "uninstall after screensaver"
[ "$(value screensaver_components)" = stock/.Dream ] || fail "screensaver not put back"
rm -rf "$work/settings"/* "$work/state"

echo other/.Service > "$work/settings/enabled_accessibility_services"
./install.sh tv1 --home >/dev/null || fail "install --home"
[ "$(value enabled_accessibility_services)" = "other/.Service:$ours" ] || fail "did not keep the other service"
[ "$(value accessibility_enabled)" = 1 ] || fail "accessibility not on"

./install.sh tv1 --home >/dev/null
[ "$(value enabled_accessibility_services)" = "other/.Service:$ours" ] || fail "added twice"

./uninstall.sh tv1 >/dev/null || fail "uninstall"
[ "$(value enabled_accessibility_services)" = other/.Service ] || fail "did not leave the other service"
grep -q "uninstall tv.hearth.launcher" "$work/calls" || fail "did not remove the app"

# Nothing but Hearth: both settings go back to how they were.
rm -rf "$work/settings"/* "$work/state"
./install.sh tv1 --home >/dev/null
./uninstall.sh tv1 >/dev/null
[ "$(value enabled_accessibility_services)" = unset ] || fail "left a service behind"
[ "$(value accessibility_enabled)" = 0 ] || fail "left accessibility on"
[ -z "$(ls "$work/state" 2>/dev/null)" ] || fail "kept undo notes after uninstalling"

# A Fire TV, told by its maker or by Amazon's mark: installed like any app, and its Home button left alone.
for mark in maker features; do
  rm -rf "$work/settings"/* "$work/state" "$work/calls" "$work/maker" "$work/features"
  if [ $mark = maker ]; then printf 'Amazon\r\n' > "$work/maker"; else printf 'feature:android.hardware.hdmi.cec\r\nfeature:amazon.hardware.fire_tv\r\n' > "$work/features"; fi
  ./install.sh tv1 --home --button 4184=com.example.globe --now-playing >/dev/null 2>"$work/said" || fail "install on a Fire TV ($mark)"
  grep -q "Home button stays with Amazon" "$work/said" || fail "did not say who keeps Home ($mark)"
  grep -q "install -r" "$work/calls" || fail "did not install on a Fire TV ($mark)"
  grep -q "allow_listener $listener" "$work/calls" || fail "left out now playing on a Fire TV ($mark)"
  [ "$(value enabled_accessibility_services)$(value accessibility_enabled)$(value hearth_remote_button)" = unsetunsetunset ] || fail "touched Home on a Fire TV ($mark)"
done
# A TV without the posters permission is still set up to the end.
: > "$work/no-listings"
rm -f "$work/calls"
./install.sh tv1 --now-playing >/dev/null 2>&1 || fail "stopped at the posters permission"
grep -q "allow_listener $listener" "$work/calls" || fail "left the rest out without posters"
# No script may switch off a TV's own apps, its launcher among them.
grep -nE 'pm +(disable|hide|suspend|uninstall)|set-home-activity' install.sh uninstall.sh && fail "a script touches the TV's own apps"
echo PASS
