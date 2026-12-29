# Build Instructions — MR Connect

## Prerequisites
- Android Studio (latest stable supporting AGP 9.1.1 and Kotlin 2.4.21)
- JDK 17+ (configured via Android Studio)
- Android SDK 37 (`minSdk = 24`, `targetSdk = 37`)
- Provisioned Firebase project with `app/google-services.json` and `app/src/main/res/values/firebase_applet_config.xml`

## Debug Build
```bash
./gradlew :app:assembleDebug
```
Output APK: `app/build/outputs/apk/debug/app-debug.apk`

## Release Build
Set signing credentials securely via environment variables (never commit keystores or passwords):
- `KEYSTORE_PATH`
- `STORE_PASSWORD`
- `KEY_PASSWORD`

Then run:
```bash
./gradlew :app:assembleRelease
```

## Unit & Security Rules Tests
```bash
./gradlew :app:testDebugUnitTest
FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
```

## Device Pairing Instructions
1. Install MR Connect on both personally owned Android devices.
2. Sign in on both devices using the **same Google account** via the official Google Sign-In sheet.
3. On Device A (**Give Access**), tap **Generate 6-Digit Code** and start **Screen Sharing** (approve Android's MediaProjection dialog).
4. On Device B (**Take Access**), enter the 6-digit code to send a consent request; approve it on Device A.
5. On the same Wi-Fi network, enter Device A's LAN endpoint (`ip:port`) and ephemeral session token in **Direct LAN Stream Link** to view the live encrypted-handshake screen feed.
