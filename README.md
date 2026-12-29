# Rathik — public product preview
Har safar, befikar.

Static, mobile-first bilingual website plus separate installable PWA driver, mechanic and fleet-owner demos. Truck priority while supporting other vehicles. No real mechanic dispatch, payments, background GPS or cross-phone syncing; roles share browser-local demo data on the same origin. A connected beta is in private testing separately.

Fuel shortage offers petrol pump discovery and towing demo, not fuel delivery. GPS is optional and stays on the device in this local demo. Map tiles load from OpenStreetMap when displayed.

GitHub Pages: deploy from the main branch, root directory. No build step or paid service. All assets and app manifest paths are relative to the Pages repository path.

## Android APK downloads

Signed preview APKs: [Driver](https://github.com/mrAvi17/rathik/releases/download/v0.2.0-android-preview/Rathik-Driver.apk) and [Mechanic](https://github.com/mrAvi17/rathik/releases/download/v0.2.0-android-preview/Rathik-Mechanic.apk). Both support Android 8+. This is a local WebView-based product preview, not an operational dispatch network. The APKs have separate local storage; use the built-in role selector to test the workflow. Device hardware testing and production signing remain pending.

## v0.2 paired connected test\n\nThe apps include role-specific profiles, garage, history, service preferences and earnings preview. Open Live to create a test job or pair via the one-time code. GPS sharing is explicit, foreground only and time-limited. The API is isolated and bearer authenticated. Public health and CORS were verified, but hosted end-to-end and actual phone tests are pending. No real dispatch, provider network or payments.\n