import TwinshotCapture
import XCTest

/// Captures the profile screen for twinshot. The output directory comes from
/// the TWINSHOT_OUT environment variable (forwarded by xcodebuild as
/// TEST_RUNNER_TWINSHOT_OUT).
final class CaptureTests: XCTestCase {
    func testCaptureProfile() throws {
        try capture(arguments: [], name: "profile")
    }

    func testCaptureProfileMutated() throws {
        try capture(arguments: ["-twinshotMutate"], name: "profile-mutated")
    }

    private func capture(arguments: [String], name: String) throws {
        let out = try XCTUnwrap(ProcessInfo.processInfo.environment["TWINSHOT_OUT"], "set TEST_RUNNER_TWINSHOT_OUT")
        let app = XCUIApplication()
        app.launchArguments = arguments
        app.launch()
        XCTAssertTrue(app.staticTexts["title"].waitForExistence(timeout: 10))
        try Twinshot.capture(app, to: URL(fileURLWithPath: out).appendingPathComponent(name))
    }
}
