#!/usr/bin/env bash
set -euo pipefail
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Android SDK required}}"
PLATFORM="$SDK/platforms/android-35/android.jar"
if [[ ! -f "$PLATFORM" ]]; then echo "android-35 missing"; exit 1; fi
TOOLS="$(find "$SDK/build-tools" -maxdepth 1 -mindepth 1 -type d | sort -V | tail -1)"
[[ -x "$TOOLS/aapt2" && -x "$TOOLS/apksigner" && -x "$TOOLS/d8" ]]
WORK="$(mktemp -d)"
trap 'rm -rf -- "$WORK"' EXIT
mkdir -p dist-apk "$WORK/classes" "$WORK/dex"
javac -encoding UTF-8 -source 8 -target 8 -classpath "$PLATFORM" -d "$WORK/classes" android/MainActivity.java
jar cf "$WORK/classes.jar" -C "$WORK/classes" .
"$TOOLS/d8" --lib "$PLATFORM" --min-api 26 --output "$WORK/dex" "$WORK/classes.jar"
python3 android/pack-assets.py "$WORK/assets"
node --check "$WORK/assets/app.js"
node --check "$WORK/assets/connected.js"
node tests/app-v2.mjs
node tests/connected-v2.mjs
# Ephemeral preview signing key only. Never ship a private key.
keytool -genkeypair -keystore "$WORK/preview.jks" -storepass android -keypass android -alias preview -dname "CN=Rathik Android Preview" -keyalg RSA -keysize 2048 -validity 3650 -noprompt
for role in driver mechanic; do
  if [[ "$role" == driver ]]; then label=Driver; else label=Mechanic; fi
  out="$WORK/$role"
  mkdir -p "$out/res/drawable"
  cp "$role/icon-512.png" "$out/res/drawable/ic_launcher.png"
  cat > "$out/AndroidManifest.xml" <<EOF
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="in.rathik.preview.$role" android:versionCode="2" android:versionName="0.2.0-preview">
 <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
 <uses-permission android:name="android.permission.INTERNET"/>
 <uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION"/>
 <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
 <queries><intent><action android:name="android.intent.action.TTS_SERVICE"/></intent><intent><action android:name="android.speech.action.RECOGNIZE_SPEECH"/></intent></queries>
 <application android:label="Rathik $label" android:icon="@drawable/ic_launcher" android:allowBackup="false" android:usesCleartextTraffic="false" android:theme="@android:style/Theme.Material.Light.NoActionBar">
   <activity android:name="in.rathik.preview.MainActivity" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>
 </application>
</manifest>
EOF
  "$TOOLS/aapt2" compile --dir "$out/res" -o "$out/compiled.zip"
  "$TOOLS/aapt2" link -o "$out/unsigned.apk" -I "$PLATFORM" --manifest "$out/AndroidManifest.xml" -A "$WORK/assets" "$out/compiled.zip"
  zip -q -j "$out/unsigned.apk" "$WORK/dex/classes.dex"
  "$TOOLS/zipalign" -f 4 "$out/unsigned.apk" "$out/aligned.apk"
  apk="dist-apk/Rathik-$label.apk"
  "$TOOLS/apksigner" sign --ks "$WORK/preview.jks" --ks-key-alias preview --ks-pass pass:android --key-pass pass:android --out "$apk" "$out/aligned.apk"
  "$TOOLS/apksigner" verify --verbose "$apk"
  "$TOOLS/aapt2" dump badging "$apk" | grep -E '^(package:|sdkVersion:|targetSdkVersion:|application-label:|launchable-activity:)'
  unzip -tq "$apk"
done
(cd dist-apk && sha256sum Rathik-Driver.apk Rathik-Mechanic.apk > SHA256SUMS.txt)
