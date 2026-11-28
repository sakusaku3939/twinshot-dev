import SwiftUI
@testable import TwinshotCapture
import XCTest

/// iOS controls are found by the UIKit class SwiftUI draws them with, or for
/// gauges by the SwiftUI debug tree, neither of which Apple guarantees. Each
/// standard control is rendered alone and must be found as its kind, so an
/// iOS release that changes this fails here.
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
        expect(["picker"], Picker("Size", selection: .constant(1)) { Text("S").tag(0); Text("M").tag(1) }.pickerStyle(.menu))
        expect(["picker"], ColorPicker("Color", selection: .constant(.red)))
        expect(["progress"], Gauge(value: 0.5) { Text("Level") })
        expect(["progress", "progress"], VStack { ProgressView(value: 0.4); Gauge(value: 0.5) { Text("Level") } }, height: 140)
        expect(["progress"], Gauge(value: 0.5) { Text("Level") }.gaugeStyle(.accessoryCircularCapacity), height: 120)
        expect(["pagecontrol"], TabView { Color.red; Color.blue }.tabViewStyle(.page(indexDisplayMode: .always)), height: 300)
        expect(["navbar"], NavigationStack { Text("Body").navigationTitle("Title") }, height: 400)
        expect(["navbar"], NavigationStack { Text("Body").navigationTitle("Title").navigationBarTitleDisplayMode(.inline) }, height: 400)
        expect(["navbar"], NavigationStack { Text("Body").toolbar { ToolbarItem(placement: .topBarTrailing) { Button("Edit") {} } } }, height: 400)
        expect(["toolbar"], NavigationStack { Text("Body").toolbar { ToolbarItem(placement: .bottomBar) { Button("Add") {} } } }, height: 400)
        // The search field sits at the bottom (iOS 26); the navigation bar above stays.
        expect(["navbar", "textfield"], NavigationStack { List { Text("Row") }.searchable(text: .constant("")) }, height: 400)
        expect(["tabbar"], TabView { Text("A").tabItem { Label("Home", systemImage: "house") } }, height: 400)
    }

    func testControlFrames() {
        let toolbar = controls(NavigationStack { Text("Body").toolbar { ToolbarItem(placement: .bottomBar) { Button("Add") {} } } }, height: 400)
        XCTAssertEqual(toolbar.count, 1)
        // The band reaches the bottom of the navigation stack (inside the 16pt padding) and holds the item.
        XCTAssertEqual(toolbar.first.map { $0.maxY }, 400 - 16)
        XCTAssertGreaterThan(toolbar.first?.height ?? 0, 44)
        let pages = controls(TabView { Color.red; Color.blue; Color.green }.tabViewStyle(.page(indexDisplayMode: .always)), height: 300)
        // Only the dots, not the full width of the page control.
        XCTAssertLessThan(pages.first?.width ?? .infinity, 200)
    }

    func testAppDrawnViewsAreNotControls() {
        expect([], Toggle("Notifications", isOn: .constant(true)).toggleStyle(PillToggleStyle()))
        expect([], Toggle("Bold", isOn: .constant(true)).toggleStyle(.button))
        expect([], Button("Follow") {})
        expect([], Menu("Options") { Button("A") {} })
        expect([], Capsule().fill(.green).frame(width: 51, height: 31))
        // A navigation stack with neither a title nor toolbar items shows no bar.
        expect([], NavigationStack { Text("Body") }, height: 400)
    }

    private func found(_ view: some View, height: CGFloat) -> [[String: Any]] {
        var found: [[String: Any]] = []
        _ = try! Twinshot.render(view.padding(16), size: CGSize(width: 402, height: height), scale: 3) { root in
            Twinshot.collectControls(root, in: root, into: &found)
            found += try ViewTree.read(root).controls
        }
        return found
    }

    private func controls(_ view: some View, height: CGFloat) -> [CGRect] {
        found(view, height: height).map(ViewTree.frame)
    }

    private func expect(_ kinds: [String], _ view: some View, height: CGFloat = 80, line: UInt = #line) {
        XCTAssertEqual(found(view, height: height).compactMap { $0["kind"] as? String }, kinds, line: line)
    }
}
