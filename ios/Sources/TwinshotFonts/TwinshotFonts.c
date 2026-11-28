// Replaces every font with the twinshot test font, so that apps need no font
// switch for tests (as on Android).
//
// SwiftUI creates its fonts with CTFontCreateWithFontDescriptor, whichever
// font a view asks for (system, text style or custom). That call is
// interposed: the font it would return is swapped for the test font of the
// same size and nearest weight. Interposing only applies to libraries loaded
// at launch, so tests load this one with DYLD_INSERT_LIBRARIES (passed to
// xcodebuild as TEST_RUNNER_DYLD_INSERT_LIBRARIES=__CURRENT_VALUE__:<path>).
// The test font is registered from $TWINSHOT_FONTS before anything is drawn.

#include <CoreText/CoreText.h>
#include <stdlib.h>
#include <string.h>

static const char *const faces[] = {"NotoSansTwinshot-Regular", "NotoSansTwinshot-SemiBold", "NotoSansTwinshot-Bold"};
static int registered = 0;

__attribute__((constructor)) static void registerTestFont(void) {
    const char *dir = getenv("TWINSHOT_FONTS");
    if (!dir) return;
    registered = 1;
    for (int i = 0; i < 3; i++) {
        char path[4096];
        snprintf(path, sizeof path, "%s/%s.ttf", dir, faces[i]);
        CFURLRef url = CFURLCreateFromFileSystemRepresentation(NULL, (const UInt8 *)path, (CFIndex)strlen(path), false);
        if (!CTFontManagerRegisterFontsForURL(url, kCTFontManagerScopeProcess, NULL)) registered = 0;
        CFRelease(url);
    }
}

// Weights map to the test font's faces as Compose picks them on Android:
// up to medium is regular, semibold is semibold, bold and heavier are bold.
static const char *faceFor(CTFontRef font) {
    double weight = 0;
    CFDictionaryRef traits = CTFontCopyTraits(font);
    if (traits) {
        CFNumberRef value = CFDictionaryGetValue(traits, kCTFontWeightTrait);
        if (value) CFNumberGetValue(value, kCFNumberDoubleType, &weight);
        CFRelease(traits);
    }
    return weight >= 0.35 ? faces[2] : weight >= 0.25 ? faces[1] : faces[0];
}

static CTFontRef testFont(CTFontRef font, const CGAffineTransform *matrix) {
    if (!registered || !font) return font;
    CFStringRef name = CTFontCopyPostScriptName(font);
    int isTestFont = name && CFStringHasPrefix(name, CFSTR("NotoSansTwinshot"));
    if (name) CFRelease(name);
    if (isTestFont) return font;
    // The test font has no italic face; italic is synthesized as Android does,
    // with a 0.25 skew.
    CGAffineTransform skew = CGAffineTransformMake(1, 0, 0.25, 1, 0, 0);
    int italic = (CTFontGetSymbolicTraits(font) & kCTFontItalicTrait) != 0;
    CFStringRef face = CFStringCreateWithCString(NULL, faceFor(font), kCFStringEncodingUTF8);
    CTFontRef replacement = CTFontCreateWithName(face, CTFontGetSize(font), italic ? &skew : matrix);
    CFRelease(face);
    CFRelease(font);
    return replacement;
}

static CTFontRef twinshotCreateWithFontDescriptor(CTFontDescriptorRef descriptor, CGFloat size, const CGAffineTransform *matrix) {
    return testFont(CTFontCreateWithFontDescriptor(descriptor, size, matrix), matrix);
}

__attribute__((used)) static const struct { const void *replacement; const void *replacee; } interposers[]
    __attribute__((section("__DATA,__interpose"))) = {
        {(const void *)twinshotCreateWithFontDescriptor, (const void *)CTFontCreateWithFontDescriptor},
};
