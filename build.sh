#!/bin/bash
# Builds out/ai-control.apk with Android's own tools: no Gradle, no outside libraries.
# Needs ANDROID_HOME, and for signing SKORPIO_KEYSTORE_FILE + SKORPIO_KEYSTORE_PASSPHRASE.
set -euo pipefail
cd "$(dirname "$0")"; VERSION=1.0; CODE=1
BT=$(ls -d "$ANDROID_HOME"/build-tools/3[5-9]* | grep -v rc | sort -V | tail -1); LIB=$ANDROID_HOME/platforms/android-35/android.jar
rm -rf out; mkdir -p out/gen out/cls
"$BT/aapt2" compile --dir res -o out/res.zip
"$BT/aapt2" link -I "$LIB" --manifest AndroidManifest.xml --java out/gen -o out/u.apk --min-sdk-version 30 --target-sdk-version 35 --version-code $CODE --version-name $VERSION out/res.zip
javac -nowarn -source 11 -target 11 -cp "$LIB" -d out/cls $(find src out/gen -name '*.java')
"$BT/d8" --release --min-api 30 --lib "$LIB" --output out $(find out/cls -name '*.class')
(cd out && zip -qX u.apk classes.dex)
"$BT/zipalign" -f 4 out/u.apk out/a.apk
"$BT/apksigner" sign --ks "$SKORPIO_KEYSTORE_FILE" --ks-key-alias skorpio --ks-pass env:SKORPIO_KEYSTORE_PASSPHRASE --out out/ai-control.apk out/a.apk
"$BT/apksigner" verify --print-certs out/ai-control.apk | grep -i 'sha-256' | head -1
"$BT/aapt2" dump badging out/ai-control.apk | grep -E "^package|permission|label:|targetSdk"; ls -l out/ai-control.apk
