# Marble Basic

The background called *Marble Basic* in the player. (*Marble Run*, with more kinds of track, is a later idea.)

A red and white marble runs down a graphite wall of glass tubes, lands on one with every beat and lights it. Nothing
else is drawn: no dust, rings, notes or halo. With lyrics on, the words stand in a column of their own on the left. The references are marble-run music videos: parallel dark tubes
that light up in a run of related colours, thin two-rail wires, one marble.

## The picture

Sizes are shares of the screen's height (H) or width (W).

| | |
|---|---|
| Tube | 0.085H across, 0.136W long, all leaning 40 degrees, open end down and to the left |
| Marble | 0.078H |
| Wall | `#3C3E40` above the middle to `#252729` at the edges, with a grain too fine to see that stops banding |
| Lit tube | full when struck, half after 5 beats, dark after 9 |
| Colour | the cover's own, see below |
| Wire | two rails 0.044H apart, clamped to both tubes, one to a row |

Rows run left (3 to 6 tubes, the last one reached by a wire) and back right (2 or 3). Over time the run drifts left, so
what has been played leaves up and to the right, away from the title card. The camera may not let a tube behind the card:
`MarbleWorld.TITLE_*` is that corner, and `NowScreen.MarbleInfo` must stay inside it.

### Colour

`shadesOf` finds up to three hues in the cover. A hue counts only if its share is at least a sixth of the strongest one's, so dark
leaves under an orange sky do not bring green. Each row of tubes is one of those hues walked 17 degrees to either side, lighter
towards yellow and deeper away from it: variations on one colour. Every other row is the strongest hue, and the rows between take
the others, which is where the contrast comes from. Oranges and golds stop at gold, because past it lies olive. A quiet passage is
deeper, a chorus brighter. A cover with no colour lights the tubes in pearl.

### Words

With lyrics on, the left 36% of the screen belongs to the title and the words from top to bottom. The run then stays between two
walls (`Course.room`) and no longer drifts. Room is kept from the start of a song; if no words come in 8 seconds the run takes the
whole screen. The size of the words follows the length of the line.

Wires follow the song (`Course.wire`): shorter and steeper when it is fast, longer and gentler when it is slow, drawn out in
a quiet passage, biggest in a chorus.

## The beat

The visualiser hands over its last 1024 samples whenever it is asked. Asked every 9.5 ms, the captures overlap, so nothing
is missed; the old 20 captures a second could not place a beat better than 50 ms. `Ear` turns them into an onset envelope,
`BeatClock` finds the tempo and the place of the beat, and `BeatHand` counts beats smoothly from there. The course is laid in
beats, so the marble is on time whenever the hand is.

With lyrics, quick words add landings on the half beat.

### Measured on the TV, 2026-12-15

The captures were saved by a throwaway build and joined into the audio they came from (one or two of 10,000 did not fit). The
landings logged by the app were compared with beats found in that audio with hindsight. Both use the 90 ms speaker delay the
app assumes (`OUTPUT_LAG_MILLIS`), so this does not test that number.

| Song | Landings within 40 ms of the beat |
|---|---|
| Pop rock, not used for tuning, on the TV | 95% of 160 on the beat, 97% of 30 on words; median error 5 ms |
| Electronic, 144 a minute, replayed through the same code | 100% |
| Electronic, 128 a minute with a long bare passage, replayed | 88%; the misses are in the bare passage |
| Folk, played without a click, replayed | 69%; off until the tempo is found and where it drifts |
| Hip-hop, replayed, starting in the song before | 71%; right once the tempo is found |

Finding the tempo takes 4 seconds at least, and up to about 15 when the rhythm is dotted. Until then the marble keeps a steady
pace of its own.

Frames: one shown every 16.7 ms (median and 90th percentile of 119 in a row), none janky in 487. Start to finish a frame takes
28 ms by `gfxinfo`; it was 38.

To see the landings: `adb shell setprop log.tag.HearthSync DEBUG`, then `adb logcat -s HearthSync`.

## Making the pictures

    blender -b -P tools/blender/render_instrument.py -- OUT
    python3 tools/blender/pack_instrument.py OUT app/src/main/res/drawable-nodpi

The second needs numpy and Pillow. The wires are drawn by the app, because each one is different.
