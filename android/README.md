# Android APK preview

Two installable Android packages: `in.rathik.preview.driver` and `in.rathik.preview.mechanic`. Android 8+ (API 26), target 35. Native Android WebView shell bundles the role-specific app assets, foreground Android location permission, Hindi/English Android TTS and the device speech-recognition activity. Network only for map tiles and explicitly opened map links. All job data is demo-only and isolated between APK installs; use the in-app role launcher to test the complete flow on one device. Real cross-phone dispatch/GPS sync, production signing, Play Store publication, and hardware testing are not yet complete.

Build on GitHub Actions with the preinstalled Android SDK and JDK. Artifacts are signed using an ephemeral preview key, never a production release key. A later preview signed with a different key may require uninstall/reinstall; use a persistent privately held production keystore for update-compatible releases.

## v0.2 connected test

The new paired-test API is an isolated database and public HTTPS endpoint with per-role bearer tokens and one-time invites. Driver and mechanic share consented foreground GPS for a limited freshness period. No automatic provider discovery, actual dispatch, identity verification or payment. A separate fleet-owner approval can be requested. Public health and CORS preflight succeeded; hosted end-to-end tests were blocked by the provider, so actual two-phone verification is pending. Profile and vehicle data stay on device. Preview signing uses a different ephemeral key, so v0.1 may need uninstalling before v0.2 (local data will be erased).
