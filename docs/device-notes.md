# Device notes: TCL Smart TV Pro, Google TV on Android 14

## Home button
- **Default-launcher setting (`cmd package set-home-activity`): ignored.** It reports success and
  Google TV stays Home.
- **Accessibility service: works** with the physical remote, and survives standby and wake.
  Injected key events (`input keyevent`) skip the filter, so test with the remote.
- Open Hearth once before enabling the service; a never-opened app is not bound.
- **After a reboot: blocked.** TCL's `TclAppBoot` refuses to bind the service
  (`callee_does't_have_OP_AUTO_START_permission`). `appops set ... AUTO_START allow` is accepted
  and is reset to `ignore` at the next boot. Not solved yet.
- TCL's power-on app setting (`boot_app_mode` / `boot_app_componentname`): ignored on this firmware.
- The firmware's auto-start manager lets through packages that declare a TV input service (seen in
  its code, not tried). Disabling the Google launcher alone does not work (`setupwraith`'s recovery screen
  takes Home); disabling both made Hearth Home.

## Speed
Frame time, 95th percentile, scrolling Home by `cmd input keyevent` every 250 ms, 2026-12-14:

| | ms |
|---|---|
| Hearth, background cross-fading and the dock clipped | 61 |
| Hearth now | 34 to 40 |
| Google TV home | 28 to 36 |

What cost the time, found by switching one layer off at a time: cross-fading two full screens on
every move (about 20 ms), and clipping a full-screen picture to the dock (about 15 ms). The GPU is
what this TV runs out of. Do not fade full screens while the remote is moving. Fading the new
picture over a solid old one was worse (77 ms).

Returning to Hearth from another app took 57 to 74 ms. Memory: 58 MB. Do not measure with `input
keyevent`: it starts a Java process per press and slows the TV it is timing.

## Other checks
- TV inputs: listed under `com.tcl.tvinput/.TvPassThroughService/HW15` to `HW18` (switching untested).
- **Do not disable `launcherx` and `setupwraith` unless Hearth is a complete home screen.** With
  both off, the remote's settings button did nothing, so a build with no way into Settings left
  the TV unusable by remote until the apps were re-enabled over adb.
- File picker: the system photo picker answers `GET_CONTENT` for images; `OPEN_DOCUMENT` is a stub.

## Undo
`settings put secure enabled_accessibility_services <previous value>` and uninstall the app.
