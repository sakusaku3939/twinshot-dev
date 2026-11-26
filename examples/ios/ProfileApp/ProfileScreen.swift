import SwiftUI
import TwinshotMarker

/// The same screen as examples/android.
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
                .appFont(28, .bold)
                .foregroundStyle(ink)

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
                VStack(alignment: .leading, spacing: 4) {
                    Text("Ada Lovelace")
                        .appFont(20, .semibold)
                        .foregroundStyle(ink)
                    Text("Writes programs for engines that do not exist yet.")
                        .appFont(14)
                        .foregroundStyle(muted)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            Button {} label: {
                Text("Follow")
                    .appFont(16, .semibold)
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 44)
                    .background(mutated ? Color(hex: 0x6C63FF) : accent)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            }
            .buttonStyle(.plain)
        }
        .padding(16)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16))
    }

    private var stats: some View {
        HStack(spacing: mutated ? 8 : 12) {
            stat("128", "Posts")
            stat("4.2k", "Followers")
            stat("312", "Following")
        }
    }

    private func stat(_ value: String, _ label: String) -> some View {
        VStack(spacing: 2) {
            Text(value)
                .appFont(20, .bold)
                .foregroundStyle(ink)
            Text(label)
                .appFont(13)
                .foregroundStyle(muted)
        }
        .frame(maxWidth: .infinity)
        .frame(height: 76)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16))
    }

    private var palette: some View {
        HStack(spacing: 12) {
            ForEach(Array(chipColors.enumerated()), id: \.offset) { _, color in
                RoundedRectangle(cornerRadius: 14)
                    .fill(Color(hex: color))
                    .frame(width: 56, height: 56)
            }
        }
    }

    private var chipColors: [UInt32] {
        [0xFF6B6B, 0xFFD166, mutated ? 0x2EC4B6 : 0x06D6A0, 0x118AB2]
    }

    private var notificationsRow: some View {
        HStack {
            Text("Notifications")
                .appFont(16)
                .foregroundStyle(ink)
            Spacer()
            Toggle("", isOn: $notifications)
                .labelsHidden()
                .tint(accent)
        }
        .padding(.horizontal, 16)
        .frame(height: 60)
        .background(.white)
        .clipShape(RoundedRectangle(cornerRadius: 16))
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

#Preview("Profile") {
    ProfileScreen(mutated: false)
        .twinshot("profile")
}

#Preview("Profile with differences") {
    ProfileScreen(mutated: true)
        .twinshot("profile-mutated")
}
