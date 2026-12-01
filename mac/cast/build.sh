#!/bin/sh
set -eu
cd "$(dirname "$0")"
arch=${VIBE_MAC_ARCH:-$(uname -m)}
case "$arch" in arm64|x86_64) ;; *) exit 2 ;; esac
out=${VIBE_CAST_BUILD_DIR:-$PWD/build}
mkdir -p "$out"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
app="$work/Vibe Cast.app"
mkdir -p "$app/Contents/MacOS"
cp Info.plist "$app/Contents/"
mkdir -p "$app/Contents/Resources"
cp Bridge/Annex-LICENSE.txt "$app/Contents/Resources/"
xcrun clang -fobjc-arc -target "$arch-apple-macos14.0" -c Bridge/VirtualDisplay.m -o "$work/VirtualDisplay.o"
qa_flag=
if [ "${VIBE_CAST_QA:-0}" = 1 ]; then qa_flag="-DCAST_QA"; fi
xcrun swiftc $qa_flag -swift-version 5 -O -target "$arch-apple-macos14.0" \
    -import-objc-header Bridge/VirtualDisplay.h Sources/*.swift "$work/VirtualDisplay.o" \
    -o "$app/Contents/MacOS/VibeCast"
codesign --force --sign "${VIBE_MAC_SIGN_IDENTITY:--}" "$app"
codesign --verify --strict "$app"
ditto "$app" "$out/Vibe Cast.app"
rm -f "$out/vibe-cast-mac.zip"
ditto -c -k --keepParent "$out/Vibe Cast.app" "$out/vibe-cast-mac.zip"
ls -l "$out/vibe-cast-mac.zip"
