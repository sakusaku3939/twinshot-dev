import SwiftUI

/// The screen a preview is captured as, set with ``SwiftUI/View/twinshot(_:)``.
public struct TwinshotScreenKey: PreferenceKey {
    public static let defaultValue: String? = nil

    public static func reduce(value: inout String?, nextValue: () -> String?) {
        value = value ?? nextValue()
    }
}

public extension View {
    /// Marks this preview's view as the twinshot capture of `screen`. The
    /// Android preview it is compared with is marked `@Twinshot("<screen>")`.
    /// Put it on the outermost view of the preview; it draws nothing.
    func twinshot(_ screen: String) -> some View {
        preference(key: TwinshotScreenKey.self, value: screen)
    }
}
