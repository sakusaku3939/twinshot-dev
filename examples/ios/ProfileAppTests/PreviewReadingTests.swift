import SwiftUI
@testable import TwinshotCapture
import UIKit
import XCTest

// Previews whose reading is checked below. They are not marked, so the
// capture test leaves them out.
#Preview("reading-named") {
    Text("named")
}

#Preview {
    Text("unnamed")
}

#Preview("reading-traits", traits: .landscapeLeft) {
    Text("traits")
}

#Preview("reading-uikit") {
    UIViewController()
}

/// Detects when an Xcode update breaks how `#Preview`s are listed and read,
/// which relies on internals (see Previews.swift).
@MainActor
final class PreviewReadingTests: XCTestCase {
    func testPreviewsAreListedWithTheirKindAndTraits() throws {
        let fixtures = try Twinshot.previewEntries().filter { $0.location.hasPrefix("PreviewReadingTests.swift:") }
        XCTAssertEqual(fixtures.map(\.isView), [true, true, true, false])
        XCTAssertEqual(fixtures.map(\.hasTraits), [false, false, true, false])
    }

    func testMarksAreReadFromTheAppsPreviews() throws {
        let screens = try Twinshot.previewEntries().filter(\.isView).compactMap { entry in
            Twinshot.markedScreen(try Twinshot.previewView(entry.preview), size: CGSize(width: 402, height: 874))
        }
        XCTAssertEqual(Set(screens), ["profile", "profile-mutated"])
    }
}
