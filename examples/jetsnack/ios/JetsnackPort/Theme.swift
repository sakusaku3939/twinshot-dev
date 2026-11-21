// SwiftUI port of Jetsnack (https://github.com/android/compose-samples/tree/main/Jetsnack),
// Copyright 2020 The Android Open Source Project. Rewritten in SwiftUI for twinshot.
// Licensed under the Apache License, Version 2.0 (https://www.apache.org/licenses/LICENSE-2.0).

import SwiftUI
import UIKit

extension Color {
    /// ARGB hex as written in Compose `Color(0xAARRGGBB)`.
    init(argb: UInt32) {
        self.init(
            .sRGB,
            red: Double((argb >> 16) & 0xff) / 255,
            green: Double((argb >> 8) & 0xff) / 255,
            blue: Double(argb & 0xff) / 255,
            opacity: Double((argb >> 24) & 0xff) / 255
        )
    }
}

/// Light palette from ui/theme/Theme.kt + Color.kt.
enum JetsnackColors {
    static let shadow3 = Color(argb: 0xff9b86fa)
    static let shadow4 = Color(argb: 0xff7057f5)
    static let shadow5 = Color(argb: 0xff4b30ed)
    static let shadow11 = Color(argb: 0xff001787)
    static let ocean3 = Color(argb: 0xff86f7fa)
    static let ocean11 = Color(argb: 0xff005687)
    static let neutral8 = Color(argb: 0xff121212)

    static let brand = shadow5
    static let uiBackground = Color(argb: 0xffffffff)
    static let textPrimary = brand
    static let textSecondary = Color(argb: 0xde000000)
    static let textHelp = Color(argb: 0x99000000)
    static let textInteractive = Color(argb: 0xffffffff)
    static let iconSecondary = Color(argb: 0xde000000)
    static let textLink = ocean11
    static let iconInteractive = Color(argb: 0xffffffff)
    /// tornado1
    static let tornado1 = [shadow4, ocean3]
    /// gradient2_1
    static let interactivePrimary = [shadow4, shadow11]
    /// gradient2_2
    static let interactiveSecondary = [ocean3, shadow3]
    /// uiBorder (Neutral4) with alpha replaced by DividerAlpha 0.12
    static let divider = Color(.sRGB, red: 0, green: 0, blue: 0, opacity: 0.12)
    /// AlphaNearOpaque
    static let uiBackgroundNearOpaque = Color(.sRGB, red: 1, green: 1, blue: 1, opacity: 0.95)
}

/// Typography from ui/theme/Type.kt (Montserrat Medium/SemiBold -> .semibold, Karla Bold -> .bold).
struct JetsnackTextStyle {
    let size: CGFloat
    let weight: Font.Weight
    let tracking: CGFloat

    static let headlineMedium = JetsnackTextStyle(size: 30, weight: .semibold, tracking: 0)
    static let titleLarge = JetsnackTextStyle(size: 20, weight: .semibold, tracking: 0)
    static let titleMedium = JetsnackTextStyle(size: 16, weight: .semibold, tracking: 0.15)
    static let titleSmall = JetsnackTextStyle(size: 14, weight: .bold, tracking: 0.1)
    static let bodyLarge = JetsnackTextStyle(size: 16, weight: .regular, tracking: 0.15)
    static let labelLarge = JetsnackTextStyle(size: 14, weight: .semibold, tracking: 1.25)
    static let labelSmall = JetsnackTextStyle(size: 12, weight: .semibold, tracking: 1)

    func with(size: CGFloat? = nil, weight: Font.Weight? = nil) -> JetsnackTextStyle {
        JetsnackTextStyle(size: size ?? self.size, weight: weight ?? self.weight, tracking: tracking)
    }
}

/// Single-line text. Compose's default LineHeightStyle (Proportional, Trim.Both) leaves a
/// single line at its natural font height, so the Type.kt line heights are not applied.
struct JText: View {
    let text: String
    let style: JetsnackTextStyle
    let color: Color

    init(_ text: String, _ style: JetsnackTextStyle, _ color: Color = JetsnackColors.textSecondary) {
        self.text = text
        self.style = style
        self.color = color
    }

    var body: some View {
        Text(text)
            .kerning(style.tracking)
            .foregroundColor(color)
            .lineLimit(1)
            .appFont(style.size, style.weight)
    }
}

/// Font ascent / natural line height for the font that `.appFont` resolves to.
struct FontMetrics {
    let ascent: CGFloat
    let height: CGFloat

    init(_ style: JetsnackTextStyle, faces: [Font.Weight: String]?) {
        let font: UIFont
        if let name = faces?[style.weight], let custom = UIFont(name: name, size: style.size) {
            font = custom
        } else {
            let w: UIFont.Weight = style.weight == .bold ? .bold : (style.weight == .semibold ? .semibold : .regular)
            font = UIFont.systemFont(ofSize: style.size, weight: w)
        }
        ascent = font.ascender
        height = font.lineHeight
    }
}
