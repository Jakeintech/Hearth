# Hearth

A tvOS-inspired home screen for Google TV and Android TV.

![The screensaver](docs/images/screensaver.jpg)
![Hearth settings](docs/images/settings.jpg)

- A large backdrop for the app in focus, a glass top row and a grid below, scrolling as tvOS does.
- Posters from your apps, shown the two ways tvOS shows them: full-screen art that Up opens wider, or
  a row of large cards. OK opens the film or show. Where an app
  says so, you also see the season and episode, how much is left, and a progress bar.
- Back returns to the first app, and from there starts the screensaver: moving aerial video if
  [Aerial Views](https://play.google.com/store/apps/details?id=com.neilturner.aerialviews) is
  installed, otherwise Hearth's photographs.
- Hold OK on a tile to move it, make folders, hide it, change its backdrop or uninstall it.
- Control Center from the clock: screensaver, network, sound, inputs and settings.

It is new. It has been tried on one TV (a TCL Google TV on Android 14), where 95% of frames while
scrolling took 24 ms or less, against 46 ms for Google TV's own home screen under the same button presses.

## Set it up

You need a computer on the same network as the TV, [JDK 17](https://adoptium.net) and the
[Android SDK](https://developer.android.com/studio) (Android Studio includes both). Set `ANDROID_HOME`
to the SDK folder if Android Studio has not already.

1. **On the TV, allow your computer in.** Settings, System, About, press OK on "Android TV OS build"
   seven times. Then in Settings, System, Developer options, turn on USB debugging (and Wireless
   debugging, if it is listed).
2. **Connect.** The TV's address is under Settings, Network.

       adb connect <tv address>
       adb devices                 # the first column is the serial

   Say yes to the question that appears on the TV.
3. **Install.**

       git clone https://github.com/Jakeintech/Hearth && cd Hearth
       scripts/install.sh <serial> --home

   This builds the app, installs it, compiles it on the TV so that it runs smoothly, allows it to
   read the posters your apps publish, and makes the Home button open it.
4. **Press Home** on the remote.
5. **Moving video screensaver (optional).** On the TV, install
   [Aerial Views](https://play.google.com/store/apps/details?id=com.neilturner.aerialviews) from the
   Play Store, then:

       scripts/install.sh <serial> --aerial-screensaver

To update later: `git pull`, then step 3 again.

### If you install the APK by hand instead

    ./gradlew assembleRelease
    adb install -r app/build/outputs/apk/release/app-release.apk
    adb shell cmd package compile -m speed -f tv.hearth.launcher    # or it stutters

**Now playing** (optional): a frosted card with the song, artwork and progress, on Home and in Control
Center, while something is playing. Press Up to reach it; OK pauses, left and right skip, holding OK
opens the app.

    scripts/install.sh <serial> --now-playing

Android only tells an app what is playing if it has **notification access**, so this gives Hearth that.
Hearth asks Android to send it no notifications (`disabled_filter_types` in the manifest, which you
can check) and has no code that reads one. To take it away:
`adb shell cmd notification disallow_listener tv.hearth.launcher/tv.hearth.launcher.now.NowListenerService`.

**Sounds:** a soft loop while you move, a click for OK and a tone for Back. Turn them off under Sounds
in Hearth's settings, or replace the 16-bit WAV files in `app/src/main/assets/sounds/`. They were made
with [ElevenLabs](https://elevenlabs.io) and are **not** covered by this project's MIT licence: see
`THIRD_PARTY_NOTICES.md` before reusing them.

**A spare remote button** (a TV maker's own, say) can open any app, once the Home button service is on:

    scripts/install.sh <serial> --button 4184=com.example.app

4184 is the TCL TV button on the remote this was tried with. To find another button's number, run
`adb logcat | grep keyCode=` and press it. To give the button back:
`adb shell settings delete global hearth_remote_button`.

Hearth asks for the posters permission the first time it opens. For the Home button, turn on
"Hearth Home button" under the TV's Accessibility settings.

## What to expect

- **Updating Hearth can switch the Home button off** on some TVs (seen on the TCL). Run
  `scripts/install.sh <serial> --home` again.
- **After the TV restarts, some TVs (the TCL it was tried on) stop the Home button service and Home
  goes back to Google TV.** There is no fix yet. See [device notes](docs/device-notes.md).
- Do not disable Google's launcher to work around it: on a TCL this can leave the remote unable to
  reach Settings.
- Posters are only what each app chooses to publish. On the test TV Netflix published only
  "continue watching", while Apple TV, Disney+, Prime Video, YouTube and Tubi published recommendations.
- Hearth's own screensaver shows photographs. Starting it from Control Center works; setting it as the
  TV's system screensaver has not been tested.
- Switching HDMI inputs from Control Center has not been tested.

## What it can and cannot do

| Permission | What for |
|---|---|
| `READ_TV_LISTINGS` | Read the posters other apps publish for the home screen |
| `INTERNET` | Fetch those posters' pictures, over https, from the addresses the apps gave |
| `REQUEST_DELETE_PACKAGES` | Let "Uninstall" open the system's own confirmation |

- Turn posters off (Control Center, Hearth, Posters from apps) and Hearth uses no network at all.
- The network is used in one file, `shelf/PosterImages.kt`. No analytics, ads, updater, web server or
  ADB client.
- The optional Home button service is handed the remote's key presses, as any such service is. It acts
  only on Home and on a spare button you name, reads nothing on screen, and stores and sends nothing.

The build fails if any other permission appears. Check an APK yourself:

    aapt2 dump permissions app-release.apk | scripts/check-permissions.sh

## Undo

    scripts/uninstall.sh <serial>

This gives back the Home button and your old screensaver and removes Hearth. Or on the TV: Settings,
Accessibility, turn off "Hearth Home button"; then Apps, Hearth, Uninstall.

## Make it yours

- **Your own picture for one app:** hold OK on it, "Change backdrop". Or copy `<package>.jpg` into the
  app's `backdrops` folder from a computer.
- **One picture behind everything:** Control Center, Hearth, Wallpaper.
- **Icons per row, top row, hidden apps:** Control Center, Hearth.

## Credits

Parts are adapted from [Aerial](https://github.com/pengchujin/aerial-tv) (MIT):
[notices](THIRD_PARTY_NOTICES.md). Photographs: [NASA](docs/CREDITS.md). Type: [Inter](https://rsms.me/inter/).

## Support

[Sponsor on GitHub](https://github.com/sponsors/Jakeintech)

## License

MIT. Not affiliated with or endorsed by Apple, Google, NASA, TCL or any app shown on your TV.
