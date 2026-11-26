import SwiftUI
@testable import TwinshotCapture
import XCTest

// Previews whose reading is checked below. They have no twinshot: name, so
// the capture test leaves them out.
#Preview("reading-named") {
    Text("named")
}

#Preview {
    Text("unnamed")
}

#Preview("reading-traits", traits: .landscapeLeft) {
    Text("traits")
}

/// Detects when an Xcode update breaks how `#Preview`s are listed and read,
/// which relies on internals (see Previews.swift).
@MainActor
final class PreviewReadingTests: XCTestCase {
    func testPreviewsAreListedWithTheirNamesAndTraits() throws {
        let entries = try Twinshot.previewEntries()
        let fixtures = entries.filter { $0.location.hasPrefix("PreviewReadingTests.swift:") }
        XCTAssertEqual(fixtures.map(\.name), ["reading-named", nil, "reading-traits"])
        XCTAssertEqual(fixtures.map(\.hasTraits), [false, false, true])
        XCTAssertEqual(Set(entries.compactMap(\.name)).intersection(["twinshot:profile", "twinshot:profile-mutated"]).count, 2)
    }

    func testPreviewViewsCanBeRead() throws {
        for entry in try Twinshot.previewEntries() {
            XCTAssertNoThrow(try Twinshot.previewView(entry.preview), entry.location)
        }
    }
}
