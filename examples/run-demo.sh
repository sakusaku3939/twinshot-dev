#!/bin/sh
# Renders the profile screen on both platforms with the shared test font and
# compares them in both directions, with and without the planted differences.
# Requires: Xcode with a booted iOS simulator, xcodegen and a JDK.
# No emulator is needed: Android renders on the JVM with Robolectric.
set -eu

cd "$(dirname "$0")"
ROOT=$(cd .. && pwd)
OUT=${OUT:-/tmp/twinshot-demo}
UDID=${UDID:-$(xcrun simctl list devices booted | grep -oE '[0-9A-F-]{36}' | head -1)}
rm -rf "$OUT"

(cd ios && xcodegen generate --quiet)
# TwinshotFonts (built into DerivedData) draws every font as the test font.
TEST_RUNNER_DYLD_INSERT_LIBRARIES="__CURRENT_VALUE__:$OUT/DerivedData/Build/Products/Debug-iphonesimulator/PackageFrameworks/TwinshotFonts.framework/TwinshotFonts" \
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 TEST_RUNNER_TWINSHOT_OUT="$OUT/ios" TEST_RUNNER_TWINSHOT_FONTS="$ROOT/fonts" xcodebuild test -quiet \
    -project ios/ProfileApp.xcodeproj -scheme ProfileApp \
    -destination "id=$UDID" -derivedDataPath "$OUT/DerivedData"

(cd android && ./gradlew -q :app:testDebugUnitTest --rerun -PtwinshotOut="$OUT/android")
"$ROOT/jvm/gradlew" -p "$ROOT/jvm" -q :twinshot-core:installDist

twinshot() {
    "$ROOT/jvm/core/build/install/twinshot/bin/twinshot" "$@" || true
}

echo "== same screens, Android -> iOS"
twinshot compare "$OUT/android" "$OUT/ios" --screen profile --out "$OUT/report/android-ios"
echo "== same screens, iOS -> Android"
twinshot compare "$OUT/ios" "$OUT/android" --screen profile --out "$OUT/report/ios-android"

# Planted differences: pair each platform's normal screen with the other's mutated one.
for base in android ios; do
    target=$([ "$base" = android ] && echo ios || echo android)
    mkdir -p "$OUT/pairs/$base-$target/base" "$OUT/pairs/$base-$target/target"
    ln -sfn "$OUT/$base/profile" "$OUT/pairs/$base-$target/base/profile"
    ln -sfn "$OUT/$target/profile-mutated" "$OUT/pairs/$base-$target/target/profile"
    echo "== planted differences, $base -> $target"
    twinshot compare "$OUT/pairs/$base-$target/base" "$OUT/pairs/$base-$target/target" --out "$OUT/report/$base-$target-mutated"
done
