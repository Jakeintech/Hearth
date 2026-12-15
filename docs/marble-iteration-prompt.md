# One-shot prompt: iterate the Marble background with ChatGPT as design owner

> Done on 2026-12-15: the design owner passed it at 90/100. What was built, and the numbers, are in
> [the design record](design/2026-12-15-marble/README.md). The files and faults listed below are from before that.

Paste this into a coding agent that has this repository, Blender, adb access to a TV, and a browser logged in to ChatGPT.

---

You own the engineering of the **Marble** player background in Hearth (Android TV launcher). ChatGPT owns the design: it decides what the picture looks like, you build exactly that, measure it, and take the result back to it. Do not stop at "it compiles": stop when ChatGPT scores every acceptance line below as a pass on real TV screenshots.

## What exists (read these first)

- `app/src/main/java/tv/hearth/launcher/now/Marble.kt`: the world (`Course`, `MarbleWorld`) and the drawing (`scene`).
- `BeatClock.kt`: finds the song's pulse from heard hits; the marble lands on its predicted beats.
- `MarbleTrack.kt`: one landing per sung word (`WordTrack`); between words the marble follows the beat.
- `NowVisuals.kt` (`MarbleSky`), `AudioLevels.kt` (spectrum, hits, 90 ms output lag).
- Art in `app/src/main/res/drawable-nodpi/`: `fx_tube*.png` (dark glass tube + glow pass), `fx_ramp*.png` and `fx_rampglow*.png` (solid ramps from Kenney's CC0 Marble Kit, rendered in Blender), `fx_marble.png` (red and white marble).
- Blender scripts in `tools/blender/` build every sprite from source; the manifest of where each ramp's run starts and ends is baked into `RAMPS` in `Marble.kt`.
- Tests: `MarbleTest`, `WordTrackTest`, `BeatClockTest`. Keep them green, add one for every behaviour you change.

## The references (ChatGPT has them; re-open them yourself)

Marble-run music ASMR videos: dark charcoal ground; dark glass tubes lying at diagonals that light up in a different neon colour when hit, with a bright open end and a coloured glow on the ground; a solid red and white marble; the camera follows the marble down the course. Open the TikTok account `marblemusic4d` in the browser and look at real frames before each design round. Use frames, not memory.

## What is wrong right now (ChatGPT's first notes, from the owner)

1. The ramps are drawn as one stretched picture per slope. Their **angle and size do not follow the song**: they should be chosen and scaled from the music (fast section: short steep ramps; slow or instrumental: long gentle ramps; chorus: a big one), and every ramp must visibly connect the pad above to the pad below with the marble riding the run from the high end to the low end.
2. The picture is **too small on screen**. Stretch the course across the whole 16:9 frame: pads and ramps should reach near both side edges, with more of the course visible (5 to 7 upcoming pieces), a wider and slower camera, and the course centred so it never hides behind the title card at the top left.
3. The marble still feels **off the beat**. Landings must sit on the beat within 40 ms on the TV (measure it, see below), and the ramp rolls must start and end on beats.
4. Frame time is about 40 ms on the TCL TV (fill-rate bound). Do not make it worse. Half-resolution layers for anything soft.

## How to work (loop until ChatGPT passes it)

1. Brief ChatGPT with the references, the current TV screenshots, and the list above. Ask it for the design as numbers and pictures: ramp length and angle as a function of tempo and section, the screen layout, camera path, colours, and a score for every acceptance line. Ask it for sprite or storyboard images where useful; take its direction, apply or decline each point in writing.
2. Build it. Prefer assets that already exist: Kenney's Marble Kit (CC0) has `ramp-long-*`, `ramp-start-*`, `ramp-end-*`, `curve*`, `s-curve*`, `bend*`, `helix*`, `funnel*`, `bump*`: render more pieces with `tools/blender/render_ramps.py` instead of drawing new ones. Poly Haven (CC0) has HDRIs and materials. Do not invent what a CC0 asset gives you.
3. Verify on the TV, not in your head:
   - `./gradlew testDebugUnitTest assembleRelease` with `JAVA_HOME` set to JDK 17.
   - Install, open Now Playing, choose Backgrounds, Marble. Capture at least 8 frames across two songs, one with lyrics and one instrumental intro, and read every frame yourself.
   - Frame time: `adb shell dumpsys gfxinfo tv.hearth.launcher reset`, wait 8 s, read the 50th and 90th percentile.
   - Beat check: log hit times and landing times (`HearthSync` debug tag) and compute the offset to the nearest beat.
4. Send the frames and numbers back to ChatGPT. It scores each acceptance line pass or fail with a reason. Fix every fail. At most three rounds per line; if a line still fails, say what blocks it.

## Acceptance (ChatGPT scores each on real frames)

- The course fills the screen edge to edge; nothing important hides behind the title card.
- Every ramp joins two pads; its angle and length visibly follow the song; the marble rides it.
- Landings on the beat within 40 ms, measured; words shown on taps match the sung word.
- Tubes and ramps look like the references: dark glass, neon lit when hit, solid ramps with a lit run.
- 50th percentile frame time at or below 40 ms on the TV; no crash; Backgrounds tab loads.

## Rules that hold

- Public repo: no device serials, IP addresses, local paths, personal details or API keys in files or commits. No AI attribution in commits.
- The TV is shared with another session: message it before installing and when done; never send remote keys into the Google TV launcher; never force-stop Hearth.
- UI copy has no em dashes. Commit often, push the branch, check CI before you call it done.
