// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "TwinshotCapture",
    platforms: [.iOS(.v15)],
    products: [
        .library(name: "TwinshotCapture", targets: ["TwinshotCapture"]),
    ],
    targets: [
        .target(
            name: "TwinshotCapture",
            path: "ios/Sources/TwinshotCapture",
            linkerSettings: [.linkedFramework("XCTest")]
        ),
    ]
)
