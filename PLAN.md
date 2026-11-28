# Haven — private health app for Galaxy Watch (build plan)

## Goal
A personal Android health app that shows your Galaxy Watch data (activity, heart, sleep,
workouts, vitals) and your own logs, with every byte kept on your phone and encrypted.

## How the watch connects
Galaxy Watch → Samsung Health (on phone) → Health Connect (on-device Android store) → Haven.
Samsung's watch protocol is proprietary and closed, so no third-party app can talk to the
watch directly over Bluetooth without breaking pairing with Samsung Health. Health Connect is
Android's on-device health hub: data never leaves the phone on this path.
Haven targets Android 14+ (One UI 6+), where Health Connect is built into the OS, so the app
needs zero third-party libraries.

## Security model
| Layer | Measure |
|---|---|
| Network | No INTERNET or network permission at all — the OS blocks every connection |
| Storage | App-private SQLite; every record AES-256-GCM encrypted with a random data key |
| Key | Data key wrapped by a non-exportable Android Keystore key (StrongBox when available) that only works after you unlock with fingerprint / face / PIN |
| App lock | Biometric or device PIN on open; auto-locks 60 s after leaving the app; data key and decrypted cache wiped from memory on lock |
| Screen | FLAG_SECURE: no screenshots, screen recording or recents preview |
| Backups | Android cloud backup and device-transfer disabled; your own backups are passphrase-encrypted (PBKDF2-SHA256 600k iterations + AES-256-GCM) |
| Reads only | Haven only reads from Health Connect; it never writes to or deletes your Samsung Health data |
| Wipe | One button deletes the database and destroys the Keystore key |

## Features
- Today: readiness score (HRV, resting HR, sleep, training load, all explained), steps, active energy, sleep, heart, SpO2, water
- Trends: 7 / 30 / 90-day charts for every metric
- Sleep: nightly hypnogram, stage breakdown, sleep score, 14-night history
- Activity: workouts with duration, heart rate, energy, distance
- Log: water, weight, blood pressure, glucose, mood and notes (stored only in Haven)
- Settings: goals, Health Connect permissions, sync, encrypted backup/restore, CSV export, wipe

## Toolchain (constrained environment)
Java 8 source against Android 15 `android.jar`; Ubuntu aapt2/dx/zipalign/apksigner; no Gradle,
no Maven (blocked). Framework APIs only.

## QA loop (repeat until all gates pass)
1. Compile with -Xlint:all, zero errors
2. JVM unit tests for scoring, statistics, backup crypto (round-trip + tamper + wrong passphrase), CSV, date bucketing
3. Security audit of the built APK: no network permissions, allowBackup=false, not debuggable, no networking classes referenced in bytecode, FLAG_SECURE present
4. API audit: every Health Connect call matched against the SDK's own signatures
5. Signature verification (v2+v3), zipalign check, badging check
6. Code review pass; fix, rebuild, rerun all gates

## Known limits
- Runtime UI not testable here (no emulator image available); verified statically and by unit tests
- Samsung-only metrics (Energy Score, ECG, BIA body composition, snore detection) are not shared by Samsung Health with Health Connect, so no third-party app can read them
- Sideloaded APK; Android will warn that it's from an unknown source

Approved: proceeding to build.
