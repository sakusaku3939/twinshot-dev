import SwiftUI
import UIKit

/// Renders a SwiftUI view and writes a twinshot capture (`capture.json` +
/// `screenshot.png`). Call it from a unit test hosted in the simulator; the
/// directory can be any host path.
///
/// Only what SwiftUI exposes through accessibility without app changes is
/// recorded: text, buttons with a title, switches and sliders. Everything
/// else is compared from pixels.
@MainActor
public enum Twinshot {
    public static let schema = "twinshot/capture@2"

    public static func capture<Content: View>(
        _ view: Content,
        size: CGSize,
        scale: CGFloat = 3,
        to directory: URL
    ) throws {
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)

        enableAccessibility()
        let host = UIHostingController(rootView: view)
        host.safeAreaRegions = []
        // Accessibility frames are only computed for windows in a scene, so
        // the test host app's scene is used.
        let scene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        let window = scene.map { UIWindow(windowScene: $0) } ?? UIWindow()
        window.frame = CGRect(origin: .zero, size: size)
        window.rootViewController = host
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
        guard let png = image.pngData() else { throw CocoaError(.fileWriteUnknown) }
        try png.write(to: directory.appendingPathComponent("screenshot.png"))

        var elements: [[String: Any]] = []
        collect(host.view, in: host.view, into: &elements)
        window.isHidden = true

        let capture: [String: Any] = [
            "schema": schema,
            "platform": "ios",
            "scale": Double(scale),
            "size": [Double(size.width), Double(size.height)],
            "screenshot": "screenshot.png",
            "elements": elements,
        ]
        let data = try JSONSerialization.data(withJSONObject: capture, options: [.prettyPrinted, .sortedKeys])
        try data.write(to: directory.appendingPathComponent("capture.json"))
    }

    /// SwiftUI builds its accessibility tree only while an assistive
    /// technology is active. Tests have none, so the switch that XCUITest and
    /// VoiceOver use is turned on for this process.
    static func enableAccessibility() {
        guard let handle = dlopen("/usr/lib/libAccessibility.dylib", RTLD_NOW),
              let symbol = dlsym(handle, "_AXSApplicationAccessibilitySetEnabled")
        else { return }
        typealias SetEnabled = @convention(c) (Int32) -> Void
        unsafeBitCast(symbol, to: SetEnabled.self)(1)
    }

    static func collect(_ object: NSObject, in root: UIView, into out: inout [[String: Any]]) {
        if object.isAccessibilityElement {
            if let element = element(object, in: root) {
                out.append(element)
            }
            return
        }
        let children: [NSObject]
        if let elements = object.accessibilityElements as? [NSObject] {
            children = elements
        } else if object.accessibilityElementCount() > 0, object.accessibilityElementCount() != NSNotFound {
            children = (0..<object.accessibilityElementCount()).compactMap { object.accessibilityElement(at: $0) as? NSObject }
        } else if let view = object as? UIView {
            children = view.subviews
        } else {
            children = []
        }
        for child in children {
            collect(child, in: root, into: &out)
        }
    }

    static func element(_ object: NSObject, in root: UIView) -> [String: Any]? {
        let traits = object.accessibilityTraits
        let label = object.accessibilityLabel ?? ""
        let kind: String
        if traits.contains(.toggleButton) {
            kind = "switch"
        } else if traits.contains(.adjustable) {
            kind = "slider"
        } else if traits.contains(.button) {
            // Icon-only buttons carry a description, not visible text.
            kind = traits.contains(.image) || label.isEmpty ? "" : "button"
        } else if traits.contains(.staticText) || traits.contains(.header) {
            kind = "text"
        } else {
            kind = ""
        }
        guard !kind.isEmpty else { return nil }
        let screen = root.window?.screen.coordinateSpace ?? UIScreen.main.coordinateSpace
        let frame = root.convert(object.accessibilityFrame, from: screen)
        var out: [String: Any] = [
            "kind": kind,
            "frame": [Double(frame.minX), Double(frame.minY), Double(frame.width), Double(frame.height)],
        ]
        if kind == "text" || kind == "button", !label.isEmpty {
            out["text"] = label
        }
        return out
    }
}
