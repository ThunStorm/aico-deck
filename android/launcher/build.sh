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
out="$PWD/build"
product=${1:-launcher}
case "$product" in
    launcher) manifest=AndroidManifest.xml; apk=vibe-console-pro8.apk ;;
    music) manifest=AndroidManifest.music.xml; apk=vibe-music-pro8.apk ;;
    *) printf 'Usage: %s [launcher|music]\n' "$0" >&2; exit 2 ;;
esac
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes" "$work/dex" "$out"
qr="$PWD/lib/zxing-core-3.5.3.jar"
test "$(shasum -a 256 "$qr" | cut -d " " -f 1)" = 8d8064c1636fdaef7189dd9055c7d59950a8940a12f2293956446ec3c109fd82
if [ "$product" = music ]; then
    find "$PWD/src/dev" -name '*.java' > "$work/sources"
    for name in MusicActivity MusicPane MusicPlaybackService LauncherStyle; do
        printf '%s\n' "$PWD/src/local/vibeconsole/pro8/$name.java" >> "$work/sources"
    done
else
    find "$PWD/src" -name '*.java' ! -name 'MusicActivity.java' > "$work/sources"
fi
"${java_bin}javac" --release 8 -encoding UTF-8 -classpath "$android:$qr" -d "$work/classes" @"$work/sources"
"${java_bin}jar" cf "$work/classes.jar" -C "$work/classes" .
"$tools/d8" --min-api 28 --lib "$android" --output "$work/dex" "$work/classes.jar" "$qr"
if [ "$product" = launcher ]; then
    "$tools/aapt2" compile --dir res -o "$work/resources.zip"
    set -- "$work/resources.zip"
else
    set --
fi
"$tools/aapt2" link -I "$android" --manifest "$manifest" -A assets -o "$work/unsigned.apk" "$@"
(cd "$work/dex" && zip -q -j "$work/unsigned.apk" classes.dex)
"$tools/zipalign" -f 4 "$work/unsigned.apk" "$work/aligned.apk"

key=${VIBE_SIGNING_KEY:-$out/dev.keystore}
if [ ! -f "$key" ]; then
    if [ -n "${VIBE_SIGNING_KEY:-}" ]; then
        echo "Signing keystore not found: $key" >&2
        exit 1
    fi
    "${java_bin}keytool" -genkeypair -keystore "$key" -storepass android -keypass android \
        -alias vibe-dev -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=Vibe Console development'
fi
if [ -n "${VIBE_SIGNING_KEY:-}" ]; then
    "$tools/apksigner" sign --ks "$key" --out "$out/$apk" "$work/aligned.apk"
else
    "$tools/apksigner" sign --ks "$key" --ks-key-alias vibe-dev --ks-pass pass:android \
        --out "$out/$apk" "$work/aligned.apk"
fi
"$tools/apksigner" verify --min-sdk-version 28 "$out/$apk"
ls -l "$out/$apk"
