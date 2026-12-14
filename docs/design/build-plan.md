# Hearth v1 Implementation Plan


**Goal:** A tvOS-inspired, offline home screen for Google TV, with a control panel, screensaver and settings.

**Architecture:** One Kotlin/Compose app module. Pure logic (layout, navigation, colour, key decisions) lives in plain functions with JVM tests; Android glue stays thin. Glass is a pre-blurred copy of the backdrop, never live blur.

**Tech Stack:** Kotlin 2.5.0, Jetpack Compose (BOM 2026.12.00), AGP 9.5.3 (built-in Kotlin), Gradle 9.9.4, JDK 17, JUnit4 + Robolectric 4.18.1.

**Spec:** `docs/design/spec.md`

## Global Constraints

- Package and applicationId `tv.hearth.launcher`; minSdk 31, targetSdk 34, compileSdk 36 (raise only if a dependency's build error demands it).
- No ADB client, web server, self-updater, keep-alive, or analytics. `INTERNET` only for poster pictures (spec change of 2026-12-14).
- Allowed permissions, exactly: `android.permission.REQUEST_DELETE_PACKAGES`, `tv.hearth.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`. Apps are listed through `<queries>`, not `QUERY_ALL_PACKAGES`.
- Dependencies: AndroidX and Compose only; versions pinned, `gradle/verification-metadata.xml` checked in.
- English strings in `res/values/strings.xml`. No Apple artwork, fonts, videos or app logos. Font: Inter (OFL, licence file included).
- Targets: 95th percentile frame under 16 ms while moving focus; warm Home under 500 ms.
- Upstream code is read from `../hearth-upstream/` (Aerial `202f9d0`, Tigris `5e2f5ca`), outside this repo. Never build or run it. Adapted files start with `// Adapted from <project> (MIT). See THIRD_PARTY_NOTICES.md`.
- Public repo: no device serials, IP addresses or local paths in commits. Author is the GitHub no-reply address already set in the repo.
- TV installs and Home-button changes happen only at a time the owner agrees. Never disable the Google launcher without the owner's explicit yes.

## Review Focus

1. An app is updated or uninstalled while focused or in a folder: it keeps its place if it returns, focus moves to a neighbour, nothing crashes. (Tasks 3, 6)
2. Holding OK opens the tile menu and releasing it neither launches the app nor picks a menu item. (Task 4)
3. Hearth fails to start: the Home key falls through to the system, so the owner is never trapped. (Task 2)
4. The owner's backdrop image is huge or not an image: downsampled or rejected, no crash. (Task 5)
5. Zero apps, one app, or everything hidden: the panel and Settings stay reachable and hidden apps can be restored. (Tasks 6, 10)

---

### Task 1: Toolchain, empty app and permission gate

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `app/build.gradle.kts`, `gradle/wrapper/*`, `gradlew`, `gradlew.bat`, `gradle/verification-metadata.xml`
- Create: `app/src/main/AndroidManifest.xml`, `app/src/main/java/tv/hearth/launcher/HomeActivity.kt`, `app/src/main/res/{values/strings.xml,drawable/banner.xml}`
- Create: `scripts/check-permissions.sh`, `scripts/allowed-permissions.txt`, `scripts/check-permissions.test.sh`, `.github/workflows/build.yml`

**Interfaces:**
- Produces: `HomeActivity : ComponentActivity` with intent filters `MAIN` + `HOME`/`DEFAULT` and `MAIN` + `LEANBACK_LAUNCHER`; `scripts/check-permissions.sh` reads `aapt2 dump permissions` output on stdin, exits 1 and names any permission not in the allow-list.

- [ ] **Step 1: Install tools.** `brew install openjdk@17 && brew install --cask android-commandlinetools`, then `sdkmanager "platform-tools" "platforms;android-36" "build-tools;36.0.0"`. Check `node -v` still works afterwards.
- [ ] **Step 2: Write the failing permission-gate test**

```bash
#!/bin/sh
# scripts/check-permissions.test.sh
cd "$(dirname "$0")"
printf "package: tv.hearth.launcher\nuses-permission: name='android.permission.REQUEST_DELETE_PACKAGES'\n" | ./check-permissions.sh || exit 1
printf "uses-permission: name='android.permission.INTERNET'\n" | ./check-permissions.sh && exit 1
printf "" | ./check-permissions.sh && exit 1   # empty dump means aapt2 failed
echo PASS
```

- [ ] **Step 3: Run it, expect failure** (`sh scripts/check-permissions.test.sh`, script missing).
- [ ] **Step 4: Write the script and allow-list**, rerun, expect `PASS`.
- [ ] **Step 5: Create the Gradle project** with `android:allowBackup="false"`, `<queries>` for `LEANBACK_LAUNCHER` and `LAUNCHER`, `uses-feature leanback` and `touchscreen required="false"`. Set `distributionSha256Sum` in the wrapper from `https://services.gradle.org/distributions/gradle-9.9.4-bin.zip.sha256`. Generate verification metadata with `./gradlew --write-verification-metadata sha256 assembleDebug testDebugUnitTest`.
- [ ] **Step 6: Verify.** `./gradlew assembleDebug testDebugUnitTest` succeeds, and `aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk | scripts/check-permissions.sh` exits 0.
- [ ] **Step 7: CI** on `ubuntu-latest`: the permission test, the build, unit tests, the permission gate on the APK.
- [ ] **Step 8: Commit and push**; confirm the workflow is green (`gh run watch`).

---

### Task 2: Home takeover and device spikes (go/no-go gate)

**Files:**
- Create: `app/src/main/java/tv/hearth/launcher/home/{HomeKey.kt,HomeKeyService.kt}`, `app/src/main/res/xml/home_key_service.xml`
- Create: `docs/device-notes.md`
- Test: `app/src/test/java/tv/hearth/launcher/home/HomeKeyTest.kt`

**Interfaces:**
- Produces: `enum class KeyDecision { Pass, Consume, ConsumeAndOpen }`; `fun homeKeyDecision(keyCode: Int, action: Int, canOpen: Boolean): KeyDecision`

- [ ] **Step 1: Failing test**

```kotlin
@Test fun homeKeyDecision_onlyTakesHome_andOnlyWhenHearthCanOpen() {
    assertEquals(Consume, homeKeyDecision(KEYCODE_HOME, ACTION_DOWN, canOpen = true))
    assertEquals(ConsumeAndOpen, homeKeyDecision(KEYCODE_HOME, ACTION_UP, canOpen = true))
    assertEquals(Pass, homeKeyDecision(KEYCODE_HOME, ACTION_UP, canOpen = false))
    assertEquals(Pass, homeKeyDecision(KEYCODE_BACK, ACTION_UP, canOpen = true))
}
```

- [ ] **Step 2: Run** `./gradlew testDebugUnitTest --tests '*HomeKeyTest'`, expect FAIL.
- [ ] **Step 3: Implement** the function and the service. Service config: `canRequestFilterKeyEvents="true"`, `flagRequestFilterKeyEvents`, `canRetrieveWindowContent="false"`, no event types subscribed beyond what the platform requires. `canOpen` is false if starting `HomeActivity` threw last time.
- [ ] **Step 4: Run**, expect PASS. Commit.
- [ ] **Step 5: Agree a time with the owner, then on the TV** record each result in `docs/device-notes.md` (no serials or addresses):
  - Note the current home (`cmd package resolve-activity --brief -c android.intent.category.HOME -a android.intent.action.MAIN`) and the value of `settings get secure enabled_accessibility_services`.
  - Route A: `cmd package set-home-activity tv.hearth.launcher/.HomeActivity`; press Home on the physical remote, reboot, wake from standby.
  - Route B (if A fails): append `tv.hearth.launcher/.home.HomeKeyService` to the accessibility list (keep existing entries), repeat the same checks.
  - Inputs: `dumpsys tv_input` for HDMI input ids; start `ACTION_VIEW` on each passthrough URI and see whether the picture switches.
  - Picker: `cmd package query-activities -a android.intent.action.OPEN_DOCUMENT -t 'image/*'`.
  - Push a file to `/sdcard/Android/data/tv.hearth.launcher/files/backdrops/` and confirm it lands.
- [ ] **Step 6: Restore** the original home and accessibility list; confirm Home shows Google TV.
- [ ] **Step 7: Gate.** If A and B both fail, stop and ask the owner (option: disable the Google launcher, or keep Hearth as an app). If inputs fail, drop the inputs row in Task 8. Commit the notes.

---

### Task 3: App list and layout

**Files:**
- Create: `app/src/main/java/tv/hearth/launcher/apps/{AppEntry.kt,AppRepository.kt,LayoutStore.kt}`, `THIRD_PARTY_NOTICES.md`
- Test: `app/src/test/java/tv/hearth/launcher/apps/LayoutStoreTest.kt`

**Interfaces:**
- Produces: `data class AppEntry(val key: String, val label: String, val activity: String)` (`key` is the package name, or `folder:<id>`); `class AppRepository(context: Context) { fun load(): List<AppEntry> }`; `LayoutStore(context)` with Aerial's API: `arrange(all, folderTile): Arrangement`, `move`, `hide`, `unhide`, `putInFolder`, `takeOutOfFolder`, `moveInFolder`, `renameFolder`, `ungroup`, `folders`, `folderHolding`, plus `pinToDock(key: String)`.

- [ ] **Step 1: Failing tests** (Robolectric; `app(k)` builds an entry, `keys()` is `arrange(...).home.map { it.key }`):
  - `arrange_newApp_joinsAtEnd`
  - `arrange_missingThenReturned_keepsPlace`: order `[a,b,c]`; arrange without `b` → `[a,c]`; with `b` → `[a,b,c]`
  - `arrange_corruptFolderJson_startsWithNoFolders`
  - `arrange_emptyList_returnsEmptyHome`
  - `move_ontoLaterTile_shiftsBetween`: `[a,b,c]`, `move(a,c)` → `[b,c,a]`
  - `putInFolder_lastAppLeaves_folderRemoved`
  - `hide_thenUnhide_restoresPosition`
  - `pinToDock_movesToFront`
- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Adapt** Aerial `apps/LayoutStore.kt`: drop the China package defaults and pinned-input keys; default order is alphabetical; `AppRepository` queries leanback activities, then launcher-only ones, one per package, excluding Hearth.
- [ ] **Step 4: Run**, expect PASS.
- [ ] **Step 5: Add the notices** (copy each upstream `LICENSE` copyright line verbatim). Commit and push.

---

### Task 4: Look and focus primitives

**Files:**
- Create: `app/src/main/java/tv/hearth/launcher/ui/{Theme.kt,SmoothCorners.kt,Pressable.kt}`, `app/src/main/res/font/inter.ttf`, `licenses/Inter-OFL.txt`
- Test: `app/src/test/java/tv/hearth/launcher/ui/{PressableTest.kt,SmoothCornersTest.kt}`

**Interfaces:**
- Produces: `object Palette`, `object Motion`, `object Type`, `HearthTheme(content)`; `smoothRectPath`, `smoothMask`, `smoothRing`, `Modifier.smoothBackground`, `Modifier.smoothBorder` (Aerial signatures); `@Composable fun Pressable(onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, focusedScale: Float = 1.06f, label: String? = null, content: @Composable BoxScope.(PressState) -> Unit)`

- [ ] **Step 1: Failing tests** (Compose UI test on Robolectric):
  - `select_shortPress_clicksOnce`
  - `select_longPress_longClicksOnce_andReleaseDoesNotClick`: key down, repeat event, key up → `longClicks == 1`, `clicks == 0`
  - `select_keyUpWithoutKeyDownHere_doesNotClick`
  - `smoothRectPath_staysInsideItsRect` (path bounds within 0.5 px of a 200×100 rect)
- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Adapt** the three Aerial files (`ui/theme/Theme.kt`, `ui/components/SmoothCorners.kt`, `Pressable.kt`); replace `Sounds` with `View.playSoundEffect`, add `onLongClick` fired on the first repeat event.
- [ ] **Step 4: Run**, expect PASS. Commit and push.

---

### Task 5: Backdrops

**Files:**
- Create: `app/src/main/java/tv/hearth/launcher/backdrop/{BackdropColors.kt,BackdropStore.kt,Backdrop.kt}`
- Test: `app/src/test/java/tv/hearth/launcher/backdrop/{BackdropColorsTest.kt,BackdropStoreTest.kt}`

**Interfaces:**
- Produces: `data class BackdropColors(val top: Int, val bottom: Int)`; `fun backdropColors(pixels: IntArray): BackdropColors`; `fun sampleSize(width: Int, height: Int): Int`; `class BackdropStore(dir: File) { fun imageFor(key: String): File?; fun save(key: String, open: () -> InputStream?): Boolean; fun clear(key: String) }`; `@Composable fun Backdrop(app: AppEntry?, icon: Bitmap?, image: File?, modifier: Modifier)`. `dir` is `getExternalFilesDir("backdrops")`.

- [ ] **Step 1: Failing tests**
  - `colors_redIcon_givesRedDominantTop`
  - `colors_transparentOrGreyIcon_givesNeutral`: top == `0xFF1C1C1E`
  - `colors_whiteOrYellowIcon_keepsWhiteTextReadable`: relative luminance of both colours ≤ 0.183 (4.5:1)
  - `sampleSize_8kImage_is4`; `sampleSize_small_is1`
  - `save_notAnImage_returnsFalseAndKeepsOldImage`
  - `save_nullStream_returnsFalse`
- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Implement.** Colour: hue histogram over opaque, saturated pixels, then clamp lightness. `save` decodes bounds first, samples to fit 1920×1080, writes through a temp file. `Backdrop` cross-fades 400 ms and draws the owner image if present, else a gradient with the icon large and soft on the right.
- [ ] **Step 4: Run**, expect PASS. Commit and push.

---

### Task 6: Home screen

**Files:**
- Create: `app/src/main/java/tv/hearth/launcher/home/{HomeState.kt,HomeViewModel.kt,HomeScreen.kt,AppTile.kt,Glass.kt}`
- Modify: `HomeActivity.kt`
- Test: `app/src/test/java/tv/hearth/launcher/home/HomeStateTest.kt`

**Interfaces:**
- Consumes: `LayoutStore`, `AppRepository`, `Pressable`, `Backdrop`, `BackdropStore`
- Produces: `data class HomeState(val dock: List<AppEntry>, val rows: List<List<AppEntry>>, val focused: String?)`; `fun homeState(home: List<AppEntry>, columns: Int, focused: String?, lastIndex: Int): HomeState`; `HomeViewModel.reload()`, `.focus(key)`, `.launch(key): Boolean`; `@Composable fun GlassPanel(backdrop: ImageBitmap?, modifier: Modifier, content: @Composable () -> Unit)`

- [ ] **Step 1: Failing tests**
  - `dockIsFirstRow_restIsChunked`: 14 apps, 6 columns → dock 6, rows 6 and 2
  - `focusedAppRemoved_focusMovesToSameIndex`; past the end → last app
  - `noApps_emptyDockAndNullFocus`
- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Implement.** Backdrop fills the screen; glass dock sits low; grid scrolls up beneath. Tiles are 16:9, using the app's TV banner, else its icon centred on a plate. `GlassPanel` draws a once-downsampled (1/16) copy of the backdrop, a tint and a `smoothBorder` rim. Reload on package added/removed/changed. `launch` returns false and reloads if the activity is gone. A panel button at the top right is always present, even with no apps.
- [ ] **Step 4: Run**, expect PASS. Commit.
- [ ] **Step 5: Measure on the TV** (agreed time): `dumpsys gfxinfo tv.hearth.launcher reset`, 40 D-pad moves, read the 95th percentile; `am start -W` warm. Screenshot with `screencap` and look at it. Record numbers in `docs/device-notes.md`. Over target: fix before continuing (baseline profile first); never raise the target. Commit and push.

---

### Task 7: Arranging: move, hide, folders, uninstall

**Files:**
- Create: `home/{Edit.kt,TileMenu.kt,FolderView.kt}`; Modify: `home/{HomeScreen.kt,HomeViewModel.kt}`
- Test: `app/src/test/java/tv/hearth/launcher/home/EditTest.kt`

**Interfaces:**
- Produces: `enum class Dir { Up, Down, Left, Right }`; `fun neighbor(index: Int, dir: Dir, columns: Int, size: Int): Int?`; `HomeViewModel.move(dir)`, `.hide(key)`, `.addToFolder(key, folderId: String?)`, `.uninstall(key)`

- [ ] **Step 1: Failing test**

```kotlin
@Test fun neighbor_staysOnTheGrid() {
    assertNull(neighbor(0, Dir.Left, 6, 10))
    assertEquals(6, neighbor(0, Dir.Down, 6, 10))
    assertEquals(9, neighbor(5, Dir.Down, 6, 10))
    assertEquals(0, neighbor(6, Dir.Up, 6, 10))
    assertNull(neighbor(9, Dir.Right, 6, 10))
}
```

- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Implement** long-press menu (Move, Folder, Hide, Change backdrop, Clear backdrop, Uninstall), wiggle-free move mode ended by OK or Back, folder view adapted from Aerial `ui/home/FolderView.kt`. Uninstall (`ACTION_DELETE`) only for non-system apps. "Change backdrop" only when a picker resolves (Task 2).
- [ ] **Step 4: Run**, expect PASS. Check move and folders on the TV. Commit and push.

---

### Task 8: Control panel

**Files:**
- Create: `panel/{PanelItems.kt,ControlPanel.kt,Inputs.kt}`
- Test: `app/src/test/java/tv/hearth/launcher/panel/PanelItemsTest.kt`

**Interfaces:**
- Produces: `data class PanelItem(val id: String, val label: Int, val intent: Intent)`; `fun panelItems(candidates: List<PanelItem>, resolves: (Intent) -> Boolean): List<PanelItem>`; `fun passthroughInputs(context: Context): List<PanelItem>`; `@Composable fun ControlPanel(onClose: () -> Unit)`

- [ ] **Step 1: Failing tests:** `panelItems_dropsUnresolvableKeepsOrder`; `panelItems_nothingResolves_isEmpty`.
- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Implement** a right-side glass panel: clock in the device's 12/24-hour format, inputs (only if Task 2 passed), Wi-Fi, Bluetooth, all Settings, Start screensaver, Hearth Settings. Back closes and returns focus to the button.
- [ ] **Step 4: Run**, expect PASS. Check each item on the TV. Commit and push.

---

### Task 9: Screensaver

**Files:**
- Create: `saver/{Saver.kt,HearthDream.kt,SaverActivity.kt}`, `app/src/main/assets/saver/*.jpg`, `docs/CREDITS.md`
- Test: `app/src/test/java/tv/hearth/launcher/saver/CreditsTest.kt`

**Interfaces:**
- Produces: `@Composable fun Saver()`; `HearthDream : DreamService`; `SaverActivity` (used by the panel; any key finishes).

- [ ] **Step 1: Failing test** `everyBundledImage_hasACreditLine_withLicence`: `assets/saver` is not empty and each filename appears in `docs/CREDITS.md` with `CC0` or `Public domain`.
- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Add six 1920×1080 landscapes** that are CC0 or public domain (NASA, Wikimedia Commons), checking each file's licence page, with source links. Implement `Saver`: 20 s per image, 2 s cross-fade, slow zoom, clock. The dream must attach lifecycle and saved-state owners to its `ComposeView`.
- [ ] **Step 4: Run**, expect PASS. On the TV set it with `settings put secure screensaver_components tv.hearth.launcher/.saver.HearthDream` (note the old value first) and check it starts and exits. Commit and push.

---

### Task 10: Settings

**Files:**
- Create: `settings/{HearthSettings.kt,SettingsScreen.kt}`; Modify: `home/HomeViewModel.kt`
- Test: `app/src/test/java/tv/hearth/launcher/settings/HearthSettingsTest.kt`

**Interfaces:**
- Produces: `class HearthSettings(context: Context) { var columns: Int; var wallpaper: String? }` (`null` means per-app backdrops; otherwise a bundled saver asset name)

- [ ] **Step 1: Failing tests:** `columns_defaultsTo6`; `columns_outOfRange_clampsTo4..6`; `wallpaper_unknownAsset_readsAsNull`.
- [ ] **Step 2: Run**, expect FAIL.
- [ ] **Step 3: Implement** screens: Wallpaper, Icons per row, Favourites (`pinToDock`), Hidden apps (unhide), Go back to Google TV (shows the undo steps).
- [ ] **Step 4: Run**, expect PASS. With every app hidden on the TV, restore one. Commit and push.

---

### Task 11: Install, undo and docs

**Files:**
- Create: `scripts/install.sh`, `scripts/uninstall.sh`; Modify: `README.md`, `THIRD_PARTY_NOTICES.md`

**Interfaces:**
- Consumes: the Home route proven in Task 2.

- [ ] **Step 1:** `install.sh <serial> [--home]` installs the release APK; only `--home` changes the Home button, saving previous values to a local file. `uninstall.sh <serial>` restores them and removes the app. Both refuse to run without a serial.
- [ ] **Step 2:** README: what it is, the security promises and how to check them, build, install, undo, adding backdrops, credits, Sponsor link. Screenshots show no third-party app logos.
- [ ] **Step 3: Verify** on the TV: uninstall, confirm Google TV is Home; install with `--home`; press Home, reboot, wake. Run the full tests and the permission gate on the release APK. Commit and push; confirm CI green.
