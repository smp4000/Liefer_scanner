# Build Instructions – WareneingangScanner

## Prerequisites
- Android Studio Hedgehog (2023.1.1) or newer  
- JDK 17  
- Android SDK with API 34 installed  
- USB debugging enabled on the Netum Q700

## 1 – Open the project
```
File › Open › select this folder (WareneingangScanner/)
```
Android Studio will download Gradle 8.4 and all dependencies automatically (~5 min on first build).

## 2 – Build a debug APK (for USB install)
```
Build › Build Bundle(s) / APK(s) › Build APK(s)
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

Or from the terminal inside this folder:
```
gradlew assembleDebug
```

## 3 – Build a release APK (signed with debug key)
The release variant already uses the `signingConfig signingConfigs.debug` entry in `app/build.gradle`, so no keystore setup is needed for USB sideloading.
```
gradlew assembleRelease
```
Output: `app/build/outputs/apk/release/app-armeabi-v7a-release.apk`  
         `app/build/outputs/apk/release/app-arm64-v8a-release.apk`

## 4 – Install on device via ADB
```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 5 – PHP backend deployment
Upload all files in `C:\xampp\htdocs\Lieferrung\` to the server root at
`https://lieferung.aral-welle.com/`:
- `api.php`
- `print.php`
- `config.php`

Run DB setup once:
```
GET https://lieferung.aral-welle.com/api.php?action=setup
```

## Netum Q700 Scanner Setup
The scanner sends barcodes as HID keyboard input (default mode) – no extra
configuration needed.  
If using the scanner's broadcast mode, set the output intent action to
`com.netum.scanner.ACTION_SCAN` and extra key `SCAN_BARCODE_VALUE` in the
Netum scanner configuration app.
