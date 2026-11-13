import SwiftUI

@main
struct ProfileApp: App {
    var body: some Scene {
        WindowGroup {
            ProfileScreen(mutated: ProcessInfo.processInfo.arguments.contains("-twinshotMutate"))
        }
    }
}
