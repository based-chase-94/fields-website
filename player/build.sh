#!/usr/bin/env bash
# Builds Fields Boards (fields-boards.apk) without Gradle or Android Studio, from Ubuntu's
# Android packages:
#   sudo apt-get install android-sdk-platform-23 aapt dalvik-exchange zipalign apksigner openjdk-21-jdk-headless
# (on a Mac, run it in an ubuntu:24.04 container). API 23's android.jar is enough: the app
# uses one newer class, stubbed in stubs/ for compiling only.
#
# Signing: KEYSTORE=/path/fields-boards.jks KEYPASS_FILE=/path/password.txt ./build.sh
# Every update must be signed with the same key, or Android refuses to install it over the
# old one. The key is kept out of this (public) repo; see README.md.
set -euo pipefail
cd "$(dirname "$0")"
: "${KEYSTORE:?set KEYSTORE to the signing keystore}"
: "${KEYPASS_FILE:?set KEYPASS_FILE to the file holding its password}"
JAR=/usr/lib/android-sdk/platforms/android-23/android.jar
OUT=build
rm -rf "$OUT" && mkdir -p "$OUT/stubs" "$OUT/classes"

javac --release 8 -nowarn -d "$OUT/stubs" -cp "$JAR" $(find stubs -name '*.java')
javac --release 8 -Xlint:-options -encoding UTF-8 -d "$OUT/classes" \
  -cp "$JAR:$OUT/stubs" $(find src -name '*.java')
dalvik-exchange --dex --output="$OUT/classes.dex" "$OUT/classes"

aapt package -f -M AndroidManifest.xml -S res -I "$JAR" -F "$OUT/unsigned.apk"
(cd "$OUT" && aapt add unsigned.apk classes.dex >/dev/null)
zipalign -f 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"
apksigner sign --ks "$KEYSTORE" --ks-pass "file:$KEYPASS_FILE" \
  --v4-signing-enabled false --out fields-boards.apk "$OUT/aligned.apk"
apksigner verify fields-boards.apk
echo "built $(pwd)/fields-boards.apk"
