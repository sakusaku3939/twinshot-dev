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

    /// Timers and relative dates show a string that depends on the time of the run;
    /// they are captured as text without a string, beside the other text.
    func testTimedTextHasFrameWithoutString() throws {
        let date = Date(timeIntervalSince1970: 1_700_000_000)
        let screen = VStack {
            Text("Plain")
            Text(date, style: .date)
            Text(date, style: .timer)
            Text(date, style: .relative)
            Text(date, style: .offset)
            Text(timerInterval: date...date.addingTimeInterval(60))
            Text("Ends in ") + Text(date, style: .timer)
        }
        var texts: [ViewTree.Object] = []
        _ = try Twinshot.render(screen, size: CGSize(width: 402, height: 600), scale: 3) { root in
            texts = try ViewTree.read(root).text
        }
        XCTAssertEqual(texts.count, 7, "\(texts)")
        XCTAssertTrue(texts.allSatisfy { !ViewTree.frame($0).isEmpty }, "\(texts)")
        let strings = texts.compactMap { $0["text"] as? String }
        XCTAssertEqual(strings.count, 2, "\(texts)")
        XCTAssertTrue(strings.contains("Plain"), "\(strings)")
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
