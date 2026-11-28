# Haven

A private health app for Android and Wear OS (Galaxy Watch). Everything stays on your phone:
Haven has **no internet permission**, no account, no cloud and no analytics.

Haven 2 combines three projects into one app:

- **[OpenVitals](https://github.com/Hale-MTU/OpenVitals)**: the dashboard: activity, sleep, heart,
  readiness and recovery, body, nutrition, hydration, cycle, workouts, reports and more, built on
  Android Health Connect.
- **[OpenWatch](https://github.com/Hale-MTU/OpenWatch)**: the devices: a Wear OS watch app that
  records heart rate, steps, sleep, HRV, workouts (and SpO2/skin temperature on Galaxy watches) and
  sends them to the phone over a direct Bluetooth link, plus Garmin watches, Bluetooth heart-rate
  straps and the Xiaomi S400 scale.
- **Haven 1**: screenshot blocking, the phone pedometer, the camera pulse check and the import of
  Haven 1 data.

OpenVitals and OpenWatch are by Manuel Marcatili and licensed under the GNU AGPL v3, as is Haven.
Their original READMEs are kept as `README-OpenVitals.md` and in `docs/`.

## Install

### Phone (Android 8 or newer)
1. Download [`dist/Haven.apk`](https://raw.githubusercontent.com/jacob0786/haven/main/dist/Haven.apk) and open it.
2. Allow installing from your browser or file manager, then **Install** (Play Protect may warn that
   it doesn't know the developer; choose *Install anyway*).
3. Haven 2 installs over Haven 1 and keeps its app lock. In **Settings → Haven privacy and phone
   sensors → Import your Haven 1 data**, move your old manual logs into Health Connect.

### Galaxy Watch (Wear OS 3 or newer)
The watch app is [`dist/Haven-watch.apk`](https://raw.githubusercontent.com/jacob0786/haven/main/dist/Haven-watch.apk).
A watch has no USB port, so it installs over Wi-Fi debugging:
1. On the watch: Settings → About watch → Software → tap *Software version* five times.
2. Settings → Developer options → turn on **ADB debugging** and **Wireless debugging**
   (watch and computer/phone on the same Wi-Fi).
3. From a computer with `adb`: `adb pair <pairing address> <code>`, then
   `adb connect <address>` and `adb install Haven-watch.apk`.
   Or use an on-phone ADB installer app that supports Wireless debugging.
4. On the phone: Haven → Devices → **Add a watch** → Wear OS, and follow the steps.

You can keep Samsung Health installed for its sleep stages, or rely on the Haven watch app alone.

### Updates (over the air, with Haven staying offline)
Install [Obtainium](https://github.com/ImranR98/Obtainium), tap **Add app** and paste
`https://raw.githubusercontent.com/jacob0786/haven/main/dist/Haven.apk`. Obtainium checks the link
and offers each new version. Every release is signed with the same key, so updates install over
the top. Haven itself never goes online.

## Privacy
- No `INTERNET` permission in the phone or the watch app: Android blocks every connection.
- Health data lives in Android Health Connect on your phone; app settings in app-private storage.
- App lock (device unlock) on by default; screenshots allowed by default and blockable in Settings.
- Android cloud backup is off. Exports happen only when you ask, to a place you choose.
- Galaxy watch note: Samsung's on-watch Health Platform may check with Samsung whether an app may
  use the SpO2 and skin-temperature sensors (not in Developer Mode). OpenWatch's documentation
  found no sensor values uploaded. See `docs/PRIVACY-OpenWatch.md`.

## Build
JDK 17, Android SDK (platform 37, build-tools 37.0.0), then:

    ./gradlew :app:assembleRelease :wear:assembleRelease
    scripts/haven-qa.sh app/build/outputs/apk/release/app-release.apk wear/build/outputs/apk/release/wear-release.apk

Release signing reads `OPENVITALS_RELEASE_*` (phone) and `OPENWATCH_RELEASE_*` (watch) environment
variables; the key is never stored in this repository.
