#!/bin/sh
# Reads `aapt2 dump permissions <apk>` on stdin; fails on any permission that is not allowed.
allowed="$(dirname "$0")/allowed-permissions.txt"
dump="$(cat)"
[ -n "$dump" ] || { echo "empty permission dump" >&2; exit 1; }
status=0
for p in $(printf '%s\n' "$dump" | sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p"); do
  grep -qxF "$p" "$allowed" || { echo "permission not allowed: $p" >&2; status=1; }
done
exit $status
