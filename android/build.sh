#!/bin/bash
export JAVA_HOME=$HOME/jdk-17.0.21.1+2
export PATH=$JAVA_HOME/bin:$PATH
set -e
: "${RAWNQ_STOREPASS:?Error: set RAWNQ_STOREPASS to the Android signing keystore password before building}"
export RAWNQ_STOREPASS
SDK="$HOME/sdk"
BT="$SDK/android-14"
PLAT="$SDK/android-35"
OUT="$HOME/anime/out"
KEY="$HOME/anime/keys/rawnaq.keystore"
cd "$HOME/anime/android"

rm -rf build && mkdir -p build/flat build/gen build/classes build/dex
"$BT/aapt2" compile --dir res -o build/flat/
"$BT/aapt2" link -o build/base.apk -I "$PLAT/android.jar" --manifest AndroidManifest.xml $(find build/flat -name "*.flat") --java build/gen -A assets --min-sdk-version 24 --target-sdk-version 34 --version-code 7 --version-name 1.5.1

javac -encoding UTF-8 -source 1.8 -target 1.8 -nowarn -Xlint:-options -bootclasspath "$PLAT/android.jar" -d build/classes $(find src build/gen -name '*.java')

find build/classes -name '*.class' > build/classes.txt
"$BT/d8" --lib "$PLAT/android.jar" --min-api 24 --release --output build/dex @build/classes.txt

cd build
cp base.apk app.apk
cd dex && zip -q ../app.apk classes.dex && cd ..
"$BT/zipalign" -f -p 4 app.apk app-aligned.apk

if [ ! -f "$KEY" ]; then
  mkdir -p "$(dirname "$KEY")"
  keytool -genkeypair -keystore "$KEY" -alias rawnaq -keyalg RSA -keysize 2048 -validity 12000 -storepass:env RAWNQ_STOREPASS -keypass:env RAWNQ_STOREPASS -dname "CN=Rawnaq Anime, O=Seemoova, C=EG" >/dev/null 2>&1
fi

"$BT/apksigner" sign --ks "$KEY" --ks-pass env:RAWNQ_STOREPASS --key-pass env:RAWNQ_STOREPASS --v1-signing-enabled true --v2-signing-enabled true --out "$OUT/RawnaqAnime-v1.5.1.apk" app-aligned.apk

"$BT/apksigner" verify --print-certs "$OUT/RawnaqAnime-v1.5.1.apk" | head -4
"$BT/aapt2" dump badging "$OUT/RawnaqAnime-v1.5.1.apk" | head -6
ls -lh "$OUT/RawnaqAnime-v1.5.1.apk"
