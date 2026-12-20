#!/bin/sh
# Compila el APK nativo sin Gradle, usando la cadena de herramientas del sistema.
set -e

export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-17-openjdk}"
export PATH="/root/bin:$JAVA_HOME/bin:$PATH"

ANDROID_JAR="${ANDROID_JAR:-/root/android/pf/android-35/android.jar}"
PROJ="$(cd "$(dirname "$0")" && pwd)"
APP="$PROJ/app"
BUILD="$PROJ/build"
KS="$PROJ/keystore.jks"
OUT="$PROJ/Mezclador.apk"

MIN_SDK=24
TARGET_SDK=35
VERSION_CODE=9
VERSION_NAME=1.7.1

echo "==> Limpiando"
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "==> Generando keystore (si no existe)"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -v -keystore "$KS" -alias mezclador \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass android -keypass android \
    -dname "CN=Mezclador, OU=Dev, O=Libra, L=Madrid, ST=Madrid, C=ES" >/dev/null 2>&1
  echo "    keystore creado"
fi

echo "==> aapt2 compile (recursos)"
aapt2 compile --dir "$APP/res" -o "$BUILD/res.zip" >/dev/null

echo "==> aapt2 link"
aapt2 link -o "$BUILD/app.ap_" \
  -I "$ANDROID_JAR" \
  --manifest "$APP/AndroidManifest.xml" \
  "$BUILD/res.zip" \
  --java "$BUILD/gen" \
  --min-sdk-version $MIN_SDK \
  --target-sdk-version $TARGET_SDK \
  --version-code $VERSION_CODE \
  --version-name $VERSION_NAME

echo "==> javac"
javac -source 8 -target 8 -encoding UTF-8 \
  -Xlint:-options \
  -classpath "$ANDROID_JAR" \
  -d "$BUILD/classes" \
  $(find "$APP/java" "$BUILD/gen" -name '*.java')

echo "==> d8 (dex)"
d8 --min-api $MIN_SDK --lib "$ANDROID_JAR" \
  --output "$BUILD/dex" \
  $(find "$BUILD/classes" -name '*.class')

echo "==> Empaquetando"
python3 - "$BUILD/app.ap_" "$BUILD/unsigned.apk" "$BUILD/dex/classes.dex" <<'PY'
import shutil, sys, zipfile
src, dst, dex = sys.argv[1], sys.argv[2], sys.argv[3]
shutil.copyfile(src, dst)
with zipfile.ZipFile(dst, 'a', zipfile.ZIP_DEFLATED) as z:
    z.write(dex, 'classes.dex')
PY

echo "==> zipalign"
zipalign -f -p 4 "$BUILD/unsigned.apk" "$BUILD/aligned.apk"

echo "==> apksigner"
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android \
  --out "$OUT" "$BUILD/aligned.apk"

echo "==> Verificando"
apksigner verify --print-certs "$OUT" | head -5

echo ""
echo "APK listo: $OUT"
ls -lh "$OUT"
