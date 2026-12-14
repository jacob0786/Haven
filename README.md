# Haven

A private health app for Android phones and Galaxy Watch. Everything stays on your phone.
Haven has no internet permission, no account, no cloud and no analytics.

## What it does

**On the phone**
- Dashboard for activity, sleep, heart, recovery, body, nutrition, hydration, cycle and workouts,
  built on Android Health Connect
- Reports, trends, home screen widgets (including a daily and weekly steps widget)
- Workout recording with GPS routes and live heart rate from your watch or a chest strap
- Sleep accuracy check: compares Haven's sleep stages with Samsung Health's, night by night
- Snore detection overnight. Audio is analysed as it comes in and never saved
- Camera pulse check, phone step counting, app lock, optional screenshot blocking

**On the watch** (Wear OS 3 or newer, tested for Galaxy Watch)
- Records heart rate, HRV, steps, floors, sleep and sleep stages, SpO2 and skin temperature,
  stress, and walks or runs it detects
- Sends everything to the phone over a direct Bluetooth link, with no Samsung account involved
- Experimental: 30-second ECG (rate and rhythm) and a body composition probe, through the
  Samsung Health Platform. These need Health Platform Developer Mode on the watch

**Other devices**: Garmin watches, Bluetooth heart rate straps, Bluetooth blood pressure cuffs
and the Xiaomi S400 scale.

Haven shows wellness readings. It is not a medical device.

## Install

### Phone (Android 8 or newer)
1. Download [`dist/Haven.apk`](https://raw.githubusercontent.com/jacob0786/Haven/main/dist/Haven.apk) and open it.
2. Allow installs from your browser or file manager, then tap **Install**. Play Protect may say
   it doesn't recognise the developer. Choose **Install anyway**.
3. Open Haven and allow the Health Connect permissions you want it to use.

### Galaxy Watch
The watch app is [`dist/Haven-watch.apk`](https://raw.githubusercontent.com/jacob0786/Haven/main/dist/Haven-watch.apk).
Watches install apps over Wi-Fi debugging:
1. On the watch: **Settings → About watch → Software**, then tap **Software version** five times.
2. **Settings → Developer options**: turn on **ADB debugging** and **Wireless debugging**. Keep
   the watch and your computer or phone on the same Wi-Fi.
3. With `adb`: `adb pair <address> <code>`, then `adb connect <address>` and
   `adb install Haven-watch.apk`. An on-phone ADB installer app that supports wireless
   debugging works too.
4. On the phone: **Haven → Settings → Watches and devices → Add a watch → Wear OS**.

For ECG and body composition, also turn on Health Platform Developer Mode on the watch:
**Settings → Apps → Health Platform**, tap the title about ten times, then switch on
**Developer mode**. Open **Haven ECG & body** from the watch's app list.

### Updates
Haven stays offline, so updates come through [Obtainium](https://github.com/ImranR98/Obtainium).
Tap **Add app** and paste
`https://raw.githubusercontent.com/jacob0786/Haven/main/dist/Haven.apk`.
Obtainium offers each new version. Every release is signed with the same key, so updates install
over the top and keep your data.

## Privacy

- Neither the phone app nor the watch app has the `INTERNET` permission, so Android blocks every
  connection.
- Health data lives in Health Connect on your phone. App settings stay in app-private storage.
  Android cloud backup is off.
- Data leaves Haven only when you choose: an export you save, Bluetooth to your own watch or
  second phone, or another app you allow in Health Connect.
- On a Galaxy Watch, Samsung's Health Platform may check with Samsung whether Haven is allowed to
  use some sensors. No readings are sent as part of that check.

The full policy is in [PRIVACY.md](PRIVACY.md).

## Build

JDK 17 and the Android SDK (platform 37, build-tools 37.0.0):

    ./gradlew :app:assembleRelease :wear:assembleRelease
    scripts/haven-qa.sh app/build/outputs/apk/release/app-release.apk wear/build/outputs/apk/release/wear-release.apk

Release signing reads the `OPENVITALS_RELEASE_*` (phone) and `OPENWATCH_RELEASE_*` (watch)
environment variables. The signing key is never stored in this repository.

## Licence

Haven is free software under the GNU Affero General Public License v3. See [LICENSE](LICENSE).
It includes modified code from OpenVitals and OpenWatch. Credits are in [NOTICE.md](NOTICE.md).
