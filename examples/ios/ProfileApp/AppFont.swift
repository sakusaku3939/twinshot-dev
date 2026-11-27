import SwiftUI

extension View {
    /// The app's text style. Tests need nothing here: TwinshotFonts draws
    /// every font as the test font.
    func appFont(_ size: CGFloat, _ weight: Font.Weight = .regular) -> some View {
        font(.system(size: size, weight: weight))
    }
}
