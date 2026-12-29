# Android APK preview

Two installable Android packages: `in.rathik.preview.driver` and `in.rathik.preview.mechanic`. Android 8+ (API 26), target 35. Native Android WebView shell bundles the role-specific app assets, foreground Android location permission, Hindi/English Android TTS and the device speech-recognition activity. Network only for map tiles and explicitly opened map links. All job data is demo-only and isolated between APK installs; use the in-app role launcher to test the complete flow on one device. Real cross-phone dispatch/GPS sync, production signing, Play Store publication, and hardware testing are not yet complete.

Build on GitHub Actions with the preinstalled Android SDK and JDK. Artifacts are signed using an ephemeral preview key, never a production release key. A later preview signed with a different key may require uninstall/reinstall; use a persistent privately held production keystore for update-compatible releases.
