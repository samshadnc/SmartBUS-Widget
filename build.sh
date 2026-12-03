#!/bin/bash
set -e

ANDROID_HOME="$HOME/Android/Sdk"
BUILD_TOOLS="$ANDROID_HOME/build-tools/34.0.0"
PLATFORM="$ANDROID_HOME/platforms/android-34/android.jar"
PROJECT="$(cd "$(dirname "$0")" && pwd)"
BUILD="$PROJECT/build"

echo "=== SmartBusWidget Builder ==="

# Clean
rm -rf "$BUILD"
mkdir -p "$BUILD/compiled_res" "$BUILD/gen" "$BUILD/classes" "$BUILD/dex" "$BUILD/apk"

# 1. Compile resources
echo "[1/5] Compiling resources..."
"$BUILD_TOOLS/aapt2" compile \
  --dir "$PROJECT/res" \
  -o "$BUILD/compiled_res.zip"

# 2. Link resources + generate R.java
echo "[2/5] Linking resources..."
"$BUILD_TOOLS/aapt2" link \
  -o "$BUILD/apk/base.apk" \
  -I "$PLATFORM" \
  --manifest "$PROJECT/AndroidManifest.xml" \
  --java "$BUILD/gen" \
  --auto-add-overlay \
  "$BUILD/compiled_res.zip"

# 3. Compile Java
echo "[3/5] Compiling Java..."
find "$PROJECT/src" "$BUILD/gen" -name "*.java" > "$BUILD/sources.txt"
javac -source 8 -target 8 \
  -classpath "$PLATFORM" \
  -d "$BUILD/classes" \
  @"$BUILD/sources.txt"

# 4. DEX
echo "[4/5] Converting to DEX..."
"$BUILD_TOOLS/d8" \
  --lib "$PLATFORM" \
  --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name "*.class" | tr '\n' ' ')

# 5. Package + sign
echo "[5/5] Packaging and signing..."
cd "$BUILD/dex"
zip -u "$BUILD/apk/base.apk" classes.dex
cd "$PROJECT"

"$BUILD_TOOLS/zipalign" -f 4 "$BUILD/apk/base.apk" "$BUILD/apk/smartbus_aligned.apk"

# Generate keystore if not present (stored in project root, survives build cleans)
if [ ! -f "$PROJECT/smartbus.keystore" ]; then
  keytool -genkeypair -v \
    -keystore "$PROJECT/smartbus.keystore" \
    -alias smartbus \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass smartpass -keypass smartpass \
    -dname "CN=SmartBusWidget,O=NUS,C=SG" \
    2>/dev/null
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$PROJECT/smartbus.keystore" \
  --ks-key-alias smartbus \
  --ks-pass pass:smartpass \
  --key-pass pass:smartpass \
  --out "$PROJECT/smartbus.apk" \
  "$BUILD/apk/smartbus_aligned.apk"

echo ""
echo "✓ Done! APK ready: $PROJECT/smartbus.apk"
echo ""
echo "Install on phone:"
echo "  adb install $PROJECT/smartbus.apk"
