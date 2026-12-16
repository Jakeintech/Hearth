# LUMEN

A marble, wrapped in the song's cover, on an endless run of lit blocks that is built live for whatever is playing. Nothing is rendered ahead of time, and
nothing is asked of any service: the TV works out the track, the marble's motion, the light and the camera as the music plays.

The app's code is in `app/src/main/java/tv/hearth/launcher/lumen/`, its shaders in `app/src/main/assets/lumen/`. There is no engine and no library: it is
OpenGL ES 3. This folder holds the first studies, in Python and Blender: the kit of stock pieces and the marble's motion. The app does not need it to
build, and its look has moved on since (the blocks were clear acrylic then).

| | |
|---|---|
| `track.py`, `check_kit.py` | the stock pieces as numbers, and the check that each is sound |
| `ride.py`, `plan.py` | the marble's motion over them, and a course from above |
| `studio.py`, `hero.py` | the first look, in Blender |

## What it goes by

| From | It takes | For |
|---|---|---|
| timed lyrics | lines that come back, long gaps | verses, choruses and pauses (`sections` in `Director.kt`) |
| the words themselves | mood, chants, colours that are sung about | the palette, the lettering and the first guess at a style (`Character.kt`) |
| single words | "down", "spin", "jump", "shake" ... | the move made on that word |
| the sound | tempo and beat; kicks, claps and notes, by the sixteenth of the bar they fall on (`Groove.kt`) | when things are struck, and the style once enough has been heard |
| the last time the song played | notes, fullness, and every kick and clap, as numbers only | strikes on the very sounds, drops that are not in the words, hills as high as the tune |

The scores of songs that have been heard stay on the TV, in the app's own files. No sound is kept.

## How a song gets a track of its own

`Style.kt` has eight kinds of run. A style is a few moves for the verse, a few for the chorus, one for the first beat of a chorus, and what the track is made of. A song keeps to
its style; its number turns the order about and gives it one move of its own. Each part of the song goes through its moves from the start whenever it comes round, so that the
second chorus has the track of the first.

From rhythm games: every strike is a sound that is there; the marble keeps to one part of the music for two bars at least; no two strikes come within a fifth of a second; what comes
next can be seen, by its edges, four beats ahead; the bar before a chorus is left empty and goes dark.

From whoever directed it, and worth keeping: nothing stands beside the track. If the music would lose nothing by a thing's going, it goes.

## How it keeps the beat

The marble's path and speed come from gravity alone: a solid ball rolling, with drag, free flight, and bars that give back part of a fall. It is shown at about
half its true speed. Almost every piece is cut to measure for the speed the marble has as it comes to it, so that each crest, hollow, landing and strike lies where
the marble will be on a beat (`Kit` in `Track.kt`). `Run.kt` tries pieces, rolls the marble over each, and keeps one that works and touches nothing. The tests
check that no height is gained from nowhere, that strikes fall on their beats, and that the track never runs through itself.

What is not physical: rolling drag is 0.065 of the marble's weight, where glass on plastic has about 0.01. With that a run as long as a song would race away.

## To look at it without a song

Install a debug build, then

    adb shell am start -n tv.hearth.launcher/.lumen.LumenPreview --ei seed 7 --es sing "'one line/another line'"

Code and pieces are under the repository's MIT licence. The letters are set in Outfit (SIL Open Font License, see `THIRD_PARTY_NOTICES.md`). Please do not add
music, lyrics, album art or pictures made from them.
