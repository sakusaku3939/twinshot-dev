#!/bin/sh
# Builds both sample apps, captures them and compares in both directions.
# Requires: a booted iOS simulator (402x874pt, e.g. iPhone 17 Pro), one
# running Android emulator, xcodegen, adb and uv.
set -eu

cd "$(dirname "$0")"
OUT=${OUT:-/tmp/twinshot-demo}
UDID=${UDID:-$(xcrun simctl list devices booted | grep -oE '[0-9A-F-]{36}' | head -1)}
rm -rf "$OUT"

# iOS: fixed status bar, then capture through the XCUITest helper.
xcrun simctl status_bar "$UDID" override --time 9:41 --batteryState charged --batteryLevel 100 --wifiBars 3 --cellularBars 4
(cd ios && xcodegen generate --quiet)
TEST_RUNNER_TWINSHOT_OUT="$OUT/ios" xcodebuild test -quiet \
    -project ios/ProfileApp.xcodeproj -scheme ProfileApp \
    -destination "id=$UDID" -derivedDataPath "$OUT/DerivedData"

# Android: match the iPhone's logical size (402x874 at 3x) and freeze the status bar.
adb shell wm size 1206x2622
adb shell wm density 480
adb shell settings put system font_scale 1.0
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter > /dev/null
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0941 > /dev/null
adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false > /dev/null
(cd android && ./gradlew -q assembleDebug)
adb install -r -t android/app/build/outputs/apk/debug/app-debug.apk > /dev/null
for variant in profile profile-mutated; do
    extra=""
    [ "$variant" = profile-mutated ] && extra="--ez twinshotMutate true"
    # shellcheck disable=SC2086
    adb shell am start -S -W -n dev.twinshot.example/.MainActivity $extra > /dev/null
    sleep 2
    uv run --project .. twinshot capture android --out "$OUT/android/$variant"
done

status=0
for pair in android/profile:ios/profile android/profile:ios/profile-mutated \
            ios/profile:android/profile ios/profile:android/profile-mutated; do
    base=${pair%%:*}
    target=${pair##*:}
    echo "== $base -> $target"
    uv run --project .. twinshot compare "$OUT/$base" "$OUT/$target" \
        --out "$OUT/report/$(echo "$pair" | tr '/:' '_-')" || status=$?
done
exit 0
