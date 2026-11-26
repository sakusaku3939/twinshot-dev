// SwiftUI port of Jetsnack (https://github.com/android/compose-samples/tree/main/Jetsnack),
// Copyright 2020 The Android Open Source Project. Rewritten in SwiftUI for twinshot.
// Licensed under the Apache License, Version 2.0 (https://www.apache.org/licenses/LICENSE-2.0).

import SwiftUI
import TwinshotMarker

struct Snack: Identifiable {
    let id: Int
    let name: String
    let tagline: String
    let price: Int
}

struct OrderLine: Identifiable {
    let snack: Snack
    let count: Int
    var id: Int { snack.id }
}

/// model/Snack.kt (first 13 = "Android's picks") and SnackRepo.getCart().
enum SnackRepo {
    static let snacks: [Snack] = [
        ("Cupcake", 299), ("Donut", 299), ("Eclair", 299), ("Froyo", 299),
        ("Gingerbread", 499), ("Honeycomb", 299), ("Ice Cream Sandwich", 1299),
        ("Jellybean", 299), ("KitKat", 549), ("Lollipop", 299), ("Marshmallow", 299),
        ("Nougat", 299), ("Oreo", 299),
    ].enumerated().map { Snack(id: $0.offset, name: $0.element.0, tagline: "A tag line", price: $0.element.1) }

    static let cart = [
        OrderLine(snack: snacks[4], count: 2),
        OrderLine(snack: snacks[6], count: 3),
        OrderLine(snack: snacks[8], count: 1),
    ]
    static let inspiredByCartName = "Inspired by your cart"
}

func formatPrice(_ cents: Int) -> String {
    String(format: "$%d.%02d", cents / 100, cents % 100)
}

struct CartScreen: View {
    private let orderLines = SnackRepo.cart

    var body: some View {
        ZStack(alignment: .top) {
            JetsnackColors.uiBackground
            content
                .fixedSize(horizontal: false, vertical: true)
                .frame(width: 402, height: 874, alignment: .top)
                .clipped()
            DestinationBar()
            CheckoutBar()
                .frame(width: 402, height: 874, alignment: .bottom)
        }
        .frame(width: 402, height: 874)
        .ignoresSafeArea()
    }

    private var content: some View {
        VStack(alignment: .leading, spacing: 0) {
            Color.clear.frame(height: 56)
            JText("Order (\(orderLines.count) items)", .titleLarge, JetsnackColors.brand)
                .padding(.horizontal, 24)
                .frame(minHeight: 48)
                .padding(.vertical, 4)
            ForEach(orderLines) { line in
                CartItem(orderLine: line)
            }
            SummaryItem(subtotal: orderLines.reduce(0) { $0 + $1.snack.price * $1.count }, shippingCosts: 369)
            SnackCollectionView(name: SnackRepo.inspiredByCartName, snacks: SnackRepo.snacks)
            Color.clear.frame(height: 56)
        }
        .frame(width: 402, alignment: .leading)
    }
}

struct CartItem: View {
    let orderLine: OrderLine

    var body: some View {
        let snack = orderLine.snack
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .top, spacing: 0) {
                SnackImage(size: 100)
                    .padding(.vertical, 16)
                VStack(alignment: .leading, spacing: 0) {
                    HStack(alignment: .top, spacing: 0) {
                        JText(snack.name, .titleMedium, JetsnackColors.textSecondary)
                            .padding(.top, 16)
                            .padding(.trailing, 16)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        IconButtonView(icon: .close, tint: JetsnackColors.iconSecondary)
                            .padding(.top, 12)
                    }
                    JText(snack.tagline, .bodyLarge, JetsnackColors.textHelp)
                        .padding(.trailing, 16)
                    Color.clear.frame(height: 8)
                    HStack(alignment: .lastTextBaseline, spacing: 0) {
                        JText(formatPrice(snack.price), .titleMedium, JetsnackColors.textPrimary)
                            .padding(.trailing, 16)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        QuantitySelector(count: orderLine.count)
                    }
                }
                .padding(.leading, 16)
            }
            JetsnackDivider()
        }
        .padding(.horizontal, 24)
        .background(JetsnackColors.uiBackground)
    }
}

struct SummaryItem: View {
    let subtotal: Int
    let shippingCosts: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            JText("Summary", .titleLarge, JetsnackColors.brand)
                .padding(.horizontal, 24)
                .frame(minHeight: 56)
            HStack(alignment: .lastTextBaseline, spacing: 0) {
                JText("Subtotal", .bodyLarge)
                    .frame(maxWidth: .infinity, alignment: .leading)
                JText(formatPrice(subtotal), .bodyLarge)
            }
            .padding(.horizontal, 24)
            HStack(alignment: .lastTextBaseline, spacing: 0) {
                JText("Shipping & Handling", .bodyLarge)
                    .frame(maxWidth: .infinity, alignment: .leading)
                JText(formatPrice(shippingCosts), .bodyLarge)
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
            Color.clear.frame(height: 8)
            JetsnackDivider()
            HStack(alignment: .lastTextBaseline, spacing: 0) {
                JText("Total", .bodyLarge)
                    .padding(.trailing, 16)
                    .frame(maxWidth: .infinity, alignment: .trailing)
                JText(formatPrice(subtotal + shippingCosts), .titleMedium)
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
            JetsnackDivider()
        }
    }
}

struct CheckoutBar: View {
    var body: some View {
        VStack(spacing: 0) {
            JetsnackDivider()
            JetsnackButton(title: "Checkout")
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .frame(width: 201)
                .padding(.leading, 201)
        }
        .background(JetsnackColors.uiBackgroundNearOpaque)
    }
}

#Preview("Cart") {
    CartScreen()
        .twinshot("cart")
}
