import SwiftUI
import UIKit

/// All dependencies on SwiftUI's serialized debug-tree layout live here.
/// Positions are local to a coordinate space. A node with a position that
/// lists transforms (scroll content, the content of a scale or rotation
/// effect) starts a new space: the transforms map it to the hosting view,
/// innermost first. Transforms on a node without a position do not move
/// its content.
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
                let host = ProjectionTransform(CGAffineTransform(translationX: origin.x, y: origin.y))
                for node in nodes {
                    // A cell's hosting view lists its own placement, which origin already holds.
                    let placement = try transforms(node)
                    try walk(node, host: (host, placement), space: host, local: nil, timed: false, path: [], text: &text, components: &components, controls: &controls)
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
        _ node: Object, host: (origin: ProjectionTransform, placement: [ProjectionTransform]), space: ProjectionTransform, local: CGRect?, timed: Bool, path: [String],
        text: inout [Object], components: inout [Object], controls: inout [Object]
    ) throws {
        let properties = node["properties"] as? [Object] ?? []
        let attrs = Dictionary(uniqueKeysWithValues: properties.compactMap { p -> (Int, Object)? in
            guard let id = p["id"] as? Int, let attr = p["attribute"] as? Object else { return nil }
            return (id, attr)
        })
        let type = (attrs[0]?["readableType"] as? String) ?? ""
        var space = space, local = local, timed = timed, path = path
        if let p = attrs[3]?["value"] as? [Double], p.count == 2 {
            let chain = try transforms(node)
            if !chain.isEmpty {
                let placement = host.placement
                guard chain.count >= placement.count, Array(chain.suffix(placement.count)) == placement else {
                    throw Twinshot.CaptureError.invalidDebugData("transforms do not end with the hosting view's placement")
                }
                space = chain.dropLast(placement.count).reversed().reduce(host.origin) { $1.concatenating($0) }
            }
            // An offset moves its content without sizing it.
            let s = attrs[4]?["value"] as? [Double]
            if let s, s.count == 2 {
                local = CGRect(x: p[0], y: p[1], width: s[0], height: s[1])
            } else if let size = local?.size {
                local = CGRect(origin: CGPoint(x: p[0], y: p[1]), size: size)
            }
        }
        let geometry = local.map { bounds($0, space) }
        let drawn = try draws(type, attrs)
        let textCount = text.count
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
            if let string {
                // An empty attributed string describes itself as ""; text without a string draws nothing.
                if !string.isEmpty {
                    text.append(["kind": "text", "frame": values(geometry), "text": try plainText(string)])
                }
            } else {
                // What a timed text shows changes with the time of the run, so it is left without a string.
                text.append(["kind": "text", "frame": values(geometry)])
            }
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
            try walk(child, host: host, space: space, local: local, timed: timed, path: path, text: &text, components: &components, controls: &controls)
        }
        // Only text: the subtree still lays out and positions what follows it.
        if !drawn { text.removeSubrange(textCount...) }
    }

    /// The transforms from a node's coordinate space to its hosting view's, innermost first.
    private static func transforms(_ node: Object) throws -> [ProjectionTransform] {
        let properties = node["properties"] as? [Object] ?? []
        guard let value = properties.first(where: { $0["id"] as? Int == 2 })?["attribute"] as? Object,
              let items = (value["value"] as? Object)?["items"] as? [Object] else { return [] }
        return try items.compactMap { item -> ProjectionTransform? in
            if item.isEmpty { return nil }
            if let t = item["translation"] as? [Double], t.count == 2, item.count == 1 {
                return ProjectionTransform(CGAffineTransform(translationX: t[0], y: t[1]))
            }
            // Scale and rotation effects list an affine transform, 3D rotations a projection,
            // both as 4x4 matrices.
            if let m = (item["affineTransform"] ?? item["projectionTransform"]) as? [Double], m.count == 16, item.count == 1 {
                return ProjectionTransform(CATransform3D(
                    m11: m[0], m12: m[1], m13: m[2], m14: m[3], m21: m[4], m22: m[5], m23: m[6], m24: m[7],
                    m31: m[8], m32: m[9], m33: m[10], m34: m[11], m41: m[12], m42: m[13], m43: m[14], m44: m[15]))
            }
            throw Twinshot.CaptureError.invalidDebugData("unknown transform \(item.keys.sorted())")
        }
    }

    /// .hidden() and .opacity(0) lay their content out without drawing it;
    /// .redacted(reason: .privacy) puts the original text under .opacity(0).
    private static func draws(_ type: String, _ attrs: [Int: Object]) throws -> Bool {
        switch type {
        case "_HiddenModifier":
            return false
        case "_OpacityEffect":
            let fields = attrs[1]?["subattributes"] as? [Object] ?? []
            guard let opacity = fields.first(where: { $0["name"] as? String == "opacity" })?["value"] as? Double else {
                throw Twinshot.CaptureError.invalidDebugData("opacity has no value")
            }
            return opacity > 0
        default:
            return true
        }
    }

    /// The bounds of a transformed rectangle.
    private static func bounds(_ rect: CGRect, _ transform: ProjectionTransform) -> CGRect {
        let corners = [CGPoint(x: rect.minX, y: rect.minY), CGPoint(x: rect.maxX, y: rect.minY),
                       CGPoint(x: rect.minX, y: rect.maxY), CGPoint(x: rect.maxX, y: rect.maxY)].map { $0.applying(transform) }
        let xs = corners.map(\.x), ys = corners.map(\.y)
        return CGRect(x: xs.min()!, y: ys.min()!, width: xs.max()! - xs.min()!, height: ys.max()! - ys.min()!)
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
    /// Attribute keys are sorted, so a run may start with a non-NS key such as CTTracking.
    static func plainText(_ description: String) throws -> String {
        let pattern = try NSRegularExpression(pattern: #"(?s)(.*?)\{\n(?=    [A-Za-z_][A-Za-z0-9_]* = ).*?\n\}"#)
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
