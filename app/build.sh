#!/bin/bash
# 不用 Gradle：aapt2 -> javac -> d8 -> zipalign -> apksigner，产物 dist/StarCluster.apk
set -euo pipefail
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"; BT="$SDK/build-tools/34.0.0"; ANDROID="$SDK/platforms/android-33/android.jar"
OUT=dist/StarCluster.apk; mkdir -p build dist; TMP="$(mktemp -d "$PWD/build/run.XXXXXXXX")"; trap 'rm -rf "$TMP"' EXIT; mkdir -p "$TMP"/{classes,dex}
"$BT/aapt2" compile --dir res -o "$TMP/res.zip"
"$BT/aapt2" link -I "$ANDROID" --manifest AndroidManifest.xml -A assets --java "$TMP" -o "$TMP/base.apk" "$TMP/res.zip"
javac --release 8 -Xlint:-options -encoding UTF-8 -cp "$ANDROID" -d "$TMP/classes" src/com/sgmwstarlight/starcluster/*.java "$TMP/com/sgmwstarlight/starcluster/R.java"
(cd "$TMP/classes" && jar cf "$TMP/app.jar" .)
"$BT/d8" --lib "$ANDROID" --min-api 27 --output "$TMP/dex" "$TMP/app.jar"
(cd "$TMP/dex" && zip -q "$TMP/base.apk" classes.dex)
"$BT/zipalign" -f 4 "$TMP/base.apk" "$TMP/aligned.apk"
KEYDIR="$HOME/.android/StarCluster"
(umask 077; mkdir -p "$KEYDIR"; if [[ ! -e "$KEYDIR/release.p12" ]]; then openssl rand -hex 26 > "$KEYDIR/pass"; keytool -genkeypair -keystore "$KEYDIR/release.p12" -storetype PKCS12 -storepass:file "$KEYDIR/pass" -alias starcluster -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=StarCluster"; fi)
"$BT/apksigner" sign --ks "$KEYDIR/release.p12" --ks-pass "file:$KEYDIR/pass" --v4-signing-enabled false --out "$TMP/signed.apk" "$TMP/aligned.apk"
"$BT/apksigner" verify "$TMP/signed.apk"; mv "$TMP/signed.apk" "$OUT"; ls -l "$OUT"
