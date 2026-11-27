@testable import ProfileApp
import SwiftUI
import TwinshotCapture
import XCTest

/// Renders each preview marked .twinshot(_:) at 402x874 at 3x with the shared
/// test font, for comparison with the Android rendering. Paths come from
/// TWINSHOT_OUT and TWINSHOT_FONTS (forwarded by xcodebuild as
/// TEST_RUNNER_TWINSHOT_*); TwinshotFonts is loaded with
/// TEST_RUNNER_DYLD_INSERT_LIBRARIES (see examples/run-demo.sh).
@MainActor
final class CaptureTests: XCTestCase {
    func testPreviews() throws {
        try Twinshot.capturePreviews(size: CGSize(width: 402, height: 874))
    }
}
