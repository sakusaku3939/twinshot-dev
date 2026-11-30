import SwiftUI

@MainActor
enum ViewTreeFixtures {
    struct NamedCard: View {
        var body: some View { Text("Ada Lovelace").padding(16) }
    }

    static var screens: [(String, AnyView, [String])] {
        return [
            ("plain", AnyView(NamedCard()), ["Ada Lovelace"]),
            ("list", AnyView(List(0..<8, id: \.self) { Text("Row number \($0)") }), (0..<8).map { "Row number \($0)" }),
            ("lazy-stack", AnyView(ScrollView { LazyVStack { ForEach(0..<8, id: \.self) { Text("Lazy item \($0)").frame(height: 40) } } }), (0..<8).map { "Lazy item \($0)" }),
            ("grid", AnyView(ScrollView { LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())]) { ForEach(0..<8, id: \.self) { Text("Cell \($0)").frame(height: 60) } } }), (0..<8).map { "Cell \($0)" }),
            ("nested", AnyView(ScrollView { VStack { Text("Heading"); ScrollView(.horizontal) { HStack { Text("Left"); Text("Right") }.padding(16) }; Text("Footer") }.padding(16) }), ["Heading", "Left", "Right", "Footer"]),
            ("effects", AnyView(ScrollView { VStack(alignment: .leading, spacing: 24) {
                Text("Scaled title").scaleEffect(0.8)
                Text("Rotated label").rotationEffect(.degrees(8))
                Text("Moved label").offset(x: 40, y: 10)
                Text("Nested turn").rotationEffect(.degrees(-6)).padding(8).scaleEffect(1.5, anchor: .topLeading)
                Text("Turned in depth").rotation3DEffect(.degrees(24), axis: (x: 0, y: 1, z: 0), anchor: .leading, perspective: 0.3)
                ScrollView(.horizontal) { Text("Margin row") }.contentMargins(.leading, 30)
            }.padding(16) }.contentMargins(.top, 40)), ["Scaled title", "Rotated label", "Moved label", "Nested turn", "Turned in depth", "Margin row"]),
            ("button-card", AnyView(VStack(spacing: 0) {
                Color.gray.frame(height: 72)
                ScrollView {
                    Button {} label: {
                        VStack(alignment: .leading) { Text("Card title"); Text("Card detail") }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(20)
                            .background(.white, in: .rect(cornerRadius: 16))
                            .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .padding(24)
                }
            }), ["Card title", "Card detail"]),
            ("form", AnyView(Form { Text("Account"); Toggle("Notifications", isOn: .constant(true)); Section("About") { Text("Version 1.0") } }), ["Account", "Notifications", "About", "Version 1.0"]),
            ("navigation", AnyView(NavigationStack { Text("Body text here").navigationTitle("Settings") }), ["Body text here"]),
        ]
    }
}
