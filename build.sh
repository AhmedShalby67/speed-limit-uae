#!/bin/bash
# Builds SpeedLimit.apk without Gradle, using only the Android SDK command-line tools.
# Requires: JAVA_HOME (JDK 17), ANDROID_HOME with build-tools;34.0.0 and platforms;android-29,
# and HELPER_KEYSTORE_PASS (stored in .keystore-pass beside helper.keystore).
set -euo pipefail
: "${HELPER_KEYSTORE_PASS:?set HELPER_KEYSTORE_PASS (stored in .keystore-pass)}"

ROOT="$(cd "$(dirname "$0")" && pwd)"
BUILD_TOOLS="$ANDROID_HOME/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-29/android.jar"
OUT="$ROOT/build"
read -r CODE NAME < "$ROOT/VERSION"
KEYSTORE="$ROOT/helper.keystore"

for required in "$BUILD_TOOLS/aapt2" "$BUILD_TOOLS/d8" "$ANDROID_JAR" "$JAVA_HOME/bin/javac" "$KEYSTORE" "$ROOT/assets/roads.bin"; do
    [ -e "$required" ] || { echo "Missing: $required" >&2; exit 1; }
done

rm -rf "$OUT" && mkdir -p "$OUT/classes" "$OUT/dex" "$OUT/gen"

"$BUILD_TOOLS/aapt2" compile --dir "$ROOT/res" -o "$OUT/res.zip"
"$BUILD_TOOLS/aapt2" link -o "$OUT/base.apk" -I "$ANDROID_JAR" \
    --manifest "$ROOT/AndroidManifest.xml" -R "$OUT/res.zip" -A "$ROOT/assets" --auto-add-overlay --java "$OUT/gen" \
    --min-sdk-version 26 --target-sdk-version 29 \
    --version-code "$CODE" --version-name "$NAME"

"$JAVA_HOME/bin/javac" -source 8 -target 8 -Xlint:-options -Xlint:deprecation \
    -bootclasspath "$ANDROID_JAR" -classpath "$BUILD_TOOLS/core-lambda-stubs.jar" \
    -d "$OUT/classes" $(find "$ROOT/src" "$OUT/gen" -name '*.java')

"$BUILD_TOOLS/d8" --release --min-api 26 --lib "$ANDROID_JAR" --output "$OUT/dex" \
    $(find "$OUT/classes" -name '*.class')

(cd "$OUT/dex" && zip -q -j "$OUT/base.apk" classes.dex)
"$BUILD_TOOLS/zipalign" -f -p 4 "$OUT/base.apk" "$OUT/aligned.apk"
"$BUILD_TOOLS/apksigner" sign --ks "$KEYSTORE" --ks-key-alias helper \
    --ks-pass env:HELPER_KEYSTORE_PASS --out "$ROOT/SpeedLimit.apk" "$OUT/aligned.apk"

"$BUILD_TOOLS/apksigner" verify "$ROOT/SpeedLimit.apk"
echo "Built $ROOT/SpeedLimit.apk"
