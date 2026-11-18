import SwiftUI
@testable import TwinshotCapture
import XCTest

/// iOS controls are found by the UIKit class SwiftUI draws them with, which
/// Apple does not guarantee. Each standard control is rendered alone and must
/// be found as its kind, so an iOS release that changes this fails here.
@MainActor
final class NativeControlsTests: XCTestCase {
    private struct PillToggleStyle: ToggleStyle {
        func makeBody(configuration: Configuration) -> some View {
            HStack {
                configuration.label
                Spacer()
                Capsule().fill(.orange).frame(width: 44, height: 24)
            }
        }
    }

    private let date = Date(timeIntervalSince1970: 1_700_000_000)

    func testStandardControlsAreFound() {
        expect(["switch"], Toggle("Notifications", isOn: .constant(true)))
        expect(["switch"], Toggle("Notifications", isOn: .constant(false)).labelsHidden())
        expect(["switch"], Toggle("Notifications", isOn: .constant(true)).toggleStyle(.switch))
        expect(["switch"], Form { Toggle("Notifications", isOn: .constant(true)) }, height: 200)
        expect(["progress"], ProgressView(value: 0.4))
        expect(["progress"], ProgressView())
        expect(["slider"], Slider(value: .constant(0.3)))
        expect(["slider"], Stepper("Count", value: .constant(2)))
        expect(["picker"], Picker("Size", selection: .constant(1)) { Text("S").tag(0); Text("M").tag(1) }.pickerStyle(.segmented))
        expect(["picker"], Picker("Size", selection: .constant(1)) { Text("S").tag(0); Text("M").tag(1) }.pickerStyle(.wheel), height: 260)
        expect(["picker"], DatePicker("Date", selection: .constant(date), displayedComponents: .date))
        expect(["textfield"], TextField("Name", text: .constant("Ada")))
        expect(["textfield"], TextField("Name", text: .constant("Ada")).textFieldStyle(.roundedBorder))
        expect(["textfield"], SecureField("Password", text: .constant("secret")))
        expect(["textfield"], TextEditor(text: .constant("Notes")).frame(height: 100), height: 140)
    }

    func testAppDrawnViewsAreNotControls() {
        expect([], Toggle("Notifications", isOn: .constant(true)).toggleStyle(PillToggleStyle()))
        expect([], Toggle("Bold", isOn: .constant(true)).toggleStyle(.button))
        expect([], Button("Follow") {})
        expect([], Capsule().fill(.green).frame(width: 51, height: 31))
    }

    /// Not found: compared as pixels, so they show up as differences.
    func testKnownUnfoundControls() {
        expect([], Picker("Size", selection: .constant(1)) { Text("S").tag(0); Text("M").tag(1) }.pickerStyle(.menu))
        expect([], Gauge(value: 0.5) { Text("Level") })
    }

    private func expect(_ kinds: [String], _ view: some View, height: CGFloat = 80, line: UInt = #line) {
        var found: [[String: Any]] = []
        _ = Twinshot.render(view.padding(16), size: CGSize(width: 402, height: height), scale: 3) { root in
            Twinshot.collectControls(root, in: root, into: &found)
        }
        XCTAssertEqual(found.compactMap { $0["kind"] as? String }, kinds, line: line)
    }
}
