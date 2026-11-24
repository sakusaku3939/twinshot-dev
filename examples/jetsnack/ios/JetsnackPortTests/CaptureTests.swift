@testable import JetsnackPort
import CoreText
import SwiftUI
import TwinshotCapture
import XCTest

@MainActor
final class CaptureTests: XCTestCase {
    private static let faces: [Font.Weight: String] = [
        .regular: "NotoSansTwinshot-Regular",
        .semibold: "NotoSansTwinshot-SemiBold",
        .bold: "NotoSansTwinshot-Bold",
    ]
    override func setUp() async throws {
        let fonts = try XCTUnwrap(ProcessInfo.processInfo.environment["TWINSHOT_FONTS"], "set TEST_RUNNER_TWINSHOT_FONTS")
        for name in Self.faces.values {
            let url = URL(fileURLWithPath: fonts).appendingPathComponent("\(name).ttf") as CFURL
            CTFontManagerRegisterFontsForURL(url, .process, nil)
        }
    }

    func testDetail() throws {
        let out = try XCTUnwrap(ProcessInfo.processInfo.environment["TWINSHOT_OUT"], "set TEST_RUNNER_TWINSHOT_OUT")
        try Twinshot.capture(
            size: CGSize(width: 402, height: 874),
            to: URL(fileURLWithPath: out).appendingPathComponent("detail")
        ) {
            SnackDetailScreen().environment(\.appFontFaces, Self.faces)
        }
    }

    func testCart() throws {
        let out = try XCTUnwrap(ProcessInfo.processInfo.environment["TWINSHOT_OUT"], "set TEST_RUNNER_TWINSHOT_OUT")
        try Twinshot.capture(
            size: CGSize(width: 402, height: 874),
            to: URL(fileURLWithPath: out).appendingPathComponent("cart")
        ) {
            CartScreen().environment(\.appFontFaces, Self.faces)
        }
    }
}
