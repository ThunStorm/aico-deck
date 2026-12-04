#!/bin/sh
set -eu
cd "$(dirname "$0")"
sdk=${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/opt/homebrew/share/android-commandlinetools}}
tools="$sdk/build-tools/${ANDROID_BUILD_TOOLS_VERSION:-34.0.0}"
android="$sdk/platforms/android-${ANDROID_COMPILE_SDK:-34}/android.jar"
if [ -z "${JAVA_HOME:-}" ] && [ -x /opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home/bin/javac ]; then
    export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
fi
java_bin=${JAVA_HOME:+$JAVA_HOME/bin/}
out=${VIBE_CAST_BUILD_DIR:-"$PWD/build"}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/dex" "$out"
find "$PWD/src" -name '*.java' > "$work/sources"
"${java_bin}javac" --release 8 -encoding UTF-8 -classpath "$android" -d "$work/classes" @"$work/sources"
"${java_bin}jar" cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 28 --lib "$android" --output "$work/dex" "$work/classes.jar"
"$tools/aapt2" compile --dir res -o "$work/res.zip"
"$tools/aapt2" link -I "$android" --manifest AndroidManifest.xml -o "$work/unsigned.apk" -R "$work/res.zip" --auto-add-overlay
(cd "$work/dex" && zip -q -j "$work/unsigned.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"
key=${VIBE_SIGNING_KEY:-$out/dev.keystore}
if [ -n "${VIBE_SIGNING_KEY:-}" ]; then
    "$tools/apksigner" sign --ks "$key" --out "$work/signed.apk" "$work/aligned.apk"
else
    if [ ! -f "$key" ]; then
        "${java_bin}keytool" -genkeypair -keystore "$key" -storepass android -keypass android \
            -alias vibe-dev -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Aico Deck Cast development'
    fi
    "$tools/apksigner" sign --ks "$key" --ks-key-alias vibe-dev --ks-pass pass:android \
        --out "$work/signed.apk" "$work/aligned.apk"
fi
"$tools/apksigner" verify --min-sdk-version 28 "$work/signed.apk"
mv "$work/signed.apk" "$out/aico-cast-pro8.apk"
ls -l "$out/aico-cast-pro8.apk"
