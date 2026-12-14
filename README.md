# Hearth

A tvOS-inspired home screen for Google TV and Android TV.

![The screensaver](docs/images/screensaver.jpg)
![Hearth settings](docs/images/settings.jpg)

- A large backdrop for the app in focus, a glass top row, and a grid below it, scrolling as tvOS does.
- Back returns to the first app, and from there starts the screensaver.
- Hold OK on a tile to move it, make folders, hide it, change its backdrop or uninstall it.
- Control Center from the clock: screensaver, network, sound, inputs and settings.
- A screensaver with public-domain photographs from orbit.

It is new. It has been developed on an emulator and tried only briefly on one TV (a TCL Google TV on
Android 14), where 95% of frames while scrolling took 24 ms or less, against 46 ms for Google TV's own
home screen under the same button presses.

## What it can and cannot do to your TV

- **No internet permission.** It cannot send anything anywhere.
- It asks for one permission, `REQUEST_DELETE_PACKAGES`, so that "Uninstall" can open the system's own
  confirmation.
- The optional Home button service sees only the Home key and reads nothing on screen.
- No ads, analytics, updater, web server or ADB client.

Check it yourself; the build does the same on every push:

    aapt2 dump permissions app-release.apk | scripts/check-permissions.sh

## Install

You need JDK 17, the Android SDK, and [ADB debugging](https://developer.android.com/studio/command-line/adb#Enabling) on the TV.

    adb connect <tv address>
    adb devices                       # note the serial
    scripts/install.sh <serial>           # just the app
    scripts/install.sh <serial> --home    # and make Home open it

The APK is signed with your own machine's debug key.

**After the TV restarts, some TVs (the TCL it was tried on) stop the Home button service and Home goes
back to Google TV.** There is no fix yet. See [docs/device-notes.md](docs/device-notes.md).

Do not disable Google's launcher to work around it: on a TCL this can leave the remote unable to reach
Settings.

## Undo

    scripts/uninstall.sh <serial>

Or on the TV: Settings, Accessibility, turn off "Hearth Home button"; then Apps, Hearth, Uninstall.

## Backdrops

Each app gets a backdrop made from its own icon. To use your own picture for one app, hold OK on it and
choose "Change backdrop". For one picture behind everything, open Control Center, Hearth, Wallpaper.

## Video screensavers

Hearth's screensaver shows photographs. For moving aerial footage, set
[Aerial Views](https://github.com/theothernt/AerialViews) as the TV's screensaver.

## Credits

Parts are adapted from MIT-licensed launchers: [notices](THIRD_PARTY_NOTICES.md). Photographs:
[NASA](docs/CREDITS.md). Type: [Inter](https://rsms.me/inter/).

## Support

[Sponsor on GitHub](https://github.com/sponsors/Jakeintech)

## License

MIT. Not affiliated with or endorsed by Apple, Google, NASA or TCL.
