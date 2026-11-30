import SwiftUI
@testable import TwinshotCapture
import XCTest

@MainActor
final class ViewTreeTests: XCTestCase {
    func testTextAcrossHostingTreesAndScrollCoordinates() throws {
        for (name, screen, expected) in ViewTreeFixtures.screens {
            var texts: [ViewTree.Object] = [], components: [ViewTree.Object] = []
            _ = try Twinshot.render(screen, size: CGSize(width: 402, height: 600), scale: 3) { root in
                let tree = try ViewTree.read(root)
                (texts, components) = (tree.text, tree.components)
            }
            XCTAssertEqual(Set(texts.compactMap { $0["text"] as? String }), Set(expected), name)
            XCTAssertEqual(texts.count, expected.count, "duplicates: \(name)")
            XCTAssertTrue(texts.allSatisfy { !ViewTree.frame($0).isEmpty }, name)
            if name == "plain" {
                XCTAssertTrue(components.contains { ($0["name"] as? String)?.hasSuffix("NamedCard") == true }, "\(components)")
            }
        }
    }

    func testExactUnicodeAndStyledRuns() throws {
        let strings = ["ばなな", "ぱなな", "土曜日", "士曜日", "128", "123", "Quote: \"Ada\" {braces}\nSecond line", "", "Emoji 👋", "Literal {\nraw\n} text"]
        let screen = VStack(alignment: .leading) {
            ForEach(strings.filter { !$0.isEmpty }, id: \.self) { Text(verbatim: $0) }
            Text("Hello ") + Text("world").bold()
        }
        var texts: [ViewTree.Object] = []
        _ = try Twinshot.render(screen, size: CGSize(width: 402, height: 600), scale: 3) { root in
            texts = try ViewTree.read(root).text
        }
        XCTAssertEqual(Set(texts.compactMap { $0["text"] as? String }), Set(strings.filter { !$0.isEmpty } + ["Hello world"]))
    }

    func testTrackingAndKerningText() throws {
        let screen = VStack(alignment: .leading) {
            Text("Spacing")
            Text("Spacing tracked").tracking(4)
            Text("Spacing kerned").kerning(4)
            Text("Mixed ") + Text("run").tracking(2)
        }
        var texts: [ViewTree.Object] = []
        _ = try Twinshot.render(screen, size: CGSize(width: 402, height: 600), scale: 3) { root in
            texts = try ViewTree.read(root).text
        }
        let frames = Dictionary(uniqueKeysWithValues: texts.map { ($0["text"] as! String, ViewTree.frame($0)) })
        XCTAssertEqual(Set(frames.keys), ["Spacing", "Spacing tracked", "Spacing kerned", "Mixed run"])
        let plain = try XCTUnwrap(frames["Spacing"])
        for name in ["Spacing tracked", "Spacing kerned"] {
            let rect = try XCTUnwrap(frames[name])
            XCTAssertEqual(rect.minX, plain.minX, name)
            XCTAssertGreaterThan(rect.minY, plain.maxY - 1, name)
            XCTAssertGreaterThan(rect.width, plain.width, name)
        }
    }

    func testEmptyTextIsNotAnElement() throws {
        let screen = VStack { Text(""); Text(verbatim: ""); Text("Shown") }
        var texts: [ViewTree.Object] = []
        _ = try Twinshot.render(screen, size: CGSize(width: 402, height: 600), scale: 3) { root in
            texts = try ViewTree.read(root).text
        }
        XCTAssertEqual(texts.map { $0["text"] as? String }, ["Shown"])
    }

    func testUnsupportedAttributedStringFails() {
        XCTAssertThrowsError(try ViewTree.plainText("not an attributed string"))
    }

    func testMissingLaunchSettingFailsBeforeRendering() throws {
        let old = getenv("SWIFTUI_VIEW_DEBUG").map { String(cString: $0) }
        unsetenv("SWIFTUI_VIEW_DEBUG")
        defer { if let old { setenv("SWIFTUI_VIEW_DEBUG", old, 1) } }
        let out = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        XCTAssertThrowsError(try Twinshot.capture(size: CGSize(width: 100, height: 100), to: out) { Text("Hello") }) {
            guard case Twinshot.CaptureError.debugDataUnavailable = $0 else { return XCTFail("\($0)") }
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: out.path))
    }
}
