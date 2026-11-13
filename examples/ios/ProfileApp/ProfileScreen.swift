import SwiftUI

/// The same screen as examples/android. See examples/README.md for the spec.
/// `mutated` introduces three deliberate differences for the demo.
struct ProfileScreen: View {
    let mutated: Bool
    @State private var notifications = true

    private let ink = Color(hex: 0x1B1F3B)
    private let muted = Color(hex: 0x5E6278)
    private let accent = Color(hex: 0x5B6CFF)

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Profile")
                .font(.system(size: 28, weight: .bold))
                .foregroundStyle(ink)
                .accessibilityIdentifier("title")

            profileCard
            stats
            palette
            notificationsRow
            Spacer(minLength: 0)
        }
        .padding(16)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(Color(hex: 0xF4F5FA))
    }

    private var profileCard: some View {
        VStack(alignment: .leading, spacing: 16) {
            HStack(alignment: .top, spacing: 16) {
                Circle()
                    .fill(accent)
                    .frame(width: 64, height: 64)
                    .accessibilityElement()
                    .accessibilityAddTraits(.isImage)
                    .accessibilityIdentifier("avatar")
                VStack(alignment: .leading, spacing: 4) {
                    Text("Ada Lovelace")
                        .font(.system(size: 20, weight: .semibold))
                        .foregroundStyle(ink)
                        .accessibilityIdentifier("name")
                    Text("Writes programs for engines that do not exist yet.")
                        .font(.system(size: 14))
                        .foregroundStyle(muted)
                        .fixedSize(horizontal: false, vertical: true)
                        .accessibilityIdentifier("bio")
                }
            }
            Button {} label: {
                Text("Follow")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(mutated ? Color(hex: 0x6C63FF) : accent)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("follow_button")
        }
        .padding(16)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("profile_card")
    }

    private var stats: some View {
        HStack(spacing: mutated ? 8 : 12) {
            stat("128", "Posts")
            stat("4.2k", "Followers")
            stat("312", "Following")
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("stats")
    }

    private func stat(_ value: String, _ label: String) -> some View {
        VStack(spacing: 2) {
            Text(value)
                .font(.system(size: 20, weight: .bold))
                .foregroundStyle(ink)
                .accessibilityIdentifier("stat_value")
            Text(label)
                .font(.system(size: 13))
                .foregroundStyle(muted)
                .accessibilityIdentifier("stat_label")
        }
        .frame(maxWidth: .infinity)
        .frame(height: 76)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("stat")
    }

    private var palette: some View {
        HStack(spacing: 12) {
            ForEach(Array(chipColors.enumerated()), id: \.offset) { _, color in
                RoundedRectangle(cornerRadius: 14)
                    .fill(Color(hex: color))
                    .frame(width: 56, height: 56)
                    .accessibilityElement()
                    .accessibilityAddTraits(.isImage)
                    .accessibilityIdentifier("chip")
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("palette")
    }

    private var chipColors: [UInt32] {
        [0xFF6B6B, 0xFFD166, mutated ? 0x2EC4B6 : 0x06D6A0, 0x118AB2]
    }

    private var notificationsRow: some View {
        HStack {
            Text("Notifications")
                .font(.system(size: 16))
                .foregroundStyle(ink)
                .accessibilityIdentifier("notifications_label")
            Spacer()
            Toggle("", isOn: $notifications)
                .labelsHidden()
                .tint(accent)
                .accessibilityIdentifier("notifications_switch")
        }
        .padding(.horizontal, 16)
        .frame(height: 60)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16))
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("notifications_row")
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(
            .sRGB,
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}
