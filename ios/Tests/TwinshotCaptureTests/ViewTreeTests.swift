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

    func testUndrawnTextIsNotAnElement() throws {
        let screens: [(String, AnyView, [String])] = [
            ("hidden", AnyView(VStack { Text("Hidden").hidden(); Text("Shown") }), ["Shown"]),
            ("opacity", AnyView(VStack { Text("Clear").opacity(0); Text("Faint").opacity(0.5); Text("Shown") }), ["Faint", "Shown"]),
            ("ancestor", AnyView(VStack { VStack { Text("Inner") }.opacity(0.5).opacity(0); Text("Shown") }), ["Shown"]),
        ]
        for (name, screen, expected) in screens {
            var texts: [ViewTree.Object] = []
            _ = try Twinshot.render(screen, size: CGSize(width: 402, height: 600), scale: 3) { root in
                texts = try ViewTree.read(root).text
            }
            XCTAssertEqual(texts.compactMap { $0["text"] as? String }.sorted(), expected.sorted(), name)
        }
        // The privacy redaction draws placeholder glyphs over the original text, which it hides.
        var texts: [ViewTree.Object] = []
        _ = try Twinshot.render(Text("Private").privacySensitive().redacted(reason: .privacy), size: CGSize(width: 402, height: 600), scale: 3) { root in
            texts = try ViewTree.read(root).text
        }
        XCTAssertEqual(texts.count, 1)
        XCTAssertNotEqual(texts.first?["text"] as? String, "Private")
    }

    /// Presented content is drawn by UIKit apart from the screen and is not
    /// captured; the capture says so with an unchecked note, so the comparison
    /// does not pass the screen without someone looking at that content.
    func testPresentedSheetIsNoted() throws {
        func notes(_ view: some View) throws -> [String] {
            let out = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
            defer { try? FileManager.default.removeItem(at: out) }
            try Twinshot.capture(size: CGSize(width: 402, height: 600), to: out) { view }
            let data = try Data(contentsOf: out.appendingPathComponent("capture.json"))
            let capture = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
            let notes = try XCTUnwrap(capture["notes"] as? [[String: String]])
            XCTAssertEqual(notes.map { $0["kind"] }, notes.map { _ in "unchecked" })
            return notes.compactMap { $0["message"] }
        }
        let sheet = "the preview presents a sheet; presented content is not captured, only the screen under it; preview that content directly to compare it"
        XCTAssertEqual(try notes(Color.white.sheet(isPresented: .constant(true)) { Text("Help") }), [sheet])
        XCTAssertEqual(try notes(Color.white.sheet(isPresented: .constant(true)) { Text("Help").presentationDetents([.medium]) }), [sheet])
        XCTAssertEqual(try notes(Color.white.fullScreenCover(isPresented: .constant(true)) { Text("Help") }).count, 1)
        XCTAssertEqual(try notes(Color.white.alert("Help", isPresented: .constant(true)) {}).count, 1)
        XCTAssertEqual(try notes(Color.white.sheet(isPresented: .constant(false)) { Text("Help") }), [])
        XCTAssertEqual(try notes(Text("Help")), [])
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
}
