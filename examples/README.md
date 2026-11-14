# Example: one profile screen, two platforms

`android/` (Jetpack Compose) and `ios/` (SwiftUI) implement the same screen
from the spec below. Neither sets element ids. Each app routes its text
styling through one entry point (`AppTheme` / `appFont`) so that tests can
render with the shared test font. Both screens take a flag that introduces
three deliberate differences:

| Difference | Where |
|---|---|
| Follow button color `#5B6CFF` → `#6C63FF` (ΔE 8) | the button |
| Stats spacing 12 → 8 | the three stat tiles |
| Third chip color `#06D6A0` → `#2EC4B6` | the third chip |

Render and compare everything with:

```sh
./run-demo.sh
```

Android renders on the JVM (`./gradlew :app:testDebugUnitTest`), iOS in a
unit test on a booted simulator. No emulator is needed.
## Spec

All values are dp/pt.

- Background `#F4F5FA`, content padded 16, vertical spacing 12.
- Title "Profile", 28 bold, `#1B1F3B`.
- Profile card: white, radius 16, padding 16, spacing 16.
  - Avatar: 64 circle, `#5B6CFF`.
  - Name "Ada Lovelace", 20 semibold. Bio: 14 regular, `#5E6278`, wraps.
  - Follow button: full width, 44 high, radius 12, `#5B6CFF`, title "Follow" 16 semibold white.
- Stats: three tiles, equal width, spacing 12, 76 high, radius 16, white.
  Each holds a value (20 bold) above a label (13 regular), spacing 2.
- Palette: four 56×56 chips, radius 14, spacing 12:
  `#FF6B6B`, `#FFD166`, `#06D6A0`, `#118AB2`.
- Notifications row: full width, 60 high, radius 16, white, horizontal
  padding 16. Label "Notifications" (16 regular) on the left and a platform
  switch on the right.

## Results

Rendered at 402×874 at 3x with Noto Sans Twinshot on both sides
(Robolectric 4.14, iOS 26.5 simulator):

| Base → target | Result |
|---|---|
| Android → iOS | PASS, 0 findings, 91% of the screen pixel-compared |
| iOS → Android | PASS, 0 findings, 91% of the screen pixel-compared |
| Android → iOS (mutated) | FAIL: the three differences (button color; the stat tiles' edges, each with how far it moved; chip color) |
| iOS → Android (mutated) | FAIL: the same three differences |

## Japanese test screens

Also rendered on both platforms with Noto Sans Twinshot JP (not part of this
example's code): the same design on both sides, so 0 findings is right.

| Screen | Findings (both directions) |
|---|---|
| Long screen: wrapping paragraphs, 20-row list | 0 |
| List with a custom line height | 0 |
| 12 paragraphs of different lengths | 0 |
| Two columns of different heights | 0 |
| Text followed by a shape on the same line | 0 |
| List with fractional font sizes (13.5 / 15.5) | 13: the content drifts 12dp down in small steps; titles drawn about 2.7dp wider |
| Two columns with fractional font sizes | 20: the left column drifts on its own |

With the unadjusted font, the long screen drifted by up to 7.3dp, a pixel
per paragraph.
