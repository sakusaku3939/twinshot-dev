// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "TwinshotCapture",
    platforms: [.iOS(.v17)],
    products: [
        .library(name: "TwinshotCapture", targets: ["TwinshotCapture"]),
        // Only the .twinshot(_:) modifier, for the app's own code.
        .library(name: "TwinshotMarker", targets: ["TwinshotMarker"]),
        // Loaded into the test host with DYLD_INSERT_LIBRARIES; replaces every font with the test font.
        .library(name: "TwinshotFonts", type: .dynamic, targets: ["TwinshotFonts"]),
    ],
    targets: [
        .target(name: "TwinshotMarker", path: "ios/Sources/TwinshotMarker"),
        .target(name: "TwinshotFonts", path: "ios/Sources/TwinshotFonts", linkerSettings: [.linkedFramework("CoreText")]),
        .target(name: "TwinshotCapture", dependencies: ["TwinshotMarker"], path: "ios/Sources/TwinshotCapture"),
        .testTarget(name: "TwinshotCaptureTests", dependencies: ["TwinshotCapture"], path: "ios/Tests/TwinshotCaptureTests"),
    ]
)
