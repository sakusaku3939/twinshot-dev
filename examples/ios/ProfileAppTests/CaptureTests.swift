@testable import ProfileApp
import CoreText
import SwiftUI
import TwinshotCapture
import XCTest

/// Renders each screen at 402x874 at 3x with the shared test font, for
/// comparison with the Android rendering. Paths come from TWINSHOT_OUT and
/// TWINSHOT_FONTS (forwarded by xcodebuild as TEST_RUNNER_TWINSHOT_*).
@MainActor
final class CaptureTests: XCTestCase {
    private static let faces: [Font.Weight: String] = [
        .regular: "NotoSansTwinshot-Regular",
        .semibold: "NotoSansTwinshot-SemiBold",
        .bold: "NotoSansTwinshot-Bold",
    ]
    /// Same metrics, no outlines: rendering with these finds where text is.
    private static let blankFaces = faces.mapValues { $0.replacingOccurrences(of: "NotoSansTwinshot", with: "NotoSansTwinshotBlank") }

    override func setUp() async throws {
        let fonts = try XCTUnwrap(ProcessInfo.processInfo.environment["TWINSHOT_FONTS"], "set TEST_RUNNER_TWINSHOT_FONTS")
        for name in Array(Self.faces.values) + Array(Self.blankFaces.values) {
            let url = URL(fileURLWithPath: fonts).appendingPathComponent("\(name).ttf") as CFURL
            CTFontManagerRegisterFontsForURL(url, .process, nil)
        }
    }

    func testProfile() throws {
        try capture(ProfileScreen(mutated: false), name: "profile")
    }

    func testProfileMutated() throws {
        try capture(ProfileScreen(mutated: true), name: "profile-mutated")
    }

    private func capture(_ view: some View, name: String) throws {
        let out = try XCTUnwrap(ProcessInfo.processInfo.environment["TWINSHOT_OUT"], "set TEST_RUNNER_TWINSHOT_OUT")
        try Twinshot.capture(
            size: CGSize(width: 402, height: 874),
            to: URL(fileURLWithPath: out).appendingPathComponent(name)
        ) { showText in
            view.environment(\.appFontFaces, showText ? Self.faces : Self.blankFaces)
        }
    }
}
