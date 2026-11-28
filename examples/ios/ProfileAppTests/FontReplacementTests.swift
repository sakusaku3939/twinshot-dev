import SwiftUI
@testable import TwinshotCapture
import XCTest

/// Detects when an iOS update breaks the font replacement of TwinshotFonts,
/// which relies on SwiftUI creating its fonts with CTFontCreateWithFontDescriptor.
///
/// Text in system fonts, text styles and custom fonts must render exactly like
/// text given the test font directly.
@MainActor
final class FontReplacementTests: XCTestCase {
    private func pixels(_ text: Text) -> Data? {
        let size = CGSize(width: 320, height: 40)
        let view = text.frame(width: size.width, height: size.height, alignment: .topLeading).background(Color.white)
        return Twinshot.render(view, size: size, scale: 3) { _ in }.pngData()
    }

    private func test(_ font: String, _ size: CGFloat) -> Font {
        .custom("NotoSansTwinshot-\(font)", fixedSize: size)
    }

    func testEveryFontRendersAsTheTestFont() {
        let text = "Hamburgefonstiv 0123"
        let cases: [(String, Font, Font)] = [
            ("default", .body, test("Regular", 17)),
            ("system", .system(size: 20), test("Regular", 20)),
            ("system medium", .system(size: 20, weight: .medium), test("Regular", 20)),
            ("system semibold", .system(size: 20, weight: .semibold), test("SemiBold", 20)),
            ("system bold", .system(size: 20, weight: .bold), test("Bold", 20)),
            ("system heavy", .system(size: 20, weight: .heavy), test("Bold", 20)),
            ("rounded", .system(size: 20, design: .rounded), test("Regular", 20)),
            ("headline", .headline, test("SemiBold", 17)),
            ("custom", .custom("Georgia", size: 20), test("Regular", 20)),
        ]
        for (name, font, expected) in cases {
            XCTAssertEqual(pixels(Text(text).font(font)), pixels(Text(text).font(expected)), name)
        }
        XCTAssertNotEqual(pixels(Text(text).font(test("Regular", 20))), pixels(Text(text).font(test("Bold", 20))), "the faces must differ")
    }

    func testCapturesRequireTheReplacement() {
        XCTAssertTrue(Twinshot.fontsReplaced())
    }
}
