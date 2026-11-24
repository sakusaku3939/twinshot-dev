// SwiftUI port of Jetsnack (https://github.com/android/compose-samples/tree/main/Jetsnack),
// Copyright 2020 The Android Open Source Project. Rewritten in SwiftUI for twinshot.
// Licensed under the Apache License, Version 2.0 (https://www.apache.org/licenses/LICENSE-2.0).

import SwiftUI
import UIKit

/// JetsnackDivider: 1dp, uiBorder at alpha 0.12.
struct JetsnackDivider: View {
    var body: some View {
        Rectangle().fill(JetsnackColors.divider).frame(height: 1)
    }
}

/// SnackImage in inspection mode: circular white surface showing the placeholder, ContentScale.Crop.
struct SnackImage: View {
    let size: CGFloat
    private static let placeholder = UIImage(named: "placeholder.jpg")!

    var body: some View {
        ZStack {
            Circle().fill(JetsnackColors.uiBackground)
            Image(uiImage: Self.placeholder)
                .resizable()
                .scaledToFill()
                .frame(width: size, height: size)
        }
        .frame(width: size, height: size)
        .clipShape(Circle())
    }
}

/// JetsnackGradientTintedIconButton (light theme, not pressed): white circle, icon tinted with
/// LocalContentColor (textSecondary) and then a diagonal interactiveSecondary gradient drawn with
/// BlendMode.Plus over it; the 2dp diagonal gradient border is drawn last, on top.
struct GradientTintedIconButton: View {
    let icon: VectorIcon

    var body: some View {
        let gradient = LinearGradient(colors: JetsnackColors.interactiveSecondary,
                                      startPoint: .topLeading, endPoint: .bottomTrailing)
        ZStack {
            Circle().fill(JetsnackColors.uiBackground)
            icon.shape.fill(JetsnackColors.textSecondary)
            Rectangle().fill(gradient).blendMode(.plusLighter)
            Circle().strokeBorder(gradient, lineWidth: 2)
        }
        .frame(width: 24, height: 24)
        .clipShape(Circle())
    }
}

struct QuantitySelector: View {
    let count: Int
    @Environment(\.appFontFaces) private var faces

    var body: some View {
        let qtyStyle = JetsnackTextStyle.titleMedium.with(weight: .regular)
        let countStyle = JetsnackTextStyle.titleSmall.with(size: 18)
        let qty = FontMetrics(qtyStyle, faces: faces)
        let cnt = FontMetrics(countStyle, faces: faces)
        HStack(alignment: .center, spacing: 0) {
            JText("Qty", qtyStyle, JetsnackColors.textSecondary)
                .padding(.trailing, 18)
            GradientTintedIconButton(icon: .remove)
            JText("\(count)", countStyle, JetsnackColors.textPrimary)
                .frame(minWidth: 24)
            GradientTintedIconButton(icon: .add)
        }
        // Compose merges LastBaseline of a Row's children with max().
        .alignmentGuide(.lastTextBaseline) { d in
            max((d.height - qty.height) / 2 + qty.ascent, (d.height - cnt.height) / 2 + cnt.ascent)
        }
    }
}

/// JetsnackButton with RectangleShape and horizontal gradient background.
struct JetsnackButton: View {
    let title: String

    var body: some View {
        JText(title, .labelLarge, JetsnackColors.textInteractive)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
            .frame(minWidth: 58, minHeight: 40)
            .background(LinearGradient(colors: JetsnackColors.interactivePrimary,
                                       startPoint: .leading, endPoint: .trailing))
    }
}

/// DestinationBar: M3 TopAppBar (64dp, no insets) + divider.
struct DestinationBar: View {
    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 0) {
                JText("Delivery to 1600 Amphitheater Way", .titleMedium, JetsnackColors.textSecondary)
                    .truncationMode(.tail)
                    .frame(maxWidth: .infinity)
                IconButtonView(icon: .expandMore, tint: JetsnackColors.brand)
            }
            // TopAppBar: empty nav/actions slots are 4dp each, so the title box is measured at
            // maxWidth - 8 and placed at max(TopAppBarTitleInset = 12dp, nav width) (12..406).
            // The title box itself has padding(horizontal = TopAppBarHorizontalPadding = 4dp),
            // so the Row content spans 16..402.
            .frame(width: 402 - 8 - 2 * 4)
            .padding(.leading, 12 + 4)
            .frame(width: 402, height: 64, alignment: .leading)
            .background(JetsnackColors.uiBackgroundNearOpaque)
            JetsnackDivider()
        }
    }
}

/// SnackCollection with highlight = false.
struct SnackCollectionView: View {
    let name: String
    let snacks: [Snack]

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .center, spacing: 0) {
                JText(name, .titleLarge, JetsnackColors.brand)
                    .frame(maxWidth: .infinity, alignment: .leading)
                IconButtonView(icon: .arrowBack, tint: JetsnackColors.brand)
            }
            .padding(.leading, 24)
            .frame(minHeight: 56)

            HStack(alignment: .top, spacing: 0) {
                ForEach(snacks) { snack in
                    SnackItem(snack: snack)
                }
            }
            .padding(.horizontal, 12)
            .fixedSize()
            .frame(width: 402, alignment: .leading)
            .clipped()
        }
    }
}

struct SnackItem: View {
    let snack: Snack

    var body: some View {
        VStack(alignment: .center, spacing: 0) {
            SnackImage(size: 120)
            JText(snack.name, .titleMedium, JetsnackColors.textSecondary)
                .padding(.top, 8)
        }
        .padding(8)
        .background(RoundedRectangle(cornerRadius: 20).fill(JetsnackColors.uiBackground))
        .padding(.horizontal, 4)
        .padding(.bottom, 8)
    }
}
