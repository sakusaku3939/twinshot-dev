// swift-tools-version:5.9
import PackageDescription

let package = Package(
    name: "TwinshotCapture",
    platforms: [.iOS(.v17)],
    products: [
        .library(name: "TwinshotCapture", targets: ["TwinshotCapture"]),
    ],
    targets: [
        .target(name: "TwinshotCapture", path: "ios/Sources/TwinshotCapture"),
        .testTarget(name: "TwinshotCaptureTests", dependencies: ["TwinshotCapture"], path: "ios/Tests/TwinshotCaptureTests"),
    ]
)
