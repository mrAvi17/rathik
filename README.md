# Rathik - native Android pilot and public product preview

Har safar, befikar.

## Android native v0.3

- [Driver Native APK](./downloads/Rathik-Driver-Native-v0.3.apk)
- [Mechanic Native APK](./downloads/Rathik-Mechanic-Native-v0.3.apk)

Both are independently signed Android 8+ packages with native Activity/View/Canvas screens, not WebView wrappers. Separate accounts, persisted sign-in, profiles, nearby service matching within 60 km and consented foreground GPS tracking are implemented for the pilot. Hosted signup/login and local backend tests passed; actual two-phone matching, phone installation and route rendering remain unverified. No operational dispatch network or payments. Use test data only, not for a real breakdown. See [native app source and test instructions](./native-app/README.md) and [APK checksums](./downloads/SHA256SUMS.txt).

## Website and earlier browser demos

The bilingual landing page links to both native APKs directly. The original browser/PWA role and fleet-owner demos remain separate, browser-local previews; they are not the native Android apps. Fuel shortage assistance covers locating fuel stations and towing, not fuel delivery. Map tiles load from OpenStreetMap with consent.

GitHub Pages: deploy from main, root directory. No paid service or website build step.
