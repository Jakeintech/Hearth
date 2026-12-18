# Hearth

A tvOS-inspired home screen for Google TV and Android TV. It also runs [on a Fire TV](#on-a-fire-tv), as an app.

![Hearth's Home screen](docs/images/home.jpg)

## What it does

- A large backdrop for the app in focus, a frosted top row and a grid below, scrolling as tvOS does.
- **Posters from your apps**, the two ways tvOS shows them: full-screen art that Up opens wider, or a row
  of large cards. Where an app says so: season and episode, time left, a progress bar. OK opens it.
- **Control Center** from the clock: screensaver, network, sound, inputs and settings.
- **Back** returns to the first app, and from there starts the screensaver.
- **Hold OK** on a tile to move it, make folders, hide it, change its backdrop or uninstall it.
- Optional: a **now playing** card, a **spare remote button** that opens any app, and soft **sounds**.

It is new, and needs Android 9 or later. It has been tried on one TV, a TCL Google TV on Android 14, and briefly on
one Fire TV. On the TCL, 95% of frames while scrolling took about 40 ms or less; Google TV's own home screen took
about 30 ms. It is not yet as quick as we want.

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

To update later: `git pull`, then step 3 again. An update can switch the Home button off, so keep
`--home` on the command.

## On a Fire TV

**The Home button stays with Amazon.** Press it and you get Amazon's home screen, as before. Hearth opens like any
other app, from Your Apps & Games. The install script changes nothing about Home on a Fire TV, with or without
`--home`, and never switches off Amazon's launcher. Do not do that by hand either: it can leave the TV with no home
screen to start.

1. **Allow your computer in.** Settings, then **Device & Software** (on a stick or box: **My Fire TV**), then
   **About**. Press the centre button on the device's name seven times. Go back one step, open
   **Developer Options**, and turn on **ADB debugging**.
2. **Connect and install** as above, without `--home`. The TV's address is under About, Network.

       adb connect <tv address>
       scripts/install.sh <serial>

Fire TVs list some of Amazon's internal parts as if they were apps, all with the same green robot for an icon. Hearth
hides those at first. It hides only what came with the TV and shows that robot: never something you installed, nor the
TV's settings or store. To bring one back: Control Center, Hearth, Hidden apps, and OK on its name.

**What has been tried,** on one Fire TV 4-Series with Fire OS 7 (Android 9), with a build made before the hiding
above: it installs, opens in about 4 seconds, lists the apps and moves around them (95% of frames took 36 ms or less).

**What has not been tested on a Fire TV:** the hiding, now playing, the player's moving backgrounds (*Lumen* asks the
most of the TV), the screensaver, sounds, Control Center, posters, a spare remote button (the script leaves that out),
and every other Fire TV model. Newer Fire TVs that run Vega OS instead of Fire OS cannot run Android apps, so not
Hearth either.

## Optional extras

Each is one more run of the install script, and they can be combined.

### Moving video screensaver

On the TV, install [Aerial Views](https://play.google.com/store/apps/details?id=com.neilturner.aerialviews)
from the Play Store (a separate open source app; on a TV without that store, from its own project page), then:

    scripts/install.sh <serial> --aerial-screensaver

It becomes the TV's screensaver, and Back on Hearth's first app plays it too. Without it Hearth shows its
own still photographs.

### Now playing

While something plays, a small glass capsule sits top centre on Home: the artwork, bars and a pause
mark. Press Up from the apps (on the app that is playing, one Up is enough) and it grows into a card
with previous, pause and next. Left and right move between the buttons, OK presses one, holding OK on
pause opens the app, and Right from the last button goes on to the clock. Up again opens the player
full screen.

    scripts/install.sh <serial> --now-playing

Android only tells an app what is playing if it has **notification access**, so this gives Hearth that.
Hearth asks Android to send it no notifications (`disabled_filter_types` in the manifest) and has no
code that reads one. Android 12 and later do as asked; older ones, a Fire TV on Fire OS 7 among them, do not know the
request and send them anyway, to code that ignores them. To take it away:

    adb shell cmd notification disallow_listener tv.hearth.launcher/tv.hearth.launcher.now.NowListenerService

**The full-screen player** has tabs along the top; Up reaches them and Left and Right choose:

- **Now Playing:** the artwork large, the song's name on the colour of its cover, bars rising from the
  foot of the screen, how far in, and glass controls. OK pauses, left and right skip.
- **Lyrics:** the line being sung, large at the top, each word lighting as it is sung, the next two
  small and close beneath. Only if turned on (below) and found.
- **Up Next:** the songs after this one, where the app shares its queue. OK plays the highlighted one.
  Apps that share no queue have no such tab.
- **Backgrounds:** a strip to choose the moving picture behind the player: *Colours* (a mesh of the
  artwork's own colours with light drifting over it), *Earth* (the bundled photographs, drifting closer),
  *Waves*, *Spectrum*, *Orbs* (glass orbs that drift and knock into each other), *Marble Basic* (a red
  and white marble runs down a wall of glass tubes and lights one with every beat, in the shades of the cover, with
  the lyrics beside it when they are on; with `--audio-reactive` it finds the beat of the real music, without it a
  steady pulse), *Lumen* (below; experimental) or *Still*. Down on this tab sets how intensely everything moves. The
  choice is kept.

**Lumen** wraps a marble in the song's cover and sends it down a run that the song itself lays out as it plays. Every song gets one of eight kinds of run, told from its
words and its rhythm: blocks to land on with every kick, a piano to fall down, a roller coaster of two rods, long ribbons, heavy slabs. The marble plays one part of the music
at a time, in the rhythm that is really there; the bass drop is a long fall on to one great block; and a chorus that comes back brings its track back with it. The words are
painted along the front of the track, each where the marble will be as it is sung, or lie on the floor or the wall where there is no front to paint on. Blocks wait at a tenth of
their light until the marble reaches them, and the light dies away behind it. Everything is worked out on the TV. It wants `--audio-reactive` (below) to hear the real music, and
draws itself smaller on a TV that cannot keep up. [How it works](tools/lumen/README.md).

| | |
|---|---|
| ![The marble circling down a funnel at the start of a song](docs/images/lumen-1.jpg) | ![A heavy blue slab, lit behind the marble and dark ahead](docs/images/lumen-2.jpg) |
| ![Blocks to land on, waiting in the dark](docs/images/lumen-3.jpg) | ![A block lit by the marble that has just left it](docs/images/lumen-4.jpg) |
| ![Words painted along the front of the track](docs/images/lumen-5.jpg) | ![A roller coaster of two rods, and its loop on the first beat of a chorus](docs/images/lumen-6.jpg) |

*The second, third and fourth were taken from a TCL TV while it played; the others are from the preview, with made-up words.*

**Following the music.** By default the bars and light move to a drawn rhythm, scaled by how lively the
lyrics are. To make them follow the real sound (each band of the spectrum, a lift on every kick, a fall
in quiet parts), install with:

    scripts/install.sh <serial> --audio-reactive

Android files "listen to what the TV is playing" under its **microphone** permission, so this grants
`RECORD_AUDIO`. Hearth does not open the microphone: it asks for the output mix (`Visualizer` on session 0),
turns it into a few dozen loudness numbers, draws them and keeps nothing. Some apps mark their audio as
not capturable, and then the bars stay flat. `scripts/uninstall.sh` revokes it again.

### Lyrics

Off until you turn it on: Control Center, Hearth, "Lyrics". Needs the now playing extra above.

Android does not tell Hearth the lyrics, so they come from [LRCLIB](https://lrclib.net), a free, open
database. **Turning this on sends the song's artist, title and length to lrclib.net**, only while the
player is open and only then. Nothing else is sent. Songs it does not have show no lyrics. The words
are community-contributed and still the writers' copyright: this is for watching on your own TV.

### A spare remote button

A TV maker's own button, say, can open any app. It needs the Home button service (`--home`).

    scripts/install.sh <serial> --button 4184=com.example.app

4184 is the TCL TV button on the remote this was tried with. To find another button's number, run
`adb logcat | grep keyCode=` and press it. To give the button back:
`adb shell settings delete global hearth_remote_button`.

### Sounds

A soft loop while you move, a click for OK and a tone for Back. Turn them off under Sounds in Hearth's
settings, or replace the 16-bit WAV files in `app/src/main/assets/sounds/`. They were made with
[ElevenLabs](https://elevenlabs.io) and are **not** covered by this project's MIT licence: see
[the notices](THIRD_PARTY_NOTICES.md) before reusing them.

## Make it yours

- **Your own picture for one app:** hold OK on it, "Change backdrop". Or copy `<package>.jpg` into the
  app's `backdrops` folder from a computer.
- **One picture behind everything:** Control Center, Hearth, Wallpaper.
- **Icons per row, top row, hidden apps, posters, sounds:** Control Center, Hearth.

![Hearth's settings](docs/images/settings.jpg)

## Known limits

- **Some TVs stop an app's services after a restart**, which would give Home back to Google TV. Hearth
  gets past this on the TCL it was tried on. If Home goes back to Google TV on yours, run
  `scripts/install.sh <serial> --home` again. See [device notes](docs/device-notes.md).
- Do not disable Google's launcher to work around it: on a TCL this can leave the remote unable to
  reach Settings.
- Posters are only what each app chooses to publish. On the test TV Netflix published only "continue
  watching", while Apple TV, Disney+, Prime Video, YouTube and Tubi published recommendations.
- Not tested: switching HDMI inputs from Control Center, and Hearth's own photographs as the TV's system
  screensaver.

## What it is allowed to do

| Access | What for |
|---|---|
| `READ_TV_LISTINGS` | Read the posters other apps publish for the home screen |
| `INTERNET` | Fetch posters' and album art's pictures, over https, from the addresses the apps gave |
| `REQUEST_DELETE_PACKAGES` | Let "Uninstall" open the system's own confirmation |
| `INTERNET`, for lyrics (optional, off by default) | Ask lrclib.net for a song's timed words |
| `RECORD_AUDIO`, `MODIFY_AUDIO_SETTINGS` (optional, off until `--audio-reactive`) | Measure the sound going out, for bars that follow the music; the microphone is not opened |
| Notification access (optional) | See what is playing. Android is asked to send no notifications (heeded from Android 12 on) |
| Accessibility service (optional) | Act on the Home key and on one spare button you name |

- Turn posters off and leave lyrics off, and Hearth uses no network at all. Without `--audio-reactive` it has no
  audio access at all.
- The network is used in two files: `shelf/PosterImages.kt` and `now/Lyrics.kt`. No analytics, ads, updater, web server or
  ADB client.
- The accessibility service is handed the remote's key presses, as any such service is. It reads nothing
  on screen, and stores and sends nothing.

The build fails if any other permission appears. Check an APK yourself:

    aapt2 dump permissions app-release.apk | scripts/check-permissions.sh

## Undo

    scripts/uninstall.sh <serial>

This gives back the Home button and your old screensaver and removes Hearth. Or on the TV: Settings,
Accessibility, turn off "Hearth Home button"; then Apps, Hearth, Uninstall.

## Installing an APK by hand

    ./gradlew assembleRelease
    adb install -r app/build/outputs/apk/release/app-release.apk
    adb shell cmd package compile -m speed -f tv.hearth.launcher    # or it stutters

Hearth asks for the posters permission the first time it opens. For the Home button, turn on
"Hearth Home button" under the TV's Accessibility settings.

## Credits

Parts are adapted from [Aerial](https://github.com/pengchujin/aerial-tv) (MIT):
[notices](THIRD_PARTY_NOTICES.md). Photographs: [NASA](docs/CREDITS.md). Type: [Inter](https://rsms.me/inter/).
The light layers behind the player (`app/src/main/res/drawable-nodpi/fx_*`: ribbons, ring) were generated with an image model
for this project; the Marble background was [modelled in Blender](docs/design/2026-12-15-marble/README.md).

## Support

[Sponsor on GitHub](https://github.com/sponsors/Jakeintech)

## License

MIT, apart from the sounds. Not affiliated with or endorsed by Apple, Google, NASA, TCL or any app shown
on your TV.
