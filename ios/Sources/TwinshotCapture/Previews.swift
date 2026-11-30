import CoreText
import DeveloperToolsSupport
import Foundation
import MachO
import SwiftUI
import TwinshotMarker

/// Captures the app's `#Preview`s.
///
/// A preview whose view is marked `.twinshot("<screen>")` (TwinshotMarker)
/// is captured as `<screen>`, and compared with the Android preview marked
/// `@Twinshot("<screen>")`. The mark is read through a public preference key,
/// by laying each preview out once.
///
/// Previews have no public API to list or render them. They are found from
/// the Swift runtime's protocol conformance records (`PreviewRegistry`, which
/// the `#Preview` macro conforms to), and their views are read out of
/// `DeveloperToolsSupport.Preview` by reflection.
extension Twinshot {
    public enum PreviewError: Error, CustomStringConvertible {
        case missingEnvironment(String)
        case fontsNotReplaced
        case invalidPreview(String)
        /// Previews could not be read as twinshot expects; the Xcode version is likely unsupported.
        case unsupported(String)
        case failed([String])

        public var description: String {
            switch self {
            case let .missingEnvironment(name):
                return "\(name) is not set; launch tests with TEST_RUNNER_\(name)"
            case .fontsNotReplaced:
                return "fonts are not replaced with the test font; pass TEST_RUNNER_DYLD_INSERT_LIBRARIES=__CURRENT_VALUE__:<TwinshotFonts> and TEST_RUNNER_TWINSHOT_FONTS to xcodebuild"
            case let .invalidPreview(reason):
                return reason
            case let .unsupported(reason):
                return "cannot read #Preview: \(reason)"
            case let .failed(errors):
                return errors.joined(separator: "\n")
            }
        }
    }

    /// Renders every preview marked `.twinshot("<screen>")` into
    /// `$TWINSHOT_OUT/<screen>`. Every font is drawn as the test font, which
    /// TwinshotFonts (loaded with DYLD_INSERT_LIBRARIES) puts in place of the
    /// app's fonts. `wrap` puts each preview inside what the app's previews
    /// need around them (for example an environment value the screen reads).
    /// A preview that draws characters the test font has no glyph for fails,
    /// and nothing is written for it.
    ///
    /// With `all`, unmarked previews are captured too, named after their
    /// source location (`CartScreen.swift:12`), for `twinshot pair` to suggest
    /// which previews to mark. Previews with traits are left out then, as
    /// twinshot does not apply them.
    public static func capturePreviews<Wrapped: View>(
        size: CGSize,
        scale: CGFloat = 3,
        all: Bool = false,
        wrap: (AnyView) -> Wrapped
    ) throws {
        guard let out = ProcessInfo.processInfo.environment["TWINSHOT_OUT"] else { throw PreviewError.missingEnvironment("TWINSHOT_OUT") }
        guard fontsReplaced() else { throw PreviewError.fontsNotReplaced }
        guard let fonts = ProcessInfo.processInfo.environment["TWINSHOT_FONTS"] else { throw PreviewError.missingEnvironment("TWINSHOT_FONTS") }
        let glyphs = try TestFontGlyphs(directory: URL(fileURLWithPath: fonts))

        var screens: [String: String] = [:]
        var errors: [String] = []
        for entry in try previewEntries() where entry.isView {
            do {
                let view = try previewView(entry.preview)
                let screen: String
                if let marked = markedScreen(view, size: size) {
                    screen = marked
                    guard !screen.isEmpty, !screen.contains("/") else { throw PreviewError.invalidPreview("invalid twinshot screen name") }
                    guard !entry.hasTraits else { throw PreviewError.invalidPreview("twinshot does not apply preview traits; remove them from this preview") }
                } else if all, !entry.hasTraits {
                    screen = entry.location
                } else {
                    continue
                }
                if let other = screens[screen] {
                    throw PreviewError.invalidPreview(".twinshot(\"\(screen)\") also marks the preview at \(other)")
                }
                screens[screen] = entry.location
                try capture(size: size, scale: scale, to: URL(fileURLWithPath: out).appendingPathComponent(screen), glyphs: glyphs) {
                    wrap(view)
                }
            } catch {
                errors.append("\(entry.location): \(error)")
            }
        }
        if !errors.isEmpty { throw PreviewError.failed(errors) }
        if screens.isEmpty {
            throw PreviewError.invalidPreview(all ? "no SwiftUI #Preview without traits was found" : "no #Preview is marked .twinshot(_:)")
        }
    }

