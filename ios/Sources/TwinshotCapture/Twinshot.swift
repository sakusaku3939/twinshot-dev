import SwiftUI
import UIKit

/// Renders a SwiftUI view and writes a twinshot capture. Call it from a unit
/// test hosted in the simulator; the directory can be any host path.
///
/// Only public API is used:
///
/// - **Text** is found by rendering twice: once with the test font and once
///   with its blank twin (same metrics, no outlines). The pixels that differ
///   are the glyphs, written to `text-mask.png`.
/// - **Platform controls** are found in the rendered view hierarchy by UIKit
///   class (`UISwitch`, `UISlider`, ...), which SwiftUI uses to draw them.
@MainActor
public enum Twinshot {
    public static let schema = "twinshot/capture@3"

    /// Renderings taller or wider than this many pixels come out blank
    /// (3200pt at 3x did, 2600pt did not), so they are refused.
    public nonisolated static let maxPixels: CGFloat = 8192

    public enum CaptureError: Error, CustomStringConvertible {
        case tooLarge(CGSize, CGFloat)
        case renderFailed

        public var description: String {
            switch self {
            case let .tooLarge(size, scale):
                return "\(Int(size.width))x\(Int(size.height))pt at \(Int(scale))x exceeds \(Int(Twinshot.maxPixels)) pixels; split the screen"
            case .renderFailed:
                return "rendering produced no image"
            }
        }
    }

    /// - Parameter content: builds the screen; `showText` is true for the
    ///   test font and false for its blank twin.
    public static func capture<Content: View>(
        size: CGSize,
        scale: CGFloat = 3,
        to directory: URL,
        @ViewBuilder content: (_ showText: Bool) -> Content
    ) throws {
        guard max(size.width, size.height) * scale <= maxPixels else {
            throw CaptureError.tooLarge(size, scale)
        }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)

        var controls: [[String: Any]] = []
        let image = render(content(true), size: size, scale: scale) { root in
            collectControls(root, in: root, into: &controls)
        }
        let blank = render(content(false), size: size, scale: scale) { _ in }
        guard let png = image.pngData(), let mask = textMask(image, blank)?.pngData() else {
            throw CaptureError.renderFailed
        }
        try png.write(to: directory.appendingPathComponent("screenshot.png"))
        try mask.write(to: directory.appendingPathComponent("text-mask.png"))

        let capture: [String: Any] = [
            "schema": schema,
            "platform": "ios",
            "scale": Double(scale),
            "size": [Double(size.width), Double(size.height)],
            "screenshot": "screenshot.png",
            "text_mask": "text-mask.png",
            "elements": controls,
        ]
        let data = try JSONSerialization.data(withJSONObject: capture, options: [.prettyPrinted, .sortedKeys])
        try data.write(to: directory.appendingPathComponent("capture.json"))
    }

    static func render<Content: View>(
        _ view: Content, size: CGSize, scale: CGFloat, inspect: (UIView) -> Void
    ) -> UIImage {
        let host = UIHostingController(rootView: view)
        host.safeAreaRegions = []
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
        inspect(host.view)
        window.isHidden = true
        return image
    }

    /// White where the two renderings differ, black elsewhere.
    static func textMask(_ a: UIImage, _ b: UIImage) -> UIImage? {
        guard let pixelsA = rgba(a), let pixelsB = rgba(b), pixelsA.data.count == pixelsB.data.count else { return nil }
        let (width, height) = (pixelsA.width, pixelsA.height)
        var mask = [UInt8](repeating: 0, count: width * height)
        for i in 0..<(width * height) {
            for channel in 0..<3 where abs(Int(pixelsA.data[i * 4 + channel]) - Int(pixelsB.data[i * 4 + channel])) > 2 {
                mask[i] = 255
                break
            }
        }
        let provider = CGDataProvider(data: Data(mask) as CFData)!
        guard let image = CGImage(
            width: width, height: height, bitsPerComponent: 8, bitsPerPixel: 8, bytesPerRow: width,
            space: CGColorSpaceCreateDeviceGray(), bitmapInfo: CGBitmapInfo(rawValue: 0),
            provider: provider, decode: nil, shouldInterpolate: false, intent: .defaultIntent
        ) else { return nil }
        return UIImage(cgImage: image)
    }

    static func rgba(_ image: UIImage) -> (data: [UInt8], width: Int, height: Int)? {
        guard let cg = image.cgImage else { return nil }
        let (width, height) = (cg.width, cg.height)
        var data = [UInt8](repeating: 0, count: width * height * 4)
        let drawn = data.withUnsafeMutableBytes { buffer -> Bool in
            guard let context = CGContext(
                data: buffer.baseAddress, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                space: CGColorSpace(name: CGColorSpace.sRGB)!, bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { return false }
            context.draw(cg, in: CGRect(x: 0, y: 0, width: width, height: height))
            return true
        }
        return drawn ? (data, width, height) : nil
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
