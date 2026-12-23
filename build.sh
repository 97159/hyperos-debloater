#!/bin/bash
set -e
cd "$(dirname "$0")"
export JAVA_HOME=$PWD/jdk PATH=$PWD/jdk/bin:$PATH
BT=sdk/build-tools/34.0.0
export LD_LIBRARY_PATH=$PWD/$BT/lib64
AJAR=sdk/platforms/android-34/android.jar
rm -rf build && mkdir -p build/classes build/dex
# compile resources/manifest
$BT/aapt2 compile --dir res -o build/res.zip 2>/dev/null || true
if [ -f build/res.zip ]; then
  $BT/aapt2 link -o build/base.apk -I $AJAR --manifest AndroidManifest.xml build/res.zip
else
  $BT/aapt2 link -o build/base.apk -I $AJAR --manifest AndroidManifest.xml
fi
javac -encoding UTF-8 -source 17 -target 17 -cp $AJAR -d build/classes src/com/boss/hyperosdebloater/MainActivity.java
java -cp $BT/lib/d8.jar com.android.tools.r8.D8 --lib $AJAR --min-api 26 --output build/dex build/classes/com/boss/hyperosdebloater/*.class
python3 -c "
import zipfile
z=zipfile.ZipFile('build/base.apk','a')
z.write('build/dex/classes.dex','classes.dex')
z.close()"
$BT/zipalign -f 4 build/base.apk build/aligned.apk
if [ ! -f debug.keystore ]; then
  keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias androiddebugkey -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Android Debug,O=Android,C=US" >/dev/null 2>&1
fi
java -jar $BT/lib/apksigner.jar sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --out build/hyperos-debloater.apk build/aligned.apk
java -jar $BT/lib/apksigner.jar verify --verbose build/hyperos-debloater.apk | head -5
$BT/aapt dump badging build/hyperos-debloater.apk | head -5
mkdir -p ~/workspace/your_files
cp build/hyperos-debloater.apk ~/workspace/your_files/hyperos-debloater.apk
ls -la ~/workspace/your_files/hyperos-debloater.apk
