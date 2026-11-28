# Haven — private health app for Galaxy Watch

Haven shows your Galaxy Watch and phone health data with everything kept on your phone,
encrypted, and with no internet access at all.

## Requirements
- Android 14 or newer (Galaxy phones on One UI 6 or later)
- A screen lock (fingerprint, face, PIN, pattern or password)
- Samsung Health with your Galaxy Watch paired, for watch data

## Install
1. Download the latest [`dist/Haven.apk`](https://raw.githubusercontent.com/jacob0786/haven/main/dist/Haven.apk) and tap it.
2. When Android asks, allow your file manager or browser to install unknown apps.
   Play Protect may say it doesn't recognise the developer, because this is your own app.
   Choose **Install anyway**.
3. Open Haven and tap **Create my private vault**, then unlock with your fingerprint or PIN.

## Connect your Galaxy Watch
1. Open **Samsung Health** → menu → **Settings** → **Health Connect**, and allow Samsung Health
   to share your data (steps, heart rate, sleep, exercise and so on).
2. In Haven, tap **Allow Haven to read health data** and switch on the data types you want.
3. Haven syncs straight away and again every time you open it. Settings → **Sync now** forces a sync.

Samsung Health syncs your watch to the phone, then shares that data with Health Connect.
If something looks missing, open Samsung Health first so it pulls the latest from your watch.

## Phone sensors (optional, in Settings → Phone sensors and the Log tab)
- **Phone step counting**: background pedometer, every 15 minutes, even when Haven is closed.
- **Camera pulse check**: fingertip over the rear camera and flash for 20 seconds.
- **Heart-rate sensor**: used automatically on phones that have one.

## Security model
| Layer | Protection |
|---|---|
| Network | No INTERNET permission, so Android blocks every connection |
| Storage | Each record AES-256-GCM encrypted and bound to its row |
| Key | Data key wrapped by an Android Keystore key (StrongBox when available) that works only after biometric/PIN unlock and only while the phone is unlocked |
| App lock | Locks 60 s after you leave; the key and decrypted data are wiped from memory |
| Screen | Screenshots, screen recording and recents previews are blocked |
| Backup | Android cloud/device-transfer backup disabled; your own backups use PBKDF2-SHA256 (600k) + AES-256-GCM |
| Health Connect | Read-only: Haven never writes to or deletes your Samsung Health data |

If you remove or change your phone's screen lock, Android destroys Haven's key on purpose.
Keep an encrypted backup (Settings → Create encrypted backup) so you can restore.

## Limits
- Samsung-only features (Energy Score, ECG, BIA body composition, snore detection) are not shared
  by Samsung Health with Health Connect, so no third-party app can show them.
- The camera pulse check is a wellness spot check, not a medical device.
- Readiness and sleep scores are Haven's own transparent formulas (see `logic/Scores.java`),
  not Samsung's.

## Building from source
No Gradle needed. Requirements: JDK 17+, Ubuntu packages `android-sdk-build-tools apksigner zipalign`,
and `android.jar` for API 34 and 35 in `$HAVEN_SDK`.

    ./tools/build.sh   # produces build/Haven.apk
    ./tools/qa.sh      # 34 QA checks: unit tests, API-level, network isolation, hardening, signing

## Updates (over the air, with Haven staying offline)
Haven has no internet permission, so it never checks for updates itself. Use
[Obtainium](https://github.com/ImranR98/Obtainium), a free open-source updater:
1. Install Obtainium (from its GitHub releases or F-Droid).
2. Tap **Add app** and paste this direct link:
   `https://raw.githubusercontent.com/jacob0786/haven/main/dist/Haven.apk`
   Obtainium recognises it as a direct APK link. Tap **Add**.
3. Obtainium checks the link periodically and offers an update whenever a newer Haven is
   published there; tap **Update** to install it.

Updates install over the existing app because every release is signed with the same key.
The signing key is never stored in this repository.
