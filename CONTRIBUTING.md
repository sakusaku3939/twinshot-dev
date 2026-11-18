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
standard control and exercise text extraction across hosting trees on a simulator:

```sh
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 xcodebuild test -scheme TwinshotCapture -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
```

For changes that affect rendered screens, also run `examples/run-demo.sh`
(needs Xcode with a booted simulator, `xcodegen`, a JDK and `uv`) and include
the four results in the pull request. Its app-hosted tests also verify that
the text frames cover rendered glyph pixels in plain views, lists, lazy
stacks, grids and nested scrolling. Package-only tests cannot check pixels
because their unhosted runner produces a blank drawHierarchy image.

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
| `ios/Tests/TwinshotCaptureTests` | Native controls, text trees, Unicode and capture failures |
| `fonts/` | Test fonts (whole-pixel line metrics), their source and the script that makes them |
| `examples/` | Compose and SwiftUI sample apps |

## Principles

- Nothing is listed per element. Masking comes from what the toolkit
  exposes; intended differences are approvals, reviewed like code.
- When in doubt, compare. A false finding is visible and can be approved;
  a silent skip is not.
- Every finding must point at one area, text or control and say what differs.
