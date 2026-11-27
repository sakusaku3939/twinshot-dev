#!/bin/sh
# Renders Jetsnack's snack detail and cart screens on Android and their SwiftUI
# port on iOS with the shared test font, then compares them.
# Requires: git, Xcode with a booted iOS simulator, xcodegen and a JDK.
set -eu

cd "$(dirname "$0")"
ROOT=$(cd ../.. && pwd)
OUT=${OUT:-/tmp/twinshot-jetsnack}
UDID=${UDID:-$(xcrun simctl list devices booted | grep -oE '[0-9A-F-]{36}' | head -1)}
COMMIT=09aae2013b3e5897f9679e2b7539f505f4f6f7f6
rm -rf "$OUT"

# Jetsnack at a fixed commit, with the changes in android/jetsnack.patch and the capture test.
if [ ! -d compose-samples ]; then
    git clone -q --filter=blob:none --no-checkout https://github.com/android/compose-samples
    git -C compose-samples sparse-checkout set Jetsnack
fi
git -C compose-samples checkout -q -f "$COMMIT"
git -C compose-samples clean -fdq Jetsnack
git -C compose-samples apply ../android/jetsnack.patch
TESTS=compose-samples/Jetsnack/app/src/test/java/com/example/jetsnack
mkdir -p "$TESTS"
cp android/PreviewCaptureTest.kt "$TESTS/"

(cd compose-samples/Jetsnack && ./gradlew -q :app:testDebugUnitTest --rerun --tests '*PreviewCaptureTest' -PtwinshotOut="$OUT/android")

(cd ios && xcodegen generate --quiet)
TEST_RUNNER_DYLD_INSERT_LIBRARIES="__CURRENT_VALUE__:$OUT/DerivedData/Build/Products/Debug-iphonesimulator/PackageFrameworks/TwinshotFonts.framework/TwinshotFonts" \
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 TEST_RUNNER_TWINSHOT_OUT="$OUT/ios" TEST_RUNNER_TWINSHOT_FONTS="$ROOT/fonts" xcodebuild test -quiet \
    -project ios/JetsnackPort.xcodeproj -scheme JetsnackPort \
    -destination "id=$UDID" -derivedDataPath "$OUT/DerivedData"

"$ROOT/jvm/gradlew" -p "$ROOT/jvm" -q :twinshot-core:installDist
"$ROOT/jvm/core/build/install/twinshot/bin/twinshot" compare "$OUT/android" "$OUT/ios" --out "$OUT/report" --html || true
