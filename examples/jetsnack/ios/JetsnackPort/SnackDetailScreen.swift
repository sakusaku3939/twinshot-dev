// SwiftUI port of Jetsnack (https://github.com/android/compose-samples/tree/main/Jetsnack),
// Copyright 2020 The Android Open Source Project. Rewritten in SwiftUI for twinshot.
// Licensed under the Apache License, Version 2.0 (https://www.apache.org/licenses/LICENSE-2.0).

import CoreText
import SwiftUI
import TwinshotMarker
import UIKit

/// ui/snackdetail/SnackDetail.kt — SnackDetailPreview (snackId = 1, scroll 0, "see more" collapsed).
struct SnackDetailScreen: View {
    private let snack = SnackRepo.snacks[0]

    // SnackDetail.kt constants
    private let minTitleOffset: CGFloat = 56
    private let gradientScroll: CGFloat = 180
    private let imageOverlap: CGFloat = 115
    private let titleHeight: CGFloat = 128
    private let bottomBarHeight: CGFloat = 56
    private var maxTitleOffset: CGFloat { imageOverlap + minTitleOffset + gradientScroll }

    var body: some View {
        ZStack(alignment: .topLeading) {
            JetsnackColors.uiBackground
            DetailHeader()
            body_
                .fixedSize(horizontal: false, vertical: true)
                .frame(width: 402, height: 874, alignment: .top)
                .clipped()
            title
                .offset(y: maxTitleOffset)
            // CollapsingImageLayout at collapse 0: 300dp image centered in the 354dp-wide
            // HzPadding box, y = MinTitleOffset.
            SnackImage(size: 300)
                .offset(x: 24 + (354 - 300) / 2, y: minTitleOffset)
            upButton
            CartBottomBar()
                .frame(width: 402, height: 874, alignment: .bottom)
        }
        .frame(width: 402, height: 874)
        .ignoresSafeArea()
    }

    // MARK: Body

    private var body_: some View {
        VStack(alignment: .leading, spacing: 0) {
            Color.clear.frame(height: minTitleOffset + gradientScroll + imageOverlap + 16)
            VStack(alignment: .leading, spacing: 0) {
                Color.clear.frame(height: titleHeight)
                JText("Details", .labelSmall, JetsnackColors.textHelp)
                    .padding(.horizontal, 24)
                Color.clear.frame(height: 16)
                Paragraph(text: Strings.detailPlaceholder, style: .bodyLarge, lineHeight: 28,
                          color: JetsnackColors.textHelp, maxLines: 5, width: 354)
                    .padding(.horizontal, 24)
                // heightIn(20).fillMaxWidth().padding(top = 15), centered text.
                JText("SEE MORE", .labelLarge, JetsnackColors.textLink)
                    .frame(maxWidth: .infinity)
                    .padding(.top, 15)
                    .frame(minHeight: 20)
                Color.clear.frame(height: 40)
                JText("Ingredients", .labelSmall, JetsnackColors.textHelp)
                    .padding(.horizontal, 24)
                Color.clear.frame(height: 4)
                Paragraph(text: Strings.ingredientsList, style: .bodyLarge, lineHeight: 28,
                          color: JetsnackColors.textHelp, maxLines: nil, width: 354)
                    .padding(.horizontal, 24)
                Color.clear.frame(height: 16)
                JetsnackDivider()
                SnackCollectionView(name: "Customers also bought", snacks: Array(SnackRepo.snacks[0..<13]))
                SnackCollectionView(name: "Popular on Jetsnack", snacks: SnackRepo.popular)
                Color.clear.frame(height: 8).padding(.bottom, bottomBarHeight)
            }
            .frame(width: 402, alignment: .leading)
            .background(JetsnackColors.uiBackground)
        }
        .frame(width: 402, alignment: .leading)
    }

    // MARK: Title

