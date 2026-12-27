# Midnight Stacks

An offline first Android library app for Chloe's physical books. The local Room database drives the screens. Google Sheets and Drive are optional and require Chloe's authorization. The package ID is `org.midnightstacks.chloe`.

## Build on this Mac

Open this folder in Android Studio with JDK 17 and Android SDK 35, or run:

```sh
export JAVA_HOME='/private/tmp/midnight-toolchain/jdk/jdk-17.0.21.1+2/Contents/Home'
export ANDROID_HOME='/private/tmp/midnight-toolchain/sdk'
export GRADLE_USER_HOME=/private/tmp/midnight-gradle-home
./gradlew assembleDebug assembleDebugAndroidTest testDebugUnitTest lintDebug
```

The temporary toolchain paths above are specific to this development session. Android Studio can install its own JDK and SDK later. Install the resulting [debug APK](app/build/outputs/apk/debug/app-debug.apk) by opening it on the phone, or with `adb install -r app/build/outputs/apk/debug/app-debug.apk` while the Razr is open and USB debugging is enabled. Android may ask you to allow installations from the app that opens the APK. Phone file transfer mode does not itself enable USB debugging. See [Android's command line build guide](https://developer.android.com/build/building-cmdline) and [installing apps from other sources](https://support.google.com/android/answer/17588095).

The debug APK uses this Mac's debug signing key. For everyday use, create a **private release keystore** once, back it up securely, and pass its path and passwords as environment variables. The release signing configuration is in `app/build.gradle.kts`; do not place the key or passwords in this folder or in source control. A release APK can then be built with `./gradlew assembleRelease`. Keep the package ID, signing key, and a steadily increasing `versionCode` for updates. A release APK signed with a different key cannot update the current debug installation in place. Export a ZIP backup before changing install types, because uninstalling the debug app deletes its local database and images. See [Android app signing](https://developer.android.com/studio/publish/app-signing).

## Google setup

The app works without Google. For sync and monthly backups, Chloe should preferably create a dedicated Google Cloud project in her account. Another owner can create it if Chloe is added to its OAuth test audience. No billing account is needed for this app's intended use; remain within Google's free limits and Chloe's Drive storage.

1. In [Google Cloud Console](https://console.cloud.google.com/), create a new project for Midnight Stacks.
2. Enable the **Google Sheets API** and **Google Drive API** in APIs & Services → Library.
3. In Google Auth Platform, set branding to “Midnight Stacks” and configure the audience. If the app is in **Testing** with an External audience, add Chloe's Google address as a test user. Set the Drive file scope `https://www.googleapis.com/auth/drive.file`. Google may require periodic reauthorization for testing mode; see [OAuth consent configuration](https://support.google.com/cloud/answer/15549945).
4. Create an **Android OAuth client** for package `org.midnightstacks.chloe`. For the debug APK from this Mac, use SHA-1 `BB:C4:89:DD:8A:F5:89:E3:F8:52:C4:BA:3C:AC:7F:63:94:54:33:02`. For a signed release APK, add a separate Android client with the **release** signing certificate's SHA-1. Compute that from the private keystore with `keytool -list -v -keystore /path/to/private-keystore.jks -alias YOUR_ALIAS` and keep the keystore private. Do not send a client secret to the app.
5. On the phone, Settings → Connect Google account, choose Chloe's account, and grant file access. Choose **Create private spreadsheet** on the first device. On a replacement device, restore a ZIP backup and reconnect to the existing spreadsheet ID before creating a new sheet. The spreadsheet stays private unless Chloe shares it herself.

The app stores a Google account identifier and spreadsheet ID locally, but does not store access tokens in its database or backups. A different Google account is rejected after the first connection. If Google access expires, reconnect from Settings. Google Sheets cannot guarantee atomic transactions against a person editing cells simultaneously; sync checks the sheet again before writing, preserves field conflicts, and stops on changed headers or missing tabs.

## Sheet editing

The spreadsheet has exactly eleven visible tabs: Dashboard, Inventory, Titles, Locations, Series, Loans, Loan History, Borrowers, Wishlist, Archive and Settings. Each record has a stable ID, type, and a Record JSON cell. Leave IDs, types, Record JSON, headers, Dashboard calculations, and tab placement to the app. Edit the other displayed fields where useful. Do not delete rows to request deletion; archive or trash in the app. Sync merges edits to different fields and shows same-field conflicts in Settings. If an incoming row is malformed or a tab is missing, sync stops without changing the phone library. Text is sent to Sheets using RAW values to avoid interpreting user content as formulas. The app still rejects formula cells it reads.

## Backups and recovery

Settings → **Export full backup** creates a portable ZIP with database records and user cover images. Keep an independent copy outside the phone. The app also makes monthly snapshots in Chloe's Drive when Google is connected and storage/authorization permit. A failed backup remains visible in Settings; old backups are not pruned. **Restore from backup** validates the archive, previews counts, saves a pre-restore recovery ZIP on the device, and pauses Sheets sync. Review the restored library against the live sheet, then reconnect it. CSV and JSON exports are for inspection and portability; use the ZIP for image recovery.

## Verification so far

- Debug compilation, unit tests, and Android lint passed with SDK 35 / JDK 17.
- The debug APK was installed on an open Motorola Razr Ultra 2025, and six isolated instrumentation tests passed. They use an in-memory test database and do not change Chloe's library.
- Empty Home and Library screenshots were captured in [screenshots](screenshots/).
- Live Google authorization, Sheets exchange, Drive snapshot upload, physical barcode reading, and release signing require the remaining account, camera, and signing checks. See [CHECKLIST.md](CHECKLIST.md).

## First use

See [FIRST_USE.md](FIRST_USE.md) for Chloe's day to day steps.
