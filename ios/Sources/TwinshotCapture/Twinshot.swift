import SwiftUI
import UIKit

/// Renders SwiftUI views and writes twinshot captures. Call it from a unit
/// test hosted in the simulator; the directory can be any host path.
///
/// Text and component bounds come from SwiftUI view-debug trees (internal
/// APIs). Launch tests with TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287.
///
/// - **Text** frames and strings are read from every hosting tree, including
///   the separate hosting views used for List and Form rows.
/// - **Platform controls** are found in the rendered view hierarchy by UIKit
///   class (`UISwitch`, `UISlider`, ...), which SwiftUI uses to draw them.
@MainActor
public enum Twinshot {
    public static let schema = "twinshot/capture@4"

    /// Renderings taller or wider than this many pixels come out blank
    /// (3200pt at 3x did, 2600pt did not), so they are refused.
    public nonisolated static let maxPixels: CGFloat = 8192

    public enum CaptureError: Error, CustomStringConvertible {
        case tooLarge(CGSize, CGFloat)
        case renderFailed
        case debugDataUnavailable
        case invalidDebugData(String)

        public var description: String {
            switch self {
            case let .tooLarge(size, scale):
                return "\(Int(size.width))x\(Int(size.height))pt at \(Int(scale))x exceeds \(Int(Twinshot.maxPixels)) pixels; split the screen"
            case .debugDataUnavailable:
                return "SwiftUI view-debug data is unavailable; launch tests with TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287"
            case let .invalidDebugData(reason):
                return "unsupported SwiftUI view-debug data: \(reason)"
            case .renderFailed:
                return "rendering produced no image"
            }
        }
    }

    static func capture<Content: View>(
        size: CGSize,
        scale: CGFloat = 3,
        to directory: URL,
        @ViewBuilder content: () -> Content
    ) throws {
        guard max(size.width, size.height) * scale <= maxPixels else {
            throw CaptureError.tooLarge(size, scale)
        }
        guard ProcessInfo.processInfo.environment["SWIFTUI_VIEW_DEBUG"] == "287" else {
            throw CaptureError.debugDataUnavailable
        }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)

        var controls: [[String: Any]] = []
        var text: [[String: Any]] = []
        var components: [[String: Any]] = []
        let image = try render(content(), size: size, scale: scale) { root in
            collectControls(root, in: root, into: &controls)
            (text, components) = try ViewTree.read(root)
        }
        guard let png = image.pngData() else { throw CaptureError.renderFailed }
        try png.write(to: directory.appendingPathComponent("screenshot.png"))

        // Text inside a native control is covered by that control's exclusion.
        text.removeAll { element in
            let frame = ViewTree.frame(element)
            return controls.contains { ViewTree.frame($0).contains(frame) }
        }
        let capture: [String: Any] = [
            "schema": schema,
            "platform": "ios",
            "scale": Double(scale),
            "size": [Double(size.width), Double(size.height)],
            "screenshot": "screenshot.png",
            "elements": text + controls,
            "components": components,
        ]
        let data = try JSONSerialization.data(withJSONObject: capture, options: [.prettyPrinted, .sortedKeys])
        try data.write(to: directory.appendingPathComponent("capture.json"))
    }

    static func render<Content: View>(
        _ view: Content, size: CGSize, scale: CGFloat, inspect: (UIView) throws -> Void
    ) rethrows -> UIImage {
        let host = UIHostingController(rootView: view)
        host.safeAreaRegions = []
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        let window = scene.map { UIWindow(windowScene: $0) } ?? UIWindow()
        window.frame = CGRect(origin: .zero, size: size)
        window.rootViewController = host
        // Always light, whatever the simulator's appearance, as on Android.
        window.overrideUserInterfaceStyle = .light
        window.isHidden = false
        host.view.frame = window.bounds
        host.view.layoutIfNeeded()
        RunLoop.current.run(until: Date().addingTimeInterval(0.2))

        let format = UIGraphicsImageRendererFormat()
        format.scale = scale
        format.opaque = true
        format.preferredRange = .standard
        let image = UIGraphicsImageRenderer(size: size, format: format).image { _ in
            host.view.drawHierarchy(in: host.view.bounds, afterScreenUpdates: true)
        }
        defer { window.isHidden = true }
        try inspect(host.view)
        return image
    }

    static func collectControls(_ view: UIView, in root: UIView, into out: inout [[String: Any]]) {
        if !view.isHidden, let kind = kind(of: view) {
            let frame = view.convert(view.bounds, to: root)
            out.append(["kind": kind, "frame": [Double(frame.minX), Double(frame.minY), Double(frame.width), Double(frame.height)]])
            return
        }
        for subview in view.subviews {
            collectControls(subview, in: root, into: &out)
        }
    }

    static func kind(of view: UIView) -> String? {
        switch view {
        case is UISwitch: return "switch"
        case is UISlider, is UIStepper: return "slider"
        case is UISegmentedControl, is UIDatePicker, is UIPickerView: return "picker"
        case is UITextField, is UITextView, is UISearchBar: return "textfield"
        case is UIProgressView, is UIActivityIndicatorView: return "progress"
        default: return nil
        }
    }
}