    private var title: some View {
        VStack(alignment: .leading, spacing: 0) {
            Color.clear.frame(height: 16)
            StyledText(snack.name, .headlineMedium, JetsnackColors.textSecondary, italic: true)
                .padding(.horizontal, 24)
            StyledText(snack.tagline, JetsnackTextStyle.titleSmall.with(size: 20),
                       JetsnackColors.textHelp, italic: true)
                .padding(.horizontal, 24)
            Color.clear.frame(height: 4)
            JText(formatPrice(snack.price), .titleLarge, JetsnackColors.textPrimary)
                .padding(.horizontal, 24)
            Color.clear.frame(height: 8)
            JetsnackDivider()
        }
        // Column(verticalArrangement = Bottom).heightIn(min = TitleHeight)
        .frame(width: 402, alignment: .leading)
        .frame(minHeight: titleHeight, alignment: .bottom)
        .background(JetsnackColors.uiBackground)
    }

    // MARK: Up

    /// IconButton: padding(16, 10).size(36) with a Neutral8@32% circle, 24dp icon centered.
    private var upButton: some View {
        VectorIcon.arrowBack.shape
            .fill(JetsnackColors.iconInteractive)
            .frame(width: 24, height: 24)
            .frame(width: 36, height: 36)
            .background(Circle().fill(JetsnackColors.neutral8.opacity(0.32)))
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
    }
}

private enum Strings {
    static let detailPlaceholder = "Lorem ipsum dolor sit amet, consectetur adipiscing elit. Ut tempus, sem vitae convallis imperdiet, lectus nunc pharetra diam, ac rhoncus quam eros eu risus. Nulla pulvinar condimentum erat, pulvinar tempus turpis blandit ut. Etiam sed ipsum sed lacus eleifend hendrerit eu quis quam. Etiam ligula eros, finibus vestibulum tortor ac, ultrices accumsan dolor. Vivamus vel nisl a libero lobortis posuere. Aenean facilisis nibh vel ultrices bibendum. Pellentesque habitant morbi tristique senectus et netus et malesuada fames ac turpis egestas. Suspendisse ac est vitae lacus commodo efficitur at ut massa. Etiam vestibulum sit amet sapien sed varius. Aliquam non ipsum imperdiet, pulvinar enim nec, mollis risus. Fusce id tincidunt nisl."
    static let ingredientsList = "Vanilla, Almond Flour, Eggs, Butter, Cream, Sugar"
}

extension SnackRepo {
    /// snacks.subList(14, 19) ("Popular on Jetsnack").
    static let popular: [Snack] = ["Chips", "Pretzels", "Smoothies", "Popcorn", "Almonds"]
        .enumerated().map { Snack(id: 14 + $0.offset, name: $0.element, tagline: "A tag line", price: 299) }
}

/// Header: 280dp tornado1 linear gradient from (0,0) to (400px,400px) with TileMode.Mirror
/// (infinite transition at offset 0), blurred by 40dp (Android sigma = 0.57735 * r + 0.5).
/// Modifier.blur's default BlurredEdgeTreatment.Rectangle clips and blurs with TileMode.Clamp,
/// i.e. pixels outside the 402x280 box repeat the nearest edge pixel. SwiftUI's opaque blur
/// mirrors at the edge instead, so the clamped surroundings are drawn explicitly (wider than the
/// kernel) and blurred, then cropped back to the box.
private struct DetailHeader: View {
    private static let size = CGSize(width: 402, height: 280)
    private static let sigma: CGFloat = (0.57735 * 120 + 0.5) / 3
    private static let margin: CGFloat = 96
    private static let image = clampedGradient()

    var body: some View {
        Image(decorative: Self.image, scale: 3)
            .resizable()
            .frame(width: Self.size.width + 2 * Self.margin, height: Self.size.height + 2 * Self.margin)
            .blur(radius: Self.sigma, opaque: true)
            .frame(width: Self.size.width, height: Self.size.height)
            .clipped()
    }

