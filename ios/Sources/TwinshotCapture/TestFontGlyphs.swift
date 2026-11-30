import CoreText
import Foundation
import UIKit

/// The characters the test font in a directory has glyphs for, read from its
/// regular face (the faces share their characters).
///
/// Text with other characters would be drawn with each platform's own system
/// font, and differ for that reason only; ``check(_:)`` refuses it.
@MainActor
struct TestFontGlyphs {
    let directory: URL
    private let font: CTFont

    init(directory: URL) throws {
        self.directory = directory
        let url = directory.appendingPathComponent("NotoSansTwinshot-Regular.ttf")
        guard let descriptor = (CTFontManagerCreateFontDescriptorsFromURL(url as CFURL) as? [CTFontDescriptor])?.first else {
            throw Twinshot.CaptureError.missingGlyphs("cannot read the test font \(url.path)")
        }
        font = CTFontCreateWithFontDescriptor(descriptor, 17, nil)
    }

    func has(_ scalar: Unicode.Scalar) -> Bool {
        let characters = Array(String(scalar).utf16)
        var glyphs = [CGGlyph](repeating: 0, count: characters.count)
        return CTFontGetGlyphsForCharacters(font, characters, &glyphs, characters.count)
    }

    /// Throws when `texts` (text elements) contain characters other than
    /// controls that the test font lacks.
    func check(_ texts: [ViewTree.Object]) throws {
        var problems: [([Unicode.Scalar], String)] = []
        for element in texts {
            guard let text = element["text"] as? String else { continue }
            var missing: [Unicode.Scalar] = []
            for scalar in text.unicodeScalars where scalar.properties.generalCategory != .control && !has(scalar) && !missing.contains(scalar) {
                missing.append(scalar)
            }
            guard !missing.isEmpty else { continue }
            let frame = ViewTree.frame(element)
            let position = String(format: "(%.1f, %.1f)", frame.minX, frame.minY)
            problems.append((missing, "\(missing.map(Self.describe).joined(separator: ", ")) in text \"\(text)\" at \(position)"))
        }
        guard !problems.isEmpty else { return }
        let japanese = !has("あ") && problems.contains { $0.0.contains(where: Self.isJapanese) }
        let hint = japanese
            ? "for Japanese text, make the test fonts with Japanese glyphs (uv run --with fonttools python fonts/make_test_fonts.py --japanese) and set TWINSHOT_FONTS to \(directory.appendingPathComponent("japanese").path)"
            : "no test font has these characters; both platforms would draw them with their own system fonts"
        throw Twinshot.CaptureError.missingGlyphs(
            "the test font in \(directory.path) has no glyph for:\n" + problems.map { "  \($0.1)" }.joined(separator: "\n") + "\n\(hint)"
        )
    }

    static func describe(_ scalar: Unicode.Scalar) -> String {
        String(format: "\"%@\" (U+%04X)", String(scalar), scalar.value)
    }

    /// CJK symbols, kana, kanji and full-width forms.
    static func isJapanese(_ scalar: Unicode.Scalar) -> Bool {
        [0x3000...0x30FF, 0x3400...0x4DBF, 0x4E00...0x9FFF, 0xF900...0xFAFF, 0xFF00...0xFFEF, 0x20000...0x3FFFF].contains { $0.contains(scalar.value) }
    }

    /// Text UIKit draws (navigation titles, bar buttons, text fields), which
    /// SwiftUI's debug trees do not have.
    static func uiKitText(_ view: UIView, in root: UIView) -> [ViewTree.Object] {
        guard !view.isHidden, view.alpha > 0 else { return [] }
        let strings: [String?]
        switch view {
        case let label as UILabel: strings = [label.text]
        case let field as UITextField: strings = [field.text?.isEmpty == false ? field.text : field.placeholder]
        case let textView as UITextView: strings = [textView.text]
        default: strings = []
        }
        let frame = view.convert(view.bounds, to: root)
        let texts: [ViewTree.Object] = strings.compactMap { $0 }.filter { !$0.isEmpty }.map {
            ["kind": "text", "frame": [Double(frame.minX), Double(frame.minY), Double(frame.width), Double(frame.height)], "text": $0]
        }
        return texts + view.subviews.flatMap { uiKitText($0, in: root) }
    }
}
