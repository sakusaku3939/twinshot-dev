import SwiftUI
import UIKit

/// The UIFont that `.appFont(size, weight, italic:)` renders with (used for measuring).
/// Tests need nothing here: TwinshotFonts draws every font as the test font.
func resolveAppUIFont(_ size: CGFloat, _ weight: Font.Weight, italic: Bool = false) -> UIFont {
    let w: UIFont.Weight = weight == .bold ? .bold : (weight == .semibold ? .semibold : .regular)
    let font = UIFont.systemFont(ofSize: size, weight: w)
    if italic, let desc = font.fontDescriptor.withSymbolicTraits(.traitItalic) {
        return UIFont(descriptor: desc, size: size)
    }
    return font
}

private struct AppFontModifier: ViewModifier {
    let size: CGFloat
    let weight: Font.Weight
    let italic: Bool

    func body(content: Content) -> some View {
        let font = Font.system(size: size, weight: weight)
        content.font(italic ? font.italic() : font)
    }
}

extension View {
    func appFont(_ size: CGFloat, _ weight: Font.Weight = .regular, italic: Bool = false) -> some View {
        modifier(AppFontModifier(size: size, weight: weight, italic: italic))
    }
}