    /// The gradient over the box extended by `margin` with clamped coordinates, at 3x.
    private static func clampedGradient() -> CGImage {
        let scale: CGFloat = 3
        let w = Int((size.width + 2 * margin) * scale)
        let h = Int((size.height + 2 * margin) * scale)
        let brushSize: CGFloat = 400 / scale
        let (c0, c1) = (rgb255(JetsnackColors.tornado1[0]), rgb255(JetsnackColors.tornado1[1]))
        var pixels = [UInt8](repeating: 255, count: w * h * 4)
        for j in 0..<h {
            let y = min(max((CGFloat(j) + 0.5) / scale - margin, 0), size.height)
            for i in 0..<w {
                let x = min(max((CGFloat(i) + 0.5) / scale - margin, 0), size.width)
                let t = (x + y) / (2 * brushSize)
                var f = t.truncatingRemainder(dividingBy: 2)
                if f > 1 { f = 2 - f }
                let o = (j * w + i) * 4
                pixels[o] = UInt8((c0.0 + (c1.0 - c0.0) * f).rounded())
                pixels[o + 1] = UInt8((c0.1 + (c1.1 - c0.1) * f).rounded())
                pixels[o + 2] = UInt8((c0.2 + (c1.2 - c0.2) * f).rounded())
            }
        }
        let provider = CGDataProvider(data: Data(pixels) as CFData)!
        return CGImage(width: w, height: h, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: w * 4,
                       space: CGColorSpace(name: CGColorSpace.sRGB)!,
                       bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipLast.rawValue),
                       provider: provider, decode: nil, shouldInterpolate: true, intent: .defaultIntent)!
    }

    private static func rgb255(_ color: Color) -> (CGFloat, CGFloat, CGFloat) {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        UIColor(color).getRed(&r, green: &g, blue: &b, alpha: &a)
        return (r * 255, g * 255, b * 255)
    }
}

/// Single-line text with optional synthesized italic.
struct StyledText: View {
    let text: String
    let style: JetsnackTextStyle
    let color: Color
    let italic: Bool

    init(_ text: String, _ style: JetsnackTextStyle, _ color: Color, italic: Bool = false) {
        self.text = text
        self.style = style
        self.color = color
        self.italic = italic
    }

    var body: some View {
        Text(text)
            .kerning(style.tracking)
            .foregroundColor(color)
            .lineLimit(1)
            .fixedSize()
            .appFont(style.size, style.weight, italic: italic)
    }
}

/// Multi-line Compose Text: one text holding the whole string (like Compose's Text node),
/// fixed baseline-to-baseline `lineHeight` (LineHeightStyle Proportional + Trim.Both: first/last
/// lines keep their natural font ascent/descent) and an END ellipsis on the last allowed line.
struct Paragraph: View {
    let text: String
    let style: JetsnackTextStyle
    let lineHeight: CGFloat
    let color: Color
    let maxLines: Int?
    let width: CGFloat
    @Environment(\.appFontFaces) private var faces

    var body: some View {
        let font = resolveAppUIFont(style.size, style.weight, faces: faces)
        Text(text)
            .kerning(style.tracking)
            .foregroundColor(color)
            .lineSpacing(lineHeight - font.lineHeight)
            .lineLimit(maxLines)
            .truncationMode(.tail)
            .appFont(style.size, style.weight)
            .frame(width: width, alignment: .leading)
            .fixedSize(horizontal: false, vertical: true)
    }
}

/// CartBottomBar: divider + Row(heightIn(min = 56), padding(horizontal = 24), CenterVertically).
private struct CartBottomBar: View {
    var body: some View {
        VStack(spacing: 0) {
            JetsnackDivider()
            HStack(alignment: .center, spacing: 0) {
                QuantitySelector(count: 1)
                Color.clear.frame(width: 16, height: 0)
                RoundJetsnackButton(title: "ADD TO CART")
            }
            .padding(.horizontal, 24)
            .frame(width: 402)
            .frame(minHeight: 56)
        }
        .background(JetsnackColors.uiBackground)
    }
}

/// JetsnackButton with its default shape (RoundedCornerShape(50%)) and a centered,
/// fillMaxWidth label (labelLarge, textInteractive).
private struct RoundJetsnackButton: View {
    let title: String

    var body: some View {
        JText(title, .labelLarge, JetsnackColors.textInteractive)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
            .frame(minWidth: 58, minHeight: 40)
            .background(LinearGradient(colors: JetsnackColors.interactivePrimary,
                                       startPoint: .leading, endPoint: .trailing))
            .clipShape(Capsule())
    }
}

#Preview("Snack detail") {
    SnackDetailScreen()
        .twinshot("detail")
}