    /// Renders every marked preview as it is; see ``capturePreviews(size:scale:all:wrap:)``.
    public static func capturePreviews(size: CGSize, scale: CGFloat = 3, all: Bool = false) throws {
        try capturePreviews(size: size, scale: scale, all: all) { $0 }
    }

    /// Whether TwinshotFonts replaces fonts in this process: a system font comes back as the test font.
    static func fontsReplaced() -> Bool {
        let font = CTFontCreateWithFontDescriptor(CTFontDescriptorCreateWithAttributes([kCTFontFamilyNameAttribute: "Helvetica"] as CFDictionary), 17, nil)
        return (CTFontCopyPostScriptName(font) as String).hasPrefix("NotoSansTwinshot")
    }

    /// The screen `view` is marked as, read by laying it out once.
    static func markedScreen(_ view: AnyView, size: CGSize) -> String? {
        var screen: String?
        _ = render(view.onPreferenceChange(TwinshotScreenKey.self) { screen = $0 }, size: size, scale: 1) { _ in }
        return screen
    }

    /// A `#Preview` and what twinshot reads from it.
    struct PreviewEntry {
        /// `<file>:<line>` of the `#Preview`.
        let location: String
        /// Whether it previews a SwiftUI view (rather than a UIKit view or controller).
        let isView: Bool
        let hasTraits: Bool
        let preview: Preview
    }

    /// Every `#Preview` in the app bundle. Reading them relies on internals,
    /// so anything unexpected is an error rather than a preview left out.
    static func previewEntries() throws -> [PreviewEntry] {
        let registries = previewRegistries()
        guard !registries.isEmpty else {
            throw PreviewError.unsupported("no #Preview was found in the app; if it has some, previews cannot be listed with this Xcode")
        }
        return try registries.map { registry in
            let location = "\(registry.fileID.split(separator: "/").last ?? ""):\(registry.line)"
            let preview = try registry.makePreview()
            guard let dataSource = try field(preview, "dataSource"),
                  let source = Mirror(reflecting: dataSource).children.first?.value,
                  let category = try field(source, "contentCategory"),
                  let kind = try field(category, "rawValue") as? String
            else {
                throw PreviewError.unsupported("\(location): the preview content kind cannot be read")
            }
            guard let traits = try field(preview, "traits"), Mirror(reflecting: traits).displayStyle == .collection else {
                throw PreviewError.unsupported("\(location): the preview traits are not a list")
            }
            return PreviewEntry(location: location, isView: kind == "SwiftUI.View", hasTraits: !Mirror(reflecting: traits).children.isEmpty, preview: preview)
        }
    }

    /// The stored property `label` of `value`, with an optional unwrapped.
    private static func field(_ value: Any, _ label: String) throws -> Any? {
        guard let found = Mirror(reflecting: value).children.first(where: { $0.label == label })?.value else {
            throw PreviewError.unsupported("\(type(of: value)) has no \(label)")
        }
        let mirror = Mirror(reflecting: found)
        return mirror.displayStyle == .optional ? mirror.children.first?.value : found
    }

