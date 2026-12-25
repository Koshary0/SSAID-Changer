#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
ROOT="$(pwd)"
[ -z "${JAVA_HOME:-}" ] && [ -d "$ROOT/toolchain/jdk" ] && JAVA_HOME="$ROOT/toolchain/jdk"
[ -z "${JAVA_HOME:-}" ] && [ -d "$ROOT/../toolchain/jdk" ] && JAVA_HOME="$(cd "$ROOT/../toolchain/jdk" && pwd)"
[ -z "${JAVA_HOME:-}" ] && [ -d "$ROOT/../../toolchain/jdk" ] && JAVA_HOME="$(cd "$ROOT/../../toolchain/jdk" && pwd)"
[ -z "${ANDROID_HOME:-}" ] && [ -d "$ROOT/toolchain/android-sdk" ] && ANDROID_HOME="$ROOT/toolchain/android-sdk"
[ -z "${ANDROID_HOME:-}" ] && [ -d "$ROOT/../toolchain/android-sdk" ] && ANDROID_HOME="$(cd "$ROOT/../toolchain/android-sdk" && pwd)"
[ -z "${ANDROID_HOME:-}" ] && [ -d "$ROOT/../../toolchain/android-sdk" ] && ANDROID_HOME="$(cd "$ROOT/../../toolchain/android-sdk" && pwd)"
export JAVA_HOME="${JAVA_HOME:?Set JAVA_HOME to a JDK 17}"
export ANDROID_HOME="${ANDROID_HOME:?Set ANDROID_HOME to an Android SDK with platform 36 + build-tools 36}"
export PATH="$JAVA_HOME/bin:$PATH"
MIN_SDK="$(sed -n 's/.*minSdkVersion="\([0-9]*\)".*/\1/p' AndroidManifest.xml | head -1)"
TARGET_SDK="$(sed -n 's/.*targetSdkVersion="\([0-9]*\)".*/\1/p' AndroidManifest.xml | head -1)"
BT="$ANDROID_HOME/build-tools/$TARGET_SDK.0.0"
[ -d "$BT" ] || BT="$ANDROID_HOME/build-tools/35.0.0"
[ -d "$BT" ] || BT="$ANDROID_HOME/build-tools/34.0.0"
ANDROID_JAR="$ANDROID_HOME/platforms/android-$TARGET_SDK/android.jar"
[ -f "$ANDROID_JAR" ] || ANDROID_JAR="$ANDROID_HOME/platforms/android-35/android.jar"
[ -f "$ANDROID_JAR" ] || ANDROID_JAR="$ANDROID_HOME/platforms/android-34/android.jar"
KEYSTORE="${KEYSTORE:-$ROOT/ssaid-changer.keystore}"
KS_PASS="${KS_PASS:-}"
if [ -z "$KS_PASS" ]; then
  echo "Set KS_PASS to the signing keystore password (choose a strong one for a new keystore; it is required to sign updates later)." >&2
  exit 1
fi
KS_KEY_PASS="${KS_KEY_PASS:-$KS_PASS}"
export KS_PASS KS_KEY_PASS
OUT_APK="${OUT_APK:-$ROOT/SSAID-Changer.apk}"
BUILD=build
if [ "${SKIP_TESTS:-0}" != "1" ]; then
  "$ROOT/run-tests.sh"
fi
rm -rf "$BUILD"; mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/stub-classes"

"$BT/aapt2" compile --dir res -o "$BUILD/res.zip"
"$BT/aapt2" link -o "$BUILD/unsigned.apk" -I "$ANDROID_JAR" \
  --manifest AndroidManifest.xml -A assets --java "$BUILD/gen" \
  --min-sdk-version "$MIN_SDK" --target-sdk-version "$TARGET_SDK" "$BUILD/res.zip"

find stubs -name '*.java' > "$BUILD/stubs.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -d "$BUILD/stub-classes" @"$BUILD/stubs.txt"
"$JAVA_HOME/bin/jar" cf "$BUILD/xposed-stub.jar" -C "$BUILD/stub-classes" .

find src "$BUILD/gen" -name '*.java' > "$BUILD/sources.txt"
"$JAVA_HOME/bin/javac" -encoding UTF-8 -source 8 -target 8 \
  -cp "$ANDROID_JAR:$BUILD/xposed-stub.jar" \
  -d "$BUILD/classes" @"$BUILD/sources.txt"

"$BT/d8" --lib "$ANDROID_JAR" --min-api "$MIN_SDK" --output "$BUILD" \
  $(find "$BUILD/classes" -name '*.class')
(cd "$BUILD" && zip -q unsigned.apk classes.dex)
"$BT/zipalign" -f 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

if [ ! -f "$KEYSTORE" ]; then
  "$JAVA_HOME/bin/keytool" -genkeypair -keystore "$KEYSTORE" \
    -alias ssaid -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass:env KS_PASS -keypass:env KS_KEY_PASS \
    -dname "CN=SSAID Changer"
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass env:KS_PASS \
  --key-pass env:KS_KEY_PASS --out "$OUT_APK" "$BUILD/aligned.apk"
"$BT/apksigner" verify --verbose "$OUT_APK"
echo "Built: $OUT_APK"
