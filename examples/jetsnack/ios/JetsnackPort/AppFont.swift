import SwiftUI
import UIKit

/// The app's single typography entry point. Tests set `appFontFaces` so that
/// both platforms render text with the same font.
struct AppFontFacesKey: EnvironmentKey {
    static let defaultValue: [Font.Weight: String]? = nil
}

extension EnvironmentValues {
    var appFontFaces: [Font.Weight: String]? {
        get { self[AppFontFacesKey.self] }
        set { self[AppFontFacesKey.self] = newValue }
    }
}

/// Android synthesizes italic for fonts without an italic face by skewing glyphs
/// (Paint.textSkewX = -0.25) around the baseline; advances are unchanged.
private let syntheticItalicSkew = CGAffineTransform(a: 1, b: 0, c: 0.25, d: 1, tx: 0, ty: 0)

/// The UIFont that `.appFont(size, weight, italic:)` renders with (used for measuring).
func resolveAppUIFont(_ size: CGFloat, _ weight: Font.Weight, italic: Bool = false,
                      faces: [Font.Weight: String]?) -> UIFont {
    if let name = faces?[weight] {
        if italic {
            let desc = UIFontDescriptor(name: name, matrix: syntheticItalicSkew)
            return UIFont(descriptor: desc, size: size)
        }
        if let font = UIFont(name: name, size: size) { return font }
    }
    let w: UIFont.Weight = weight == .bold ? .bold : (weight == .semibold ? .semibold : .regular)
    let font = UIFont.systemFont(ofSize: size, weight: w)
    if italic, let desc = font.fontDescriptor.withSymbolicTraits(.traitItalic) {
        return UIFont(descriptor: desc, size: size)
    }
    return font
}

private struct AppFontModifier: ViewModifier {
    @Environment(\.appFontFaces) private var faces
    let size: CGFloat
    let weight: Font.Weight
    let italic: Bool

    func body(content: Content) -> some View {
        if let name = faces?[weight] {
            if italic {
                content.font(Font(resolveAppUIFont(size, weight, italic: true, faces: faces) as CTFont))
            } else {
                content.font(.custom(name, fixedSize: size))
            }
        } else {
            let font = Font.system(size: size, weight: weight)
            content.font(italic ? font.italic() : font)
        }
    }
}

extension View {
    func appFont(_ size: CGFloat, _ weight: Font.Weight = .regular, italic: Bool = false) -> some View {
        modifier(AppFontModifier(size: size, weight: weight, italic: italic))
    }
}
