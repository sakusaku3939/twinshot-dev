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
            ("form", AnyView(Form { Text("Account"); Toggle("Notifications", isOn: .constant(true)); Section("About") { Text("Version 1.0") } }), ["Account", "Notifications", "About", "Version 1.0"]),
            ("navigation", AnyView(NavigationStack { Text("Body text here").navigationTitle("Settings") }), ["Body text here"]),
        ]
    }
}
