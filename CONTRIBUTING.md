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

Changes to the iOS capture helper should pass its tests, which render each
standard control on a simulator and check that it is found:

```sh
xcodebuild test -scheme TwinshotCapture -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
```

For changes that affect rendered screens, also run `examples/run-demo.sh`
(needs Xcode with a booted simulator, `xcodegen`, a JDK and `uv`) and include
the four results in the pull request.

## Layout

| Path | Contents |
|---|---|
| `src/twinshot/model.py` | Capture format |
| `src/twinshot/config.py` | Tolerances |
| `src/twinshot/align.py` | Row alignment of the target to the base |
| `src/twinshot/compare.py` | Masking, whole-screen pixel rule, text and control checks, explanations |
| `src/twinshot/approvals.py` | Approved differences |
| `src/twinshot/report.py` | JSON and image reports |
| `android/capture` | Compose capture helper (Robolectric) |
| `ios/Sources/TwinshotCapture` | SwiftUI capture helper (Swift package) |
| `ios/Tests/TwinshotCaptureTests` | Which standard iOS controls the helper finds |
| `fonts/` | Test fonts (whole-pixel line metrics, blank twins), their source and the script that makes them |
| `examples/` | Compose and SwiftUI sample apps |

## Principles

- Nothing is listed per element. Masking comes from what the toolkit
  exposes; intended differences are approvals, reviewed like code.
- When in doubt, compare. A false finding is visible and can be approved;
  a silent skip is not.
- Every finding must point at one area, text or control and say what differs.
