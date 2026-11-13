# Example: one profile screen, two platforms

`android/` (Jetpack Compose) and `ios/` (SwiftUI) implement the same screen
from the spec below, with system fonts and native switches on each side. Both
apps take a flag that introduces three deliberate differences:

| Difference | Element |
|---|---|
| Follow button color `#5B6CFF` → `#6C63FF` (ΔE 8) | `follow_button` |
| Stats spacing 12 → 8 | `stat`, `stat#2`, `stat#3` |
| Third chip color `#06D6A0` → `#2EC4B6` | `chip#3` |

Run everything with:

```sh
./run-demo.sh
```

## Spec

All values are dp/pt. Element ids are `testTag` on Android and
`accessibilityIdentifier` on iOS.

- Background `#F4F5FA`, content padded 16 inside the safe area, vertical spacing 12.
- `title`: "Profile", 28 bold, `#1B1F3B`.
- `profile_card`: white, radius 16, padding 16, spacing 16.
  - `avatar`: 64 circle, `#5B6CFF`.
  - `name`: "Ada Lovelace", 20 semibold. `bio`: 14 regular, `#5E6278`, wraps.
  - `follow_button`: full width, 44 high, radius 12, `#5B6CFF`, label "Follow" 16 semibold white.
- `stats`: three `stat` tiles, equal width, spacing 12, 76 high, radius 16, white.
  Each holds `stat_value` (20 bold) above `stat_label` (13 regular), spacing 2.
- `palette`: four 56×56 `chip`s, radius 14, spacing 12:
  `#FF6B6B`, `#FFD166`, `#06D6A0`, `#118AB2`.
- `notifications_row`: full width, 60 high, radius 16, white, horizontal padding 16.
  `notifications_label` (16 regular) on the left and a native switch
  `notifications_switch` on the right.

## Results

Measured on an iPhone 17 Pro simulator (iOS 27) and a Pixel 8a emulator set to
1206×2622 at density 480 (both 402×874 at 3x):

| Base → target | Result |
|---|---|
| Android → iOS | PASS, 79% of the screen pixel-compared |
| Android → iOS (mutated) | FAIL: exactly the three differences above |
| iOS → Android | PASS, 75% of the screen pixel-compared |
| iOS → Android (mutated) | FAIL: exactly the three differences above |

On the matching pair, the worst region differed in 0.1% of its pixels (mean
ΔE 0.3), against a failure threshold of 2% and ΔE 5.
