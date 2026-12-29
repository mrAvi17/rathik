#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
export JAVA_HOME="${JAVA_HOME:-$PWD/toolchain/jdk}"
export PATH="$JAVA_HOME/bin:$PATH"
PLATFORM="${ANDROID_PLATFORM_JAR:-$PWD/toolchain/platform/android-35/android.jar}"
TOOLS="${ANDROID_BUILD_TOOLS:-$PWD/toolchain/tools/android-15}"
KEY_DIR="${RATHIK_SIGNING_KEY_DIR:-$PWD/private}"
mkdir -p "$KEY_DIR" out
chmod 700 "$KEY_DIR"
if [[ ! -f "$KEY_DIR/rathik-native.p12" ]]; then
  [[ ! -e "$KEY_DIR/signing.pass" ]] || { echo 'Existing signing pass without key; stop'; exit 1; }
  umask 077
  openssl rand -hex 32 > "$KEY_DIR/signing.pass"
  keytool -genkeypair -keystore "$KEY_DIR/rathik-native.p12" -storetype PKCS12 -storepass:file "$KEY_DIR/signing.pass" -keypass:file "$KEY_DIR/signing.pass" -alias rathik-native -dname "CN=Rathik Native Pilot" -keyalg RSA -keysize 2048 -validity 3650 -noprompt
fi
[[ -r "$KEY_DIR/signing.pass" && -r "$KEY_DIR/rathik-native.p12" ]]
chmod 600 "$KEY_DIR/signing.pass" "$KEY_DIR/rathik-native.p12"
work="$(mktemp -d "$PWD/out/build.XXXXXX")"
mkdir -p "$work/classes" "$work/dex" "$work/proof"
javac -encoding UTF-8 -d "$work/proof" src/in/rathik/nativeapp/AuthProof.java tests/ProofTest.java
java -cp "$work/proof" in.rathik.nativeapp.ProofTest
javac -encoding UTF-8 -source 8 -target 8 -classpath "$PLATFORM" -d "$work/classes" src/in/rathik/nativeapp/*.java
jar cf "$work/classes.jar" -C "$work/classes" .
"$TOOLS/d8" --lib "$PLATFORM" --min-api 26 --output "$work/dex" "$work/classes.jar"
for role in driver mechanic; do
  if [[ $role == driver ]]; then label=Driver; else label=Mechanic; fi
  mkdir -p "$work/$role"
  cat > "$work/$role/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="in.rathik.nativeapp.$role" android:versionCode="3" android:versionName="0.3.0-native-pilot">
 <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
 <uses-permission android:name="android.permission.INTERNET"/>
 <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>
 <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
 <uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
 <uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION"/>
 <uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
 <uses-feature android:name="android.hardware.location.gps" android:required="false"/>
 <application android:label="Rathik $label Native" android:icon="@drawable/ic_launcher" android:allowBackup="false" android:fullBackupContent="false" android:usesCleartextTraffic="false" android:theme="@android:style/Theme.Material.Light.NoActionBar">
   <activity android:name="in.rathik.nativeapp.NativeActivity" android:exported="true" android:windowSoftInputMode="adjustResize"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>
   <service android:name="in.rathik.nativeapp.TrackingService" android:exported="false" android:foregroundServiceType="location"/>
 </application>
</manifest>
XML
  "$TOOLS/aapt2" compile --dir "res/$role" -o "$work/$role/compiled.zip"
  "$TOOLS/aapt2" link -o "$work/$role/unsigned.apk" -I "$PLATFORM" --manifest "$work/$role/AndroidManifest.xml" "$work/$role/compiled.zip"
  zip -q -j "$work/$role/unsigned.apk" "$work/dex/classes.dex"
  "$TOOLS/zipalign" -f 4 "$work/$role/unsigned.apk" "$work/$role/aligned.apk"
  apk="out/Rathik-$label-Native-v0.3.apk"
  "$TOOLS/apksigner" sign --ks "$KEY_DIR/rathik-native.p12" --ks-key-alias rathik-native --ks-pass "file:$KEY_DIR/signing.pass" --out "$apk" "$work/$role/aligned.apk"
  "$TOOLS/apksigner" verify --verbose --print-certs "$apk" | grep -E 'Verifies|Verified using v|Signer #1 certificate SHA-256 digest'
  "$TOOLS/aapt2" dump badging "$apk" | grep -E '^(package:|sdkVersion:|targetSdkVersion:|application-label:|launchable-activity:)'
  unzip -tq "$apk"
  if unzip -Z1 "$apk" | grep -Eq '(assets/.*\.(html|js|css)$|index\.html)'; then echo "Unexpected web assets"; exit 1; fi
  dex="$work/dex/classes.dex"
  "$TOOLS/dexdump" "$dex" | grep -F "Class descriptor" > "$work/$role/classes.txt"
  grep -F 'L in.rathik.nativeapp' "$work/$role/classes.txt" >/dev/null 2>&1 || true
  grep -F 'NativeActivity;' "$work/$role/classes.txt" >/dev/null
  grep -F 'TrackingService;' "$work/$role/classes.txt" >/dev/null
  grep -F 'NativeMap;' "$work/$role/classes.txt" >/dev/null
done
(cd out && sha256sum Rathik-Driver-Native-v0.3.apk Rathik-Mechanic-Native-v0.3.apk > SHA256SUMS.txt)
echo 'Two independently installable native APKs built and verified.'
