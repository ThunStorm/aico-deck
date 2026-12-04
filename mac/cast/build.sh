#!/bin/sh
set -eu
cd "$(dirname "$0")"
arch=${VIBE_MAC_ARCH:-$(uname -m)}
case "$arch" in arm64|x86_64) ;; *) exit 2 ;; esac
out=${VIBE_CAST_BUILD_DIR:-$PWD/build}
mkdir -p "$out"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
app="$work/Aico Deck Cast.app"
mkdir -p "$app/Contents/MacOS"
cp Info.plist "$app/Contents/"
mkdir -p "$app/Contents/Resources"
cp Bridge/Annex-LICENSE.txt "$app/Contents/Resources/"
xcrun swift Art/render.swift "$work"
iconutil -c icns "$work/CastIcon.iconset" -o "$app/Contents/Resources/CastIcon.icns"
cp "$work"/MenuTemplate*.png "$app/Contents/Resources/"
xcrun clang -fobjc-arc -target "$arch-apple-macos14.0" -c Bridge/VirtualDisplay.m -o "$work/VirtualDisplay.o"
xcrun clang -Wall -Wextra -Werror -target "$arch-apple-macos14.0" -c Bridge/CastPTY.c -o "$work/CastPTY.o"
qa_flag=
if [ "${VIBE_CAST_QA:-0}" = 1 ]; then qa_flag="-DCAST_QA"; fi
xcrun swiftc $qa_flag -swift-version 5 -O -target "$arch-apple-macos14.0" \
    -import-objc-header Bridge/VirtualDisplay.h Sources/*.swift "$work/VirtualDisplay.o" "$work/CastPTY.o" \
    -o "$app/Contents/MacOS/AicoCast"
codesign --force --sign "${VIBE_MAC_SIGN_IDENTITY:--}" "$app"
codesign --verify --strict "$app"
ditto "$app" "$out/Aico Deck Cast.app"
rm -f "$out/aico-cast-mac.zip"
ditto -c -k --keepParent "$out/Aico Deck Cast.app" "$out/aico-cast-mac.zip"
ls -l "$out/aico-cast-mac.zip"
