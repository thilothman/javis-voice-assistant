#!/bin/bash
# Build Tamil AI (lk.thiloth.thamizhai) -> TamilAI-<ver>.apk
# Toolchain used: JDK 17 (javac) + Android build-tools 34 (aapt2, d8, zipalign, apksigner)
#                 + android.jar from platform 33. No Gradle.
set -e
# Keystore passwords come from the environment: export KS_PASS=... KEY_PASS=...
BT=${BT:-/tmp/sdk/android-14}
AJ=${AJ:-/tmp/sdk/android-33-ext5/android.jar}
VERSION_CODE=${VERSION_CODE:-1}
VERSION_NAME=${VERSION_NAME:-1.0}
OUT=${OUT:-TamilAI-$VERSION_NAME.apk}
cd "$(dirname "$0")"
rm -rf build && mkdir -p build/gen build/dex
"$BT/aapt2" compile --dir app/res -o build/res.zip
"$BT/aapt2" link -o build/base.apk -I "$AJ" --manifest app/AndroidManifest.xml build/res.zip \
    --java build/gen --min-sdk-version 21 --target-sdk-version 33 \
    --version-code "$VERSION_CODE" --version-name "$VERSION_NAME"
javac -encoding UTF-8 -source 8 -target 8 -bootclasspath "$AJ" -d build/obj \
    src/lk/thiloth/thamizhai/*.java
"$BT/d8" --lib "$AJ" --min-api 21 --output build/dex build/obj/lk/thiloth/thamizhai/*.class
python3 - <<'PY'
import zipfile, shutil
shutil.copy('build/base.apk','build/withdex.apk')
z=zipfile.ZipFile('build/withdex.apk','a',zipfile.ZIP_DEFLATED)
z.write('build/dex/classes.dex','classes.dex'); z.close()
PY
"$BT/zipalign" -f -p 4 build/withdex.apk build/aligned.apk
"$BT/apksigner" sign --ks thamizh-ai.jks --ks-key-alias thamizhai \
    --ks-pass env:KS_PASS --key-pass env:KEY_PASS \
    --out "$OUT" build/aligned.apk
"$BT/apksigner" verify "$OUT"
echo "built $OUT"