    static func previewView(_ preview: Preview) throws -> AnyView {
        guard let dataSource = child(preview, "dataSource"),
              let source = child(dataSource, nil),
              let structure = child(source, "structure"),
              let single = child(structure, nil),
              let makeBody = child(single, nil)
        else { throw PreviewError.invalidPreview("unsupported preview: not a single view preview") }
        // The closure returns SwiftUI's internal ViewPreviewBody. Its type is
        // the result type in the closure's function type metadata (Swift ABI:
        // kind, flags, result type).
        let functionType = unsafeBitCast(type(of: makeBody) as Any.Type, to: UnsafeRawPointer.self)
        let resultType = unsafeBitCast(functionType.load(fromByteOffset: 16, as: UnsafeRawPointer.self), to: Any.Type.self)
        func call<Result>(_: Result.Type) -> Any? {
            (makeBody as? @MainActor () -> Result).map { $0() }
        }
        guard let body = _openExistential(resultType, do: call),
              let view = child(body, "body") as? any View
        else { throw PreviewError.invalidPreview("unsupported preview: the body is not a view") }
        return AnyView(view)
    }

    /// The child of `value` with `label` (or the first child), with optionals unwrapped.
    private static func child(_ value: Any, _ label: String?) -> Any? {
        let children = Mirror(reflecting: value).children
        guard let found = (label == nil ? children.first : children.first { $0.label == label })?.value else { return nil }
        let mirror = Mirror(reflecting: found)
        return mirror.displayStyle == .optional ? mirror.children.first?.value : found
    }

    /// Non-generic types in the app bundle that conform to PreviewRegistry.
    static func previewRegistries() -> [any PreviewRegistry.Type] {
        var registries: [any PreviewRegistry.Type] = []
        let bundle = Bundle.main.bundlePath
        for index in 0..<_dyld_image_count() {
            guard let path = _dyld_get_image_name(index).map(String.init(cString:)), path.hasPrefix(bundle),
                  let header = _dyld_get_image_header(index) else { continue }
            var size: UInt = 0
            let machHeader = UnsafeRawPointer(header).assumingMemoryBound(to: mach_header_64.self)
            guard let section = getsectiondata(machHeader, "__TEXT", "__swift5_proto", &size) else { continue }
            for offset in stride(from: 0, to: Int(size), by: 4) {
                if let type = conformingType(UnsafeRawPointer(section) + offset, protocolName: "PreviewRegistry"),
                   let registry = type as? any PreviewRegistry.Type {
                    registries.append(registry)
                }
            }
        }
        return registries
    }

    private static func relative(_ field: UnsafeRawPointer) -> UnsafeRawPointer {
        field + Int(field.load(as: Int32.self))
    }

    /// The type a protocol conformance record (Swift ABI: ProtocolConformanceDescriptor)
    /// is for, when the protocol is `protocolName` and the type is a non-generic type
    /// referenced directly.
    private static func conformingType(_ record: UnsafeRawPointer, protocolName: String) -> Any.Type? {
        let conformance = relative(record)
        let protocolOffset = Int(conformance.load(as: Int32.self))
        var proto = conformance + (protocolOffset & ~1)
        if protocolOffset & 1 != 0 {
            guard let indirect = proto.load(as: UnsafeRawPointer?.self) else { return nil }
            proto = indirect
        }
        // ProtocolDescriptor: flags, parent, name.
        guard String(cString: relative(proto + 8).assumingMemoryBound(to: CChar.self)) == protocolName else { return nil }
        // Conformance flags bits 3-5: the type reference kind; 0 is a direct type descriptor.
        guard ((conformance + 12).load(as: UInt32.self) >> 3) & 7 == 0 else { return nil }
        // TypeContextDescriptor: flags (0x80 is generic), parent, name, metadata accessor.
        let descriptor = relative(conformance + 4)
        guard descriptor.load(as: UInt32.self) & 0x80 == 0 else { return nil }
        typealias MetadataAccessor = @convention(c) (Int) -> UnsafeRawPointer
        let accessor = unsafeBitCast(relative(descriptor + 12), to: MetadataAccessor.self)
        return unsafeBitCast(accessor(0), to: Any.Type.self)
    }
}
