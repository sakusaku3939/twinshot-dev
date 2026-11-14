import SwiftUI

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

private struct AppFontModifier: ViewModifier {
    @Environment(\.appFontFaces) private var faces
    let size: CGFloat
    let weight: Font.Weight

    func body(content: Content) -> some View {
        if let name = faces?[weight] {
            content.font(.custom(name, fixedSize: size))
        } else {
            content.font(.system(size: size, weight: weight))
        }
    }
}

extension View {
    func appFont(_ size: CGFloat, _ weight: Font.Weight = .regular) -> some View {
        modifier(AppFontModifier(size: size, weight: weight))
    }
}
