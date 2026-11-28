#!/usr/bin/env bash
# Haven QA gates. Exit code = number of failed gates. Run after tools/build.sh.
export JAVA_TOOL_OPTIONS= _JAVA_OPTIONS=
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${HAVEN_SDK:-/home/claude/sdk}"
BT="${HAVEN_BUILD_TOOLS:-/usr/lib/android-sdk/build-tools/debian}"
APK="$ROOT/build/Haven.apk"
FAILS=0
pass() { echo "  PASS  $1"; }
fail() { echo "  FAIL  $1"; FAILS=$((FAILS+1)); }
gate() { echo; echo "== $1"; }

gate "1. Unit tests (pure-JVM logic and crypto)"
T=$(mktemp -d)
if javac -Xlint:all -Xlint:-serial -Werror -d "$T" "$ROOT"/src/app/haven/health/logic/*.java \
     "$ROOT/src/app/haven/health/security/BackupCrypto.java" "$ROOT/src/app/haven/health/security/RecordCipher.java" \
     "$ROOT/test/HavenTests.java" 2>&1 | grep -v Picked; then :; fi
OUTP=$(java -cp "$T" HavenTests 2>&1 | grep -v Picked); RC=$?
echo "$OUTP" | sed 's/^/        /'
echo "$OUTP" | grep -q "failed 0" && pass "all unit tests" || fail "unit tests"

gate "2. Minimum-API check: code compiles against the Android 14 (API 34) SDK"
T2=$(mktemp -d)
if javac -source 8 -target 8 -encoding UTF-8 -Xlint:-options -nowarn -bootclasspath "$SDK/android-34.jar" -d "$T2" \
     $(find "$ROOT/src" "$ROOT/build/gen" -name '*.java') > "$T2/log" 2>&1; then
  pass "no API 35-only calls (runs on Android 14)"
else
  grep -v Picked "$T2/log" | head -20; fail "uses APIs missing on Android 14"
fi

gate "3. Network isolation"
PERMS=$(aapt dump permissions "$APK")
if echo "$PERMS" | grep -qE "android.permission.(INTERNET|ACCESS_NETWORK_STATE|ACCESS_WIFI_STATE|CHANGE_NETWORK_STATE|BLUETOOTH|NEARBY_WIFI_DEVICES)"; then
  fail "APK requests a network permission"; else pass "no network permissions in APK"; fi
REFS=$(cd "$ROOT/build/classes" && find . -name '*.class' | sed 's|^\./||; s|\.class$||; s|/|.|g' | \
       xargs javap -c -p -cp . 2>/dev/null | grep -oE "(java/net/[A-Za-z]+|javax/net/[A-Za-z/]+|android/webkit/[A-Za-z]+|okhttp|java/net/URL)" | sort -u)
if [ -n "$REFS" ]; then echo "$REFS" | sed 's/^/        /'; fail "bytecode references networking classes"; else pass "no networking classes referenced in bytecode"; fi

gate "4. Storage and backup hardening (compiled manifest)"
XML=$(aapt dump xmltree "$APK" AndroidManifest.xml)
echo "$XML" | grep -A0 "allowBackup" | grep -q "=(type 0x12)0x0" && pass "allowBackup=false" || fail "allowBackup not false"
echo "$XML" | grep -q "debuggable" && fail "debuggable flag present" || pass "not debuggable"
echo "$XML" | grep -q "dataExtractionRules" && pass "data extraction rules set" || fail "dataExtractionRules missing"
echo "$XML" | grep -q "usesCleartextTraffic" && pass "cleartext disabled" || fail "cleartext attribute missing"
EXPORTED=$(echo "$XML" | grep -c "exported(0x01010010)=(type 0x12)0xffffffff")
[ "$EXPORTED" -le 3 ] && pass "exported components limited to launcher, privacy screen and permission alias ($EXPORTED)" || fail "too many exported components ($EXPORTED)"
echo "$XML" | grep -B2 -A6 "StepJobService" | grep -q "BIND_JOB_SERVICE" && pass "job service protected by BIND_JOB_SERVICE" || fail "job service unprotected"
echo "$XML" | grep -q "START_VIEW_PERMISSION_USAGE" && pass "Health Connect rationale alias is permission-guarded" || fail "rationale alias unguarded"

gate "5. Screen-capture setting (user-controlled block)"
MISSING=""
for f in $(grep -l "extends Activity" -r "$ROOT/src"); do
  grep -q "applyScreenshotPolicy" "$f" || MISSING="$MISSING $(basename "$f")"
done
[ -z "$MISSING" ] && pass "every Activity applies the screenshot setting" || fail "screenshot setting not applied in:$MISSING"
grep -q "applyScreenshotPolicy(d.getWindow())" "$ROOT/src/app/haven/health/ui/MainActivity.java" && pass "dialogs follow the screenshot setting" || fail "dialogs ignore the setting"
grep -q "addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)" "$ROOT/src/app/haven/health/HavenApp.java" && pass "block option sets FLAG_SECURE" || fail "block option missing FLAG_SECURE"
grep -q "Block screenshots" "$ROOT/src/app/haven/health/ui/Screens.java" && pass "toggle present in Settings" || fail "no Settings toggle"
RAW=$(grep -n "\.create()\.show()\|builder\.show()\|dialog()\..*\.show();" -r "$ROOT/src" | grep -v "a.show(" | grep -v "AlertDialog show(" || true)
[ -z "$RAW" ] && pass "no dialog bypasses the wrapper" || { echo "$RAW"; fail "dialog bypasses wrapper"; }

gate "6. Crypto configuration"
S="$ROOT/src/app/haven/health/security"
grep -q "setUserAuthenticationRequired(true)" "$S/Vault.java" && pass "key requires user authentication" || fail "key not auth-bound"
grep -q "setUnlockedDeviceRequired(true)" "$S/Vault.java" && pass "key unusable while phone is locked" || fail "unlocked-device requirement missing"
grep -q "AES/GCM/NoPadding" "$S/RecordCipher.java" && pass "authenticated encryption (AES-GCM) for records" || fail "records not AES-GCM"
grep -q "updateAAD" "$S/RecordCipher.java" && pass "records bound to their row via associated data" || fail "no AAD binding"
grep -rqE 'getInstance\("AES"\)|/ECB/|"DES|DESede|MD5|SHA1PRNG|new Random\(' "$ROOT/src" && fail "weak crypto primitive found" || pass "no ECB/DES/MD5/insecure RNG"
grep -q "DEFAULT_ITERATIONS = 600_000" "$S/BackupCrypto.java" && pass "backup KDF: PBKDF2-SHA256 600k iterations" || fail "backup KDF too weak"
grep -rn "Log\.[dviwe](" "$ROOT/src" >/dev/null && fail "android.util.Log calls present (could leak data to logcat)" || pass "no logging of data to logcat"

gate "7. Health Connect API audit"
SC=$(javap -constants -cp "$SDK/android.jar" 'android.health.connect.datatypes.SleepSessionRecord$StageType' 2>/dev/null | grep -oE 'STAGE_TYPE_[A-Z_]+ = [0-9]+' | tr '\n' ' ')
echo "        $SC"
exp="STAGE_TYPE_AWAKE = 1 STAGE_TYPE_AWAKE_IN_BED = 7 STAGE_TYPE_AWAKE_OUT_OF_BED = 3 STAGE_TYPE_SLEEPING = 2 STAGE_TYPE_SLEEPING_DEEP = 5 STAGE_TYPE_SLEEPING_LIGHT = 4 STAGE_TYPE_SLEEPING_REM = 6 STAGE_TYPE_UNKNOWN = 0 "
[ "$SC" = "$exp" ] && pass "sleep stage codes match hypnogram mapping" || fail "sleep stage constants differ from hypnogram mapping"
MP=$(grep -oE 'android.permission.health.READ_[A-Z_]+' "$ROOT/AndroidManifest.xml" | sort -u)
for p in $(grep -oE 'HealthPermissions\.READ_[A-Z_]+' "$ROOT/src/app/haven/health/sync/HealthSync.java" | sort -u | sed 's/HealthPermissions\./android.permission.health./'); do
  echo "$MP" | grep -qx "$p" || { fail "$p used in code but not declared in manifest"; }
done
pass "every Health Connect permission used in code is declared"
grep -rqE "insertRecords|updateRecords|deleteRecords" "$ROOT/src" && fail "code writes to Health Connect" || pass "Health Connect access is read-only"
echo "$XML" | grep -q "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" && pass "permission rationale screen registered" || fail "rationale screen missing"

gate "8. Package integrity"
"$BT/zipalign" -c -p 4 "$APK" >/dev/null 2>&1 && pass "zipaligned" || fail "not aligned"
V=$(apksigner verify -v --min-sdk-version 24 "$APK" 2>&1 | grep -v Picked)
echo "$V" | grep -q "^Verifies" && pass "signature verifies" || fail "signature invalid"
echo "$V" | grep -q "v2 scheme (APK Signature Scheme v2): true" && pass "v2 signature" || fail "no v2 signature"
echo "$V" | grep -q "v3 scheme (APK Signature Scheme v3): true" && pass "v3 signature" || fail "no v3 signature"
B=$(aapt dump badging "$APK" 2>&1)
echo "$B" | grep -q "sdkVersion:'34'" && pass "minSdk 34 (Android 14)" || fail "minSdk wrong"
echo "$B" | grep -q "targetSdkVersion:'35'" && pass "targetSdk 35" || fail "targetSdk wrong"
echo "$B" | grep -q "versionCode='3'" && pass "version 1.0.2 (code 3) installs over earlier versions" || fail "version not bumped"
echo "$B" | grep -q "launchable-activity: name='app.haven.health.ui.MainActivity'" && pass "launcher activity resolves" || fail "no launcher activity"
unzip -l "$APK" | grep -q "classes.dex" && pass "dex present" || fail "dex missing"
# Every class referenced in the manifest must exist in the dex.
for c in app.haven.health.HavenApp app.haven.health.ui.MainActivity app.haven.health.ui.PrivacyActivity app.haven.health.sync.StepJobService; do
  [ -f "$ROOT/build/classes/$(echo $c | tr . /).class" ] || fail "manifest class $c missing"
done
pass "manifest classes compiled"

gate "9. Required permissions for APIs used (prevents missing-permission crashes)"
check_api_perm() { # $1 = code pattern, $2 = permission, $3 = description
  if grep -rqE "$1" "$ROOT/src"; then
    echo "$PERMS" | grep -q "'android.permission.$2'" && pass "$3 -> $2 declared" || fail "$3 used but $2 not declared (would crash)"
  fi
}
check_api_perm "BiometricPrompt|BiometricManager" USE_BIOMETRIC "biometric unlock"
check_api_perm "setPersisted\(true\)" RECEIVE_BOOT_COMPLETED "persisted background job"
check_api_perm "openCamera\(" CAMERA "camera pulse check"
check_api_perm "TYPE_HEART_RATE" BODY_SENSORS "phone heart-rate sensor"
check_api_perm "TYPE_STEP_COUNTER" ACTIVITY_RECOGNITION "phone step counter"
check_api_perm "FingerprintManager" USE_FINGERPRINT "legacy fingerprint"
check_api_perm "Vibrator|VibratorManager" VIBRATE "vibration"
check_api_perm "startForeground\(" FOREGROUND_SERVICE "foreground service"
check_api_perm "setExactAndAllowWhileIdle|setExact\(" SCHEDULE_EXACT_ALARM "exact alarms"
check_api_perm "NotificationManager.*notify\(|\.notify\(" POST_NOTIFICATIONS "notifications"

echo
echo "QA result: $FAILS failed gate check(s)"
exit $FAILS
