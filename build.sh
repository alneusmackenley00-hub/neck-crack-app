#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
cd "$ROOT"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
if [ ! -d "$SDK" ] && [ -d /opt/android-sdk ]; then SDK=/opt/android-sdk; fi

BT=""
for d in "$SDK"/build-tools/*; do
  [ -x "$d/aapt2" ] && BT="$d"
done
[ -n "$BT" ] || { echo "no build-tools found in $SDK"; exit 1; }

PLATFORM=""
for p in "$SDK"/platforms/android-*/android.jar; do
  [ -f "$p" ] && PLATFORM="$p"
done
[ -n "$PLATFORM" ] || { echo "no android.jar found in $SDK/platforms"; exit 1; }

echo "build-tools: $BT"
echo "platform:    $PLATFORM"

OUT="$ROOT/build"
rm -rf "$OUT"
mkdir -p "$OUT/gen" "$OUT/classes" "$OUT/dex" "$ROOT/assets"

"$BT/aapt2" compile --dir res -o "$OUT/res.zip"

"$BT/aapt2" link \
  -o "$OUT/base.apk" \
  -I "$PLATFORM" \
  --manifest AndroidManifest.xml \
  --min-sdk-version 26 \
  --target-sdk-version 28 \
  --version-code 4 \
  --version-name 1.3 \
  -A assets \
  --java "$OUT/gen" \
  "$OUT/res.zip"

find src "$OUT/gen" -name '*.java' > "$OUT/sources.txt"
javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options \
  -classpath "$PLATFORM" -d "$OUT/classes" @"$OUT/sources.txt"

find "$OUT/classes" -name '*.class' > "$OUT/classes.txt"
"$BT/d8" --lib "$PLATFORM" --min-api 26 --output "$OUT/dex" @"$OUT/classes.txt"

cp "$OUT/base.apk" "$OUT/unaligned.apk"
(cd "$OUT/dex" && zip -q -X "$OUT/unaligned.apk" classes*.dex)

"$BT/zipalign" -f -p 4 "$OUT/unaligned.apk" "$OUT/aligned.apk"

if [ ! -f keystore/neck.p12 ]; then
  echo "keystore/neck.p12 missing"
  exit 1
fi

java -jar "$BT/lib/apksigner.jar" sign \
  --ks keystore/neck.p12 \
  --ks-type PKCS12 \
  --ks-key-alias neck \
  --ks-pass pass:neckcrack \
  --key-pass pass:neckcrack \
  --out "$OUT/neck-crack.apk" \
  "$OUT/aligned.apk"

java -jar "$BT/lib/apksigner.jar" verify --print-certs "$OUT/neck-crack.apk"
ls -la "$OUT/neck-crack.apk"
