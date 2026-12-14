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
echo PASS
