// SwiftUI port of Jetsnack (https://github.com/android/compose-samples/tree/main/Jetsnack),
// Copyright 2020 The Android Open Source Project. Rewritten in SwiftUI for twinshot.
// Licensed under the Apache License, Version 2.0 (https://www.apache.org/licenses/LICENSE-2.0).

import SwiftUI

/// Android vector drawable path (pathData) scaled from its viewport into the shape's rect.
struct VectorPathShape: Shape {
    let pathData: String
    let viewport: CGFloat

    func path(in rect: CGRect) -> Path {
        let base = SVGPathParser.parse(pathData)
        let s = min(rect.width, rect.height) / viewport
        return base.applying(CGAffineTransform(translationX: rect.minX, y: rect.minY).scaledBy(x: s, y: s))
    }
}

enum VectorIcon {
    case close, arrowBack, expandMore, add, remove

    var shape: VectorPathShape {
        switch self {
        case .close:
            return VectorPathShape(pathData: "M256,760L200,704L424,480L200,256L256,200L480,424L704,200L760,256L536,480L760,704L704,760L480,536L256,760Z", viewport: 960)
        case .arrowBack:
            return VectorPathShape(pathData: "M20,11H7.83l5.59,-5.59L12,4l-8,8 8,8 1.41,-1.41L7.83,13H20v-2z", viewport: 24)
        case .expandMore:
            return VectorPathShape(pathData: "M480,616L240,376L296,320L480,504L664,320L720,376L480,616Z", viewport: 960)
        case .add:
            return VectorPathShape(pathData: "M440,520L200,520L200,440L440,440L440,200L520,200L520,440L760,440L760,520L520,520L520,760L440,760L440,520Z", viewport: 960)
        case .remove:
            return VectorPathShape(pathData: "M200,520L200,440L760,440L760,520L200,520Z", viewport: 960)
        }
    }
}

/// Minimal parser for the M/L/H/V/Z commands (absolute and relative) used by these icons.
enum SVGPathParser {
    static func parse(_ d: String) -> Path {
        var tokens: [String] = []
        var current = ""
        func flush() { if !current.isEmpty { tokens.append(current); current = "" } }
        for ch in d {
            if ch.isLetter {
                flush(); tokens.append(String(ch))
            } else if ch == "," || ch == " " || ch == "\n" {
                flush()
            } else if ch == "-" {
                flush(); current = "-"
            } else {
                current.append(ch)
            }
        }
        flush()

        var path = Path()
        var i = 0
        var cmd: Character = "M"
        var pt = CGPoint.zero
        var start = CGPoint.zero
        func num() -> CGFloat { defer { i += 1 }; return CGFloat(Double(tokens[i])!) }
        while i < tokens.count {
            if let c = tokens[i].first, c.isLetter {
                cmd = c; i += 1
                if c == "Z" || c == "z" {
                    path.closeSubpath(); pt = start
                    continue
                }
            }
            switch cmd {
            case "M", "m":
                let x = num(), y = num()
                pt = cmd == "M" ? CGPoint(x: x, y: y) : CGPoint(x: pt.x + x, y: pt.y + y)
                path.move(to: pt); start = pt
                cmd = cmd == "M" ? "L" : "l"
            case "L", "l":
                let x = num(), y = num()
                pt = cmd == "L" ? CGPoint(x: x, y: y) : CGPoint(x: pt.x + x, y: pt.y + y)
                path.addLine(to: pt)
            case "H", "h":
                let x = num()
                pt = CGPoint(x: cmd == "H" ? x : pt.x + x, y: pt.y)
                path.addLine(to: pt)
            case "V", "v":
                let y = num()
                pt = CGPoint(x: pt.x, y: cmd == "V" ? y : pt.y + y)
                path.addLine(to: pt)
            default:
                i += 1
            }
        }
        return path
    }
}

/// Material3 IconButton: 48dp minimum interactive size, 24dp icon centered.
struct IconButtonView: View {
    let icon: VectorIcon
    let tint: Color

    var body: some View {
        icon.shape
            .fill(tint)
            .frame(width: 24, height: 24)
            .frame(width: 48, height: 48)
    }
}
