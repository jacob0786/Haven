#!/usr/bin/env bash
# Builds a signed release APK without Gradle: aapt2 -> javac -> dx -> zipalign -> apksigner.
set -euo pipefail
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${HAVEN_SDK:-/home/claude/sdk}"
BT="${HAVEN_BUILD_TOOLS:-/usr/lib/android-sdk/build-tools/debian}"
COMPILE_JAR="$SDK/android.jar"      # API 35 classes
LINK_JAR="$SDK/android-34.jar"      # API 34 resources (aapt2 2.19 can't parse API 35's table)
KEYS="${HAVEN_KEYS:-/home/claude/haven-keys}"
OUT="$ROOT/build"

rm -rf "$OUT"
mkdir -p "$OUT/classes" "$OUT/gen"

echo "[1/6] Compiling resources"
aapt2 compile --dir "$ROOT/res" -o "$OUT/res.zip"

echo "[2/6] Linking manifest and resources"
aapt2 link -I "$LINK_JAR" --manifest "$ROOT/AndroidManifest.xml" \
  --min-sdk-version 34 --target-sdk-version 35 --version-code 3 --version-name 1.0.2 \
  --java "$OUT/gen" -o "$OUT/base.apk" "$OUT/res.zip"

echo "[3/6] Compiling Java"
find "$ROOT/src" "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -source 8 -target 8 -encoding UTF-8 -Xlint:all -Xlint:-options -Xlint:-serial -Xlint:-deprecation -Werror \
  -bootclasspath "$COMPILE_JAR" -d "$OUT/classes" @"$OUT/sources.txt"

echo "[4/6] Converting to Dalvik bytecode"
java -jar "$BT/lib/dx.jar" --dex --min-sdk-version=26 --output="$OUT/classes.dex" "$OUT/classes"

echo "[5/6] Packaging and aligning"
cp "$OUT/base.apk" "$OUT/unsigned.apk"
(cd "$OUT" && zip -q -X unsigned.apk classes.dex)
"$BT/zipalign" -f -p 4 "$OUT/unsigned.apk" "$OUT/aligned.apk"

echo "[6/6] Signing"
if [ ! -f "$KEYS/haven-release.jks" ]; then
  mkdir -p "$KEYS" && chmod 700 "$KEYS"
  head -c 24 /dev/urandom | base64 | tr -d '/+=' > "$KEYS/password.txt"
  chmod 600 "$KEYS/password.txt"
  keytool -genkeypair -keystore "$KEYS/haven-release.jks" -storetype PKCS12 \
    -storepass "$(cat "$KEYS/password.txt")" -alias haven -keyalg RSA -keysize 4096 \
    -validity 10000 -dname "CN=Haven Personal Health, O=Personal" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYS/haven-release.jks" --ks-key-alias haven \
  --ks-pass file:"$KEYS/password.txt" --min-sdk-version 24 --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --out "$OUT/Haven.apk" "$OUT/aligned.apk"
echo "Built $OUT/Haven.apk ($(du -h "$OUT/Haven.apk" | cut -f1))"
