#!/bin/sh
# Repeat the portable code and protocol checks without touching installed apps.
set -eu
cd "$(dirname "$0")/../../.."
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}}
java=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home}
scratch=$(mktemp -d "${TMPDIR:-/tmp}/aico-cast-auto.XXXXXX")
trap 'rm -rf "$scratch"' EXIT

"$java/bin/javac" --release 8 -encoding UTF-8 -d "$scratch" \
    android/cast/src/local/aicodeck/pro8/cast/CastViewport.java \
    android/cast/src/local/aicodeck/pro8/cast/CastDockLayout.java android/cast/src/local/aicodeck/pro8/cast/CastFourFinger.java \
    android/cast/src/local/aicodeck/pro8/cast/TerminalOutput.java android/cast/tests/*.java
for test in CastViewportTest CastDockLayoutTest TerminalOutputTest; do
    "$java/bin/java" -cp "$scratch" "local.aicodeck.pro8.cast.$test"
done
"$java/bin/javac" --release 8 -encoding UTF-8 -cp "$sdk/platforms/android-34/android.jar" \
    -d "$scratch" android/cast/tests/field-audio/FieldAudioActivity.java \
    android/cast/src/local/aicodeck/pro8/cast/CastAudio.java
xcrun clang -Wall -Wextra -Werror -fsyntax-only mac/cast/Bridge/CastPTY.c
xcrun swiftc -swift-version 5 -typecheck \
    -import-objc-header mac/cast/Bridge/VirtualDisplay.h mac/cast/Sources/*.swift
xcrun swiftc -swift-version 5 -warnings-as-errors -typecheck mac/cast/tests/field_window.swift
python3 -B mac/cast/tests/session.py
