@testable import ProfileApp
import SwiftUI
import TwinshotCapture
import XCTest

/// Renders each preview marked .twinshot(_:) at 402x874 at 3x with the shared test
/// font, for comparison with the Android rendering. Paths come from
/// TWINSHOT_OUT and TWINSHOT_FONTS (forwarded by xcodebuild as
/// TEST_RUNNER_TWINSHOT_*).
@MainActor
final class CaptureTests: XCTestCase {
    func testPreviews() throws {
        try Twinshot.capturePreviews(size: CGSize(width: 402, height: 874)) {
            $0.environment(\.appFontFaces, Twinshot.testFaces)
        }
    }
}
