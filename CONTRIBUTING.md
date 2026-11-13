# Contributing

Thanks for helping. twinshot is a prototype, so issues that show a real
screen pair where it reports noise or misses a difference are the most
valuable contribution. Please attach both capture directories if you can.

## Setup

```sh
uv sync
uv run pytest
```

Tests draw synthetic screens (`tests/screens.py`) so they run anywhere. A
change to comparison behavior should come with a test that fails without it.

For changes that affect real-device behavior, also run
`examples/run-demo.sh` (needs Xcode with a booted 402×874pt simulator, an
Android emulator, `xcodegen`, `adb` and `uv`) and include the four results in
the pull request.

## Layout

| Path | Contents |
|---|---|
| `src/twinshot/model.py` | Capture format |
| `src/twinshot/config.py` | Modes, default rules, tolerances |
| `src/twinshot/compare.py` | Comparison engine |
| `src/twinshot/report.py` | JSON and image reports |
| `src/twinshot/capture/android.py` | adb adapter |
| `ios/Sources/TwinshotCapture` | XCUITest helper (Swift package) |
| `examples/` | Compose and SwiftUI sample apps |

## Principles

- Masking is decided by element kind, never by listing elements. Per-id
  overrides exist for intentional differences only.
- When in doubt, compare. A false finding is visible and can be overridden;
  a silent skip is not.
- Every finding must point at one element and say what to change.
