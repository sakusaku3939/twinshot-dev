import SwiftUI
@testable import TwinshotCapture
import XCTest

/// Pixel validation needs an app-hosted test; an unhosted package runner
/// lays out UIKit views but drawHierarchy produces a black image.
@MainActor
final class ViewTreeRenderTests: XCTestCase {
    func testTextFramesCoverRenderedGlyphs() throws {
        for (name, screen, _) in ViewTreeFixtures.screens where !["form", "navigation"].contains(name) {
            var texts: [ViewTree.Object] = []
            let image = try Twinshot.render(
                screen.environment(\.colorScheme, .light).frame(width: 402, height: 600).background(Color.white),
                size: CGSize(width: 402, height: 600), scale: 3
            ) { root in
                texts = try ViewTree.read(root).text
            }
            try assertGlyphsInsideFrames(image, texts: texts, screen: name)
        }
    }

    private func assertGlyphsInsideFrames(_ image: UIImage, texts: [ViewTree.Object], screen: String) throws {
        let cg = try XCTUnwrap(image.cgImage)
        var rgba = [UInt8](repeating: 0, count: cg.width * cg.height * 4)
        try rgba.withUnsafeMutableBytes { bytes in
            let context = try XCTUnwrap(CGContext(data: bytes.baseAddress, width: cg.width, height: cg.height,
                bitsPerComponent: 8, bytesPerRow: cg.width * 4, space: CGColorSpaceCreateDeviceRGB(),
                bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue))
            context.draw(cg, in: CGRect(x: 0, y: 0, width: cg.width, height: cg.height))
        }
        let frames = texts.map { ViewTree.frame($0).insetBy(dx: -1, dy: -1) }
        var ink = 0, covered = 0
        for y in 0..<cg.height {
            for x in 0..<cg.width {
                let i = (y * cg.width + x) * 4
                if rgba[i] < 90 && rgba[i + 1] < 90 && rgba[i + 2] < 90 {
                    ink += 1
                    if frames.contains(where: { $0.contains(CGPoint(x: Double(x) / 3, y: Double(y) / 3)) }) {
                        covered += 1
                    }
                }
            }
        }
        XCTAssertGreaterThan(ink, 0, screen)
        XCTAssertGreaterThan(Double(covered) / Double(max(ink, 1)), 0.98, "text frame coverage: \(screen)")
    }

}
