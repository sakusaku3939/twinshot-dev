import SwiftUI
import UIKit

/// All dependencies on SwiftUI's serialized debug-tree layout live here.
/// Geometry is local to a hosting view, resetting at each SystemScrollView.
@MainActor
enum ViewTree {
    typealias Object = [String: Any]

    static func frame(_ element: Object) -> CGRect {
        let v = element["frame"] as! [Double]
        return CGRect(x: v[0], y: v[1], width: v[2], height: v[3])
    }

    /// Text, app components and the platform controls SwiftUI draws itself (gauges).
    static func read(_ root: UIView) throws -> (text: [Object], components: [Object], controls: [Object]) {
        var text: [Object] = []
        var components: [Object] = []
        var controls: [Object] = []
        var hosts = 0
        let selector = NSSelectorFromString("makeViewDebugData")
        func visit(_ view: UIView) throws {
            guard !view.isHidden, view.alpha > 0 else { return }
            if view.responds(to: selector) {
                guard let data = view.perform(selector)?.takeUnretainedValue() as? Data,
                      let nodes = try JSONSerialization.jsonObject(with: data) as? [Object], !nodes.isEmpty else {
                    throw Twinshot.CaptureError.debugDataUnavailable
                }
                hosts += 1
                let origin = view.convert(CGPoint.zero, to: root)
                for node in nodes {
                    try walk(node, origin: origin, last: .zero, geometry: nil, timed: false, path: [], text: &text, components: &components, controls: &controls)
                }
            }
            for child in view.subviews { try visit(child) }
        }
        try visit(root)
        guard hosts > 0 else { throw Twinshot.CaptureError.debugDataUnavailable }
        func visible(_ items: [Object]) -> [Object] {
            var seen = Set<String>()
            return items.filter { item in
                let rect = frame(item)
                guard !rect.isEmpty, rect.intersects(root.bounds) else { return false }
                let key = "\(item["text"] ?? item["name"] ?? ""):\(rect)"
                return seen.insert(key).inserted
            }
        }
        return (visible(text), visible(components), controls.filter { frame($0).intersects(root.bounds) })
    }

    private static func walk(
        _ node: Object, origin: CGPoint, last: CGPoint, geometry: CGRect?, timed: Bool, path: [String],
        text: inout [Object], components: inout [Object], controls: inout [Object]
    ) throws {
        let properties = node["properties"] as? [Object] ?? []
        let attrs = Dictionary(uniqueKeysWithValues: properties.compactMap { p -> (Int, Object)? in
            guard let id = p["id"] as? Int, let attr = p["attribute"] as? Object else { return nil }
            return (id, attr)
        })
        let type = (attrs[0]?["readableType"] as? String) ?? ""
        var origin = origin, last = last, geometry = geometry, timed = timed, path = path
        if type.hasPrefix("SystemScrollView<") {
            origin.x += last.x
            origin.y += last.y
            last = .zero
        }
        if let p = attrs[3]?["value"] as? [Double], p.count == 2 {
            last = CGPoint(x: p[0], y: p[1])
            if let s = attrs[4]?["value"] as? [Double], s.count == 2 {
                geometry = CGRect(x: origin.x + last.x, y: origin.y + last.y, width: s[0], height: s[1])
            }
        }
        // Text(date, style: .timer), .relative, .offset and Text(timerInterval:) are stored as
        // TimeDataFormattingStorage and laid out without a string in the tree.
        if type == "Text" {
            timed = contains(attrs[1] ?? [:], "TimeDataFormattingStorage")
        }
        if type == "StyledTextContentView" {
            let string = findString(attrs[1] ?? [:])
            guard let geometry, string != nil || timed else {
                throw Twinshot.CaptureError.invalidDebugData("text has no string or geometry")
            }
            // What a timed text shows changes with the time of the run, so it is left without a string.
            var element: Object = ["kind": "text", "frame": values(geometry)]
            if let string { element["text"] = try plainText(string) }
            text.append(element)
        }
        // Inside a stack the Gauge node itself is not in the tree; BaseGauge always is.
        if type.hasPrefix("BaseGauge<"), let geometry {
            // The whole gauge, its labels included, is the platform's.
            controls.append(["kind": "progress", "frame": values(geometry)])
            return
        }
        // Module-qualified app views have names without generic wrappers.
        if let fullType = attrs[0]?["type"] as? String,
           !fullType.hasPrefix("SwiftUI."), !fullType.hasPrefix("SwiftUICore."),
           !type.isEmpty, !type.contains("<"), let geometry {
            components.append(["name": type, "source": "", "frame": values(geometry), "path": path])
            path.append(type)
        }
        for child in node["children"] as? [Object] ?? [] {
            try walk(child, origin: origin, last: last, geometry: geometry, timed: timed, path: path, text: &text, components: &components, controls: &controls)
        }
    }

    private static func findString(_ attribute: Object) -> String? {
        if attribute["name"] as? String == "string", let value = attribute["value"] as? String {
            return value
        }
        for child in attribute["subattributes"] as? [Object] ?? [] {
            if let value = findString(child) { return value }
        }
        return nil
    }

    private static func contains(_ attribute: Object, _ storage: String) -> Bool {
        (attribute["type"] as? String)?.contains(storage) == true
            || (attribute["subattributes"] as? [Object] ?? []).contains { contains($0, storage) }
    }

    /// SwiftUI serializes resolved NSAttributedString values as their description:
    /// text{\n attributes\n} for each styled run. Preserve the text of every run.
    static func plainText(_ description: String) throws -> String {
        let pattern = try NSRegularExpression(pattern: #"(?s)(.*?)\{\n(?=    NS).*?\n\}"#)
        let range = NSRange(description.startIndex..., in: description)
        let matches = pattern.matches(in: description, range: range)
        var end = 0, result = ""
        for match in matches {
            guard match.range.location == end, let text = Range(match.range(at: 1), in: description) else {
                throw Twinshot.CaptureError.invalidDebugData("attributed string format changed")
            }
            result += description[text]
            end = NSMaxRange(match.range)
        }
        guard end == range.length, !matches.isEmpty else {
            throw Twinshot.CaptureError.invalidDebugData("attributed string format changed")
        }
        return result
    }

    private static func values(_ rect: CGRect) -> [Double] {
        [Double(rect.minX), Double(rect.minY), Double(rect.width), Double(rect.height)]
    }
}
