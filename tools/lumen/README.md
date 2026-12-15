# LUMEN

A glass marble on an endless run of clear acrylic track, lit from inside by strips of LEDs, built live for whatever song is
playing. Nothing is rendered ahead of time and nothing comes from the network: the TV works out the track, the marble's motion and
the light as the music plays.

This folder is where the track and its look were worked out. The app does not need it to build.

| | |
|---|---|
| `track.py` | the 22 pieces as numbers: paths, cross-section, light strips, and solid bodies swept along them |
| `check_kit.py` | checks each: closed solid, strips sealed inside, never uphill, level ends, room for the marble |
| `ride.py` | the marble's motion, and which speeds each piece works at |
| `plan.py` | a course from above, and where it would run into itself |
| `studio.py`, `hero.py` | the pieces in Blender: acrylic, strips, marble, room; and the still the look is set by |
| `live.py` | the same still drawn with the app's own shaders, to hold beside Blender's |

    python3 check_kit.py                              # numpy
    python3 ride.py                                   # numpy
    blender -b -P hero.py -- hero.png 256 100         # Blender 5; a minute on an M5 Pro
    python3 live.py live.png hero.png                 # numpy, Pillow, moderngl

## How it works in the app

`app/src/main/java/tv/hearth/launcher/lumen/`, with its shaders in `app/src/main/assets/lumen/`. No engine and no library: OpenGL
ES 3 and about a thousand lines.

- **Track.kt** has the same pieces. There are no model files; the app makes the meshes when it starts.
- **Run.kt** lays track ahead of the marble. It tries each piece the music suggests, rolls the marble over it, and keeps one it can
  really run that does not touch the rest: calm, level pieces in quiet passages, falls, spirals and jumps in a chorus.
- **Lumen.kt** shows the marble where the beat says it is, lights the strips and moves the eye.
- **LumenRenderer.kt** draws it: the run mirrored in the floor, the glare round the lights, and the picture.

**On the beat without cheating.** The marble's path and speed come from gravity alone. It is *shown* at about 0.4 of its true speed, so
that it has the weight of something large, and that share breathes a little so that the marble enters every piece on a beat.

**Glass without ray tracing.** `body.frag` bends the line of sight as it enters the acrylic and works out, in the cross-section,
how near it passes a strip or a strip's mirror image in the walls. The lines of light and bright edges come out of that.

## What is not physical

- Rolling resistance is 0.065 of the marble's weight. Glass on acrylic has about 0.01. With that, a run as long as a song would
  race away.
- Two rising pieces are not in the kit. The marble climbs them on the speed it has.
- A marble that hops off a crest lands without bouncing.

## Adding a piece

Add it to `MODULES` in `track.py` and to `Kit` in `Track.kt`. It has to start at the origin heading +X, and start and end level. Run
`check_kit.py` and the app's tests, then give it a place in `Run.wishes`.

To look at Lumen without a song, install a debug build and run
`adb shell am start -n tv.hearth.launcher/.lumen.LumenPreview --ei seed 7`.

Code and pieces are under the repository's MIT licence. Please do not add music, album art or pictures made from them.
