#!/bin/sh
cd "$(dirname "$0")"
fail() { echo "FAIL: $1"; exit 1; }
printf "package: tv.hearth.launcher\nuses-permission: name='android.permission.REQUEST_DELETE_PACKAGES'\npermission: tv.hearth.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION\nuses-permission: name='tv.hearth.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'\n" | ./check-permissions.sh || fail "allowed permissions rejected"
printf "package: tv.hearth.launcher\nuses-permission: name='android.permission.INTERNET'\nuses-permission: name='android.permission.READ_TV_LISTINGS'\n" | ./check-permissions.sh || fail "poster permissions rejected"
printf "package: tv.hearth.launcher\nuses-permission: name='android.permission.ACCESS_NETWORK_STATE'\n" | ./check-permissions.sh 2>/dev/null && fail "network state accepted"
printf "package: tv.hearth.launcher\nuses-permission-sdk-23: name='android.permission.CAMERA'\n" | ./check-permissions.sh 2>/dev/null && fail "sdk-23 permission accepted"
printf "" | ./check-permissions.sh 2>/dev/null && fail "empty dump accepted"
echo PASS
