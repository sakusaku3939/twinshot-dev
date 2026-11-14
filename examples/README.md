# Example: one profile screen, two platforms

`android/` (Jetpack Compose) and `ios/` (SwiftUI) implement the same screen
from the spec below. Neither sets element ids. Each app routes its text
styling through one entry point (`AppTheme` / `appFont`) so that tests can
render with the shared test font. Both screens take a flag that introduces
three deliberate differences:

| Difference | Box |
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

Rendered at 402×874 at 3x with Noto Sans on both sides (Robolectric 4.14,
iOS 26.5 simulator):

| Base → target | Result |
|---|---|
| Android → iOS | PASS, 0 findings, 90% of the screen pixel-compared |
| iOS → Android | PASS, 0 findings, 90% of the screen pixel-compared |
| Android → iOS (mutated) | FAIL: the three differences (button, all three stat tiles, chip) |
| iOS → Android (mutated) | FAIL: the three differences (button, two of three stat tiles, chip) |

Same font, measured on the matching pair:

- Text layout boxes agree within 0.7pt in position and size, except where the
  platforms define the box differently (a wrapped paragraph's width; a
  button title merged into the button on iOS). Drawn ink is compared instead.
- Boxes agree within 1pt; no pixel differs, even with `min_cluster_area = 1`.

In the "mutated" runs, the middle stat tile is 2.7pt wider on one side; it is
reported as an outline difference in one direction and falls within the 2pt
size tolerance in the other.
