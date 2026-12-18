# Device notes: TCL Smart TV Pro, Google TV on Android 14

## Home button
- **Default-launcher setting (`cmd package set-home-activity`): ignored.** It reports success and
  Google TV stays Home.
- **Accessibility service: works** with the physical remote, and survives standby and wake.
  Injected key events (`input keyevent`) skip the filter, so test with the remote.
- Open Hearth once before enabling the service; a never-opened app is not bound.
- **After a reboot: blocked.** TCL's `TclAppBoot` refuses to bind the service
  (`callee_does't_have_OP_AUTO_START_permission`). `appops set ... AUTO_START allow` is accepted
  and is reset to `ignore` at the next boot.
- **What gets past it:** the firmware lets through every service of an app that declares a TV input
  service guarded by `BIND_TV_INPUT`. It makes that list at boot and when an app is installed. So Hearth
  declares one, `BootPassService`, with no description file, which keeps it out of the TV's inputs.
  Seen 2026-12-16 with `AUTO_START` at `ignore` and Hearth not running: the now-playing service was
  refused, the list was made again after the install, and 70 ms later the same request started it. The
  Home button service followed. After a real restart the same day, `AUTO_START` still at `ignore`, the
  TV started the Home button service by itself and both were connected.
- TCL's power-on app setting (`boot_app_mode` / `boot_app_componentname`): ignored on this firmware.
- Disabling the Google launcher alone does not work (`setupwraith`'s recovery screen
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

# Device notes: Fire TV 4-Series, Fire OS 7 (Android 9, API 28, 32-bit, 1.7 GB of memory)

- Installs and opens as an ordinary app: about 4.3 s to the first screen, 95th percentile frame 36 ms while moving
  around, 2026-12-18. Nothing else has been tried on it: see the README for the list.
- Home stays with Amazon. `install.sh` leaves out `--home` and `--button` on any TV whose maker is Amazon or that has
  the feature `amazon.hardware.fire_tv`.
- **The green robots.** Parts of Amazon's system are in the app list with the template icon from Android's own tools.
  Amazon's app store, Photos and Kids also have no banner, so "came with the TV and has no banner" would hide those
  too. What tells the helpers apart is the icon. Some ask for Android's default icon, some carry a copy drawn smaller
  with a shadow, so it is compared by look, not by name: on screenshots of the grid the copies differed by 5 at most
  (average per colour, of 255) and the closest real icon by 54. Hearth draws the line at 20.
- The rule runs only on a Fire TV. On any other TV Hearth still hides nothing by itself.
