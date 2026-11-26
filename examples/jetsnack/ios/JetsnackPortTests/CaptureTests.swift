@testable import JetsnackPort
import SwiftUI
import TwinshotCapture
import XCTest

@MainActor
final class CaptureTests: XCTestCase {
    func testPreviews() throws {
        try Twinshot.capturePreviews(size: CGSize(width: 402, height: 874)) {
            $0.environment(\.appFontFaces, Twinshot.testFaces)
        }
    }
}
