import SwiftUI
@testable import TwinshotCapture
import XCTest

/// Text with characters the test font lacks would be drawn with each
/// platform's system font; such a capture fails instead of being written.
@MainActor
final class MissingGlyphTests: XCTestCase {
    private let fonts = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        .appendingPathComponent("../../../fonts").standardizedFileURL

    private func capture<Content: View>(@ViewBuilder _ content: () -> Content) throws -> (URL, Error?) {
        let directory = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        let glyphs = try TestFontGlyphs(directory: fonts)
        do {
            try Twinshot.capture(size: CGSize(width: 402, height: 300), to: directory, glyphs: glyphs, content: content)
            return (directory, nil)
        } catch {
            return (directory, error)
        }
    }

    func testReadsTheCharactersOfTheTestFont() throws {
        let glyphs = try TestFontGlyphs(directory: fonts)
        XCTAssertTrue(glyphs.has("A"))
        XCTAssertTrue(glyphs.has("ж"))
        XCTAssertFalse(glyphs.has("設"))
        XCTAssertFalse(glyphs.has("👋"))
    }

    func testTextTheTestFontDrawsIsCaptured() throws {
        let (directory, error) = try capture { Text(verbatim: "Settings 1 / 3 — ¿Qué?") }
        XCTAssertNil(error)
        XCTAssertTrue(FileManager.default.fileExists(atPath: directory.appendingPathComponent("capture.json").path))
    }

    func testJapaneseTextFailsWithTheJapaneseFontDirectory() throws {
        let (directory, error) = try capture {
            VStack {
                Text(verbatim: "Settings")
                Text(verbatim: "設定 1 / 3")
            }
        }
        let message = "\(try XCTUnwrap(error))"
        XCTAssertTrue(message.contains("\"設\" (U+8A2D), \"定\" (U+5B9A) in text \"設定 1 / 3\" at ("), message)
        XCTAssertFalse(message.contains("\"Settings\""), message)
        XCTAssertTrue(message.contains("set TWINSHOT_FONTS to \(fonts.appendingPathComponent("japanese").path)"), message)
        XCTAssertFalse(FileManager.default.fileExists(atPath: directory.path))
    }

    func testUIKitTextIsChecked() throws {
        let (directory, error) = try capture {
            NavigationStack { Text(verbatim: "Body").navigationTitle("設定") }
        }
        let message = "\(try XCTUnwrap(error))"
        XCTAssertTrue(message.contains("in text \"設定\""), message)
        XCTAssertFalse(FileManager.default.fileExists(atPath: directory.path))
    }

    func testOtherCharactersFailWithoutAFontToUse() throws {
        let (directory, error) = try capture { Text(verbatim: "Hello 👋") }
        let message = "\(try XCTUnwrap(error))"
        XCTAssertTrue(message.contains("\"👋\" (U+1F44B) in text \"Hello 👋\""), message)
        XCTAssertTrue(message.contains("no test font has these characters"), message)
        XCTAssertFalse(FileManager.default.fileExists(atPath: directory.path))
    }
}
