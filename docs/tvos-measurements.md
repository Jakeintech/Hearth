# tvOS measurements

Measured on the tvOS 27.2 simulator (Apple TV 4K) at 960x540, where one point there is half a tvOS point
and equals one dp on a 1080p Android TV. Numbers only; no Apple artwork is kept in this repository.

| Element | Value |
|---|---|
| Home: side margin | 45 |
| Home: tile | 125 x 75, 24 apart, corner about 14 |
| Home: focused tile | 152 x 91 (1.21x) |
| Dock shelf | inset 20 from the sides, y 393 to 506 |
| Hold menu | about 234 wide, left edge on the tile's, centred on it; rows about 38; focused row is a white pill |
| Edit mode | the held tile rocks slightly; no outline |
| Control Center | right inset 38; large tile 103 square; pills 104 x 48; round buttons 48; 8 apart |

## Scrolling and the remote

Read from the focused element's frame after each press, with 26 apps.

- The dock is the resting page. Leaving it moves the page up 362: dock at 50, first row at 180, rows 130 apart.
- After that the page moves only when the focused row's top would pass 376 going down, or 90 going up.
- At rest the first grid row peeks 15 higher than its scrolled spacing.
- Scrolled, the dock's art is gone, the ground is near black and the shelf is plain grey.
- Rows do not wrap. Down into a short last row takes its end.
- Back goes to the first app; Back again starts the screensaver. The TV button goes to the first app.

## Top shelf: what is drawn when

Captured with a test app that supplies each style of top shelf.

| State | Full-screen art ("carousel") | Cards ("sectioned") |
|---|---|---|
| Dock app focused | art fills the screen, dock tinted by it, "up for full screen" hint, no cards; moves on every 10 s or so | plain dark ground, section title, two large cards (about 420 x 236, 30 apart) above a grey dock; does not move on |
| Up | art alone: arrows, page dots, no dock or clock | focus into the cards; only the focused card is titled |
| Left, right | previous or next, no wrap | along the cards |
| Down | hides arrows and dots, stays | back to the dock |
| Back (Menu) | back to the dock app | back to the dock app |

An app with no top shelf shows a still picture of its own.

