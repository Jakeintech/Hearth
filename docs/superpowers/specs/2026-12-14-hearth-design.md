# Hearth: design (2026-12-14, awaiting approval)

## Why
The stock Google TV home screen looks too Android and feels slow. Hearth should feel
like a luxury set-top box: calm, large artwork, glass, smooth focus, no ads.
Open source (MIT) so others can reuse it.

## Goals
- Look and move like a current tvOS home screen (Liquid Glass style).
- Fast on a 2.4 GB TV. Targets (proposed), measured on the device: 95% of frames
  under 16 ms while moving focus; home visible within 0.5 s of pressing Home when warm.
- Secure by construction: **no INTERNET permission**, no ADB client, no web server,
  no self-updater, no keep-alive tricks, no analytics. CI fails if the built APK
  declares a permission outside an allow-list.
- English, small, readable modules that a stranger can reuse.

## Non-goals (v1)
Restyling Settings or streaming apps; live show recommendations; weather; phone
remote or upload; in-app updates; other TV brands (welcome, not tested); Play Store.

## Anti-goals
Looks like Android with a skin. Stutters. Leaves the owner unable to get back to the
stock home screen. Ships Apple artwork, fonts, videos or app logos.

## Approaches
1. Install an existing launcher: free and quick; extra privileges, not ours.
2. Fork one: fast start; inherits large coupled files and features we do not want.
3. **New app, copying only reviewed parts from two MIT projects (chosen).** More work,
   but small, auditable and organized our way.

## What gets built
- **Home:** top area showing artwork for the focused app, glass dock of favourites,
  app grid below. The artwork is a colour backdrop generated on the TV from the app's
  icon; the owner can replace it with their own image (copied over from a computer or
  picked from the TV's storage, using the system picker). Hold OK to move, hide, folder or uninstall.
- **Control panel:** clock, inputs, shortcuts into system Settings, screensaver.
  Only what works without extra permissions; the rest is left out.
- **Screensaver:** slow cross-fade of bundled openly licensed landscapes, with clock.
- **Settings:** wallpaper, icons per row, favourites.
- **Home button:** first try the normal default-launcher setting. If the TV refuses,
  an optional accessibility service that only sees the Home key. Documented undo.

## Sources
- [Aerial](https://github.com/pengchujin/aerial-tv) at 202f9d0: the Compose base.
  Copy layout storage, smooth corners, press/focus behaviour, theme; adapt tile
  motion, folders and the pre-blurred glass.
- [Tigris](https://github.com/lesnolie/Tigris) at 5e2f5ca: it uses classic Android
  views, so port its glass look and dock layout rather than paste them.
- Home screen, control panel, screensaver and Home takeover are written fresh.
- Copied files keep their copyright notice and are listed in THIRD_PARTY_NOTICES.md.
  Neither project's code is built or run.

## Builder's calls
Kotlin and Jetpack Compose, one app module, minimum Android version, package
`tv.hearth.launcher`, Inter font, dependency pinning and checksum verification.

## Settled after review (my calls, veto any)
- Setup may use one-time `adb` commands from a computer; the app itself has no ADB
  client. The stock launcher is never disabled without the owner's explicit yes.
- A brief flash of the stock home after boot is acceptable if the accessibility
  route is needed. If neither route takes over Home, stop and decide again.
- The control panel opens from Hearth's home screen only, not over other apps, so
  the accessibility service stays limited to the Home key.
- Test installs and measurements on the TV are agreed with the owner first.
## Constraints and unknowns
- Target: TCL Smart TV Pro, Google TV on Android 14, 1080p UI, 2.4 GB RAM.
- Agree a time with the owner before changing the Home button.
- Unproven, so spike first: taking over Home on this TV, switching inputs from a
  third-party app, and glass performance.

## Change, 2026-12-14: posters

The owner asked for apps' artwork on the home screen, as tvOS shows it, and accepted what it takes.
Hearth now holds `READ_TV_LISTINGS` (to read what apps publish to the TV) and `INTERNET` (only to fetch
those pictures, over https). This replaces the earlier "no INTERNET permission". Posters can be turned
off, which stops all network use. No other permission or connection was added.
