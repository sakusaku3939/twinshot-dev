import Foundation
import XCTest

/// Writes twinshot captures (`capture.json` + `screenshot.png`) from XCUITest.
///
/// ```swift
/// let app = XCUIApplication()
/// app.launch()
/// try Twinshot.capture(app, to: URL(fileURLWithPath: "/tmp/twinshot/ios/profile"))
/// ```
///
/// UI tests on the simulator run on the host Mac, so the directory can be any
/// host path.
public enum Twinshot {
    public static let schema = "twinshot/capture@1"

    @discardableResult
    public static func capture(_ app: XCUIApplication, to directory: URL) throws -> URL {
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)

        let screenshot = XCUIScreen.main.screenshot()
        let image = screenshot.image
        let screenshotName = "screenshot.png"
        try screenshot.pngRepresentation.write(to: directory.appendingPathComponent(screenshotName))

        let snapshot = try app.snapshot()
        let size = image.size
        let root: [String: Any] = [
            "kind": "container",
            "frame": [0, 0, Double(size.width), Double(size.height)],
            "children": [node(snapshot)],
        ]
        let capture: [String: Any] = [
            "schema": schema,
            "platform": "ios",
            "scale": Double(image.scale),
            "size": [Double(size.width), Double(size.height)],
            "screenshot": screenshotName,
            "system_rects": systemRects(),
            "root": root,
        ]
        let data = try JSONSerialization.data(withJSONObject: capture, options: [.prettyPrinted, .sortedKeys])
        let url = directory.appendingPathComponent("capture.json")
        try data.write(to: url)
        return url
    }

    /// Status bar frames, which SpringBoard owns rather than the app.
    static func systemRects() -> [[Double]] {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        var frames: [CGRect] = []
        for frame in springboard.statusBars.allElementsBoundByIndex.map(\.frame)
            where !frame.isEmpty && !frames.contains(frame) {
            frames.append(frame)
        }
        return frames.map(rect)
    }

    static func node(_ snapshot: XCUIElementSnapshot) -> [String: Any] {
        let kind = kind(for: snapshot.elementType)
        var out: [String: Any] = [
            "kind": kind,
            "class": "XCUIElementType.\(snapshot.elementType.rawValue)",
            "frame": rect(snapshot.frame),
        ]
        if !snapshot.identifier.isEmpty {
            out["id"] = snapshot.identifier
        }
        if let text = text(of: snapshot, kind: kind) {
            out["text"] = text
        }
        let children = snapshot.children.map(node)
        if !children.isEmpty {
            out["children"] = children
        }
        return out
    }

    /// Visible text only. Labels of images and containers are accessibility
    /// descriptions, not rendered text, so they are left out.
    static func text(of snapshot: XCUIElementSnapshot, kind: String) -> String? {
        let value: String
        switch kind {
        case "text", "button":
            value = snapshot.label
        case "textfield":
            value = (snapshot.value as? String) ?? ""
        default:
            return nil
        }
        return value.isEmpty ? nil : value
    }

    static func rect(_ frame: CGRect) -> [Double] {
        [Double(frame.minX), Double(frame.minY), Double(frame.width), Double(frame.height)]
    }

    static func kind(for type: XCUIElement.ElementType) -> String {
        switch type {
        case .staticText: return "text"
        case .image, .icon: return "image"
        case .button, .link, .menuButton: return "button"
        case .switch, .toggle: return "switch"
        case .checkBox: return "checkbox"
        case .radioButton: return "radio"
        case .slider, .stepper: return "slider"
        case .progressIndicator, .activityIndicator: return "progress"
        case .picker, .pickerWheel, .datePicker, .segmentedControl: return "picker"
        case .textField, .secureTextField, .searchField, .textView: return "textfield"
        case .navigationBar: return "navbar"
        case .tabBar: return "tabbar"
        case .toolbar: return "toolbar"
        case .keyboard: return "keyboard"
        case .alert, .sheet: return "alert"
        case .scrollView, .table, .collectionView: return "scroll"
        case .webView: return "webview"
        case .application, .window, .other, .group, .cell: return "container"
        default: return "other"
        }
    }
}
