#!/usr/bin/env bash
# Haven 2 release gates. Usage: scripts/haven-qa.sh <phone.apk> <watch.apk>
# Exit code = number of failed checks.
PHONE=$1; WATCH=$2
BT=${ANDROID_HOME:-/opt/android-sdk}/build-tools/37.0.0
HAVEN_CERT=39ebf3f66d9a4e40a7175cc10db33f79f4e7d7196784aa9d7048bacd8c92d18d
FAILS=0
pass() { echo "  PASS  $1"; }
fail() { echo "  FAIL  $1"; FAILS=$((FAILS+1)); }
gate() { echo; echo "== $1"; }

for APK in "$PHONE" "$WATCH"; do
  NAME=$([ "$APK" = "$PHONE" ] && echo phone || echo watch)
  gate "$NAME: $(basename "$APK")"
  B=$("$BT/aapt2" dump badging "$APK" 2>/dev/null)
  X=$("$BT/aapt2" dump xmltree --file AndroidManifest.xml "$APK" 2>/dev/null)
  P=$("$BT/aapt2" dump permissions "$APK" 2>/dev/null)

  # Network isolation: the core privacy promise.
  if echo "$P" | grep -qE "android.permission.(INTERNET|ACCESS_NETWORK_STATE|ACCESS_WIFI_STATE|CHANGE_NETWORK_STATE|CHANGE_WIFI_STATE)\b"; then
    echo "$P" | grep -E "INTERNET|NETWORK|WIFI" | sed 's/^/        /'; fail "requests a network permission"
  else pass "no internet or network permission"; fi

  echo "$B" | grep -q "package: name='app.haven.health'" && pass "package app.haven.health" || fail "wrong package"
  echo "$X" | grep -q 'android:allowBackup.*=false' && pass "allowBackup=false" || fail "allowBackup not false"
  echo "$X" | grep -q 'android:debuggable' && fail "debuggable" || pass "not debuggable"
  echo "$B" | grep -qi "application-label:'Haven'" && pass "label Haven" || fail "label is not Haven: $(echo "$B" | grep -o "application-label:'[^']*'")"

  S=$(apksigner verify --print-certs --min-sdk-version 26 "$APK" 2>&1)
  echo "$S" | grep -q "SHA-256 digest: $HAVEN_CERT" && pass "signed with Haven's key (updates over 1.x)" || fail "not signed with Haven's key"
  apksigner verify --min-sdk-version 26 "$APK" >/dev/null 2>&1 && pass "signature verifies" || fail "signature invalid"
  "$BT/zipalign" -c -p 4 "$APK" >/dev/null 2>&1 && pass "zipaligned" || fail "not aligned"
done

gate "phone: versions and upgrade path"
B=$("$BT/aapt2" dump badging "$PHONE" 2>/dev/null)
VC=$(echo "$B" | grep -oE "versionCode='[0-9]+'" | grep -oE "[0-9]+")
[ "${VC:-0}" -gt 3 ] && pass "versionCode $VC > Haven 1.0.2 (3)" || fail "versionCode $VC does not exceed 1.x"
"$BT/aapt2" dump xmltree --file AndroidManifest.xml "$PHONE" 2>/dev/null | grep -q 'minSdkVersion.*=26' && pass "minSdk 26 (runs on Android 8+)" || fail "minSdk changed"
echo "$B" | grep -q "launchable-activity: name='tech.mmarca.openvitals.MainActivity'" && pass "launcher is the dashboard" || fail "launcher missing"
N=$(echo "$B" | grep -c "launchable-activity")
[ "$N" -eq 1 ] && pass "exactly one launcher icon" || fail "$N launcher icons"

gate "phone: permissions required by the APIs Haven uses"
P=$("$BT/aapt2" dump permissions "$PHONE" 2>/dev/null)
for perm in USE_BIOMETRIC ACTIVITY_RECOGNITION CAMERA BLUETOOTH_CONNECT BLUETOOTH_SCAN RECEIVE_BOOT_COMPLETED health.WRITE_STEPS health.WRITE_HEART_RATE health.WRITE_HYDRATION health.WRITE_WEIGHT health.WRITE_BLOOD_PRESSURE health.WRITE_BLOOD_GLUCOSE health.READ_STEPS health.READ_SLEEP health.READ_HEART_RATE; do
  echo "$P" | grep -q "android.permission.$perm'" && pass "$perm" || fail "$perm missing"
done

gate "phone: components"
X=$("$BT/aapt2" dump xmltree --file AndroidManifest.xml "$PHONE" 2>/dev/null)
echo "$X" | grep -q "app.haven.health.ui.PulseCheckActivity" && pass "pulse check screen" || fail "pulse check missing"
echo "$X" | grep -q "app.haven.health.sleep.SleepCompareActivity" && pass "sleep accuracy check screen" || fail "sleep accuracy check missing"
echo "$X" | grep -A8 "app.haven.health.snore.SnoreService" | grep -q "foregroundServiceType" && pass "snore service is a microphone foreground service" || fail "snore service missing or untyped"
echo "$X" | grep -A8 "app.haven.health.snore.SnoreService" | grep -q 'exported(0x01010010)=false' && pass "snore service not exported" || fail "snore service exported"
echo "$X" | grep -A6 "app.haven.health.sync.StepJobService" | grep -q "BIND_JOB_SERVICE" && pass "Haven 1 job stub protected" || fail "job stub unprotected or missing"
echo "$X" | grep -q "tech.mmarca.openwatch.MainActivity" && pass "Devices screen (OpenWatch) merged in" || fail "Devices screen missing"
U=$(echo "$X" | grep -c "android.intent.action.VIEW_PERMISSION_USAGE")
[ "$U" -eq 1 ] && pass "one Health Connect privacy-policy handler" || fail "$U privacy-policy handlers"

gate "phone: publish-ready"
if unzip -p "$PHONE" 'classes*.dex' resources.arsc 2>/dev/null | strings -e S -n 6 | grep -qiE "zulipchat|liberapay\.com|hello@hale|Hale-MTU/Haven|docs\.hale\.ngo"; then fail "upstream support links or email still in the APK"; else pass "no upstream support links or email"; fi
unzip -p "$PHONE" resources.arsc 2>/dev/null | strings -n 6 | grep -q "jacob0786/Haven" && pass "help links point to Haven's repository" || fail "Haven repository link missing"

gate "watch: Wear OS app"
B=$("$BT/aapt2" dump badging "$WATCH" 2>/dev/null)
echo "$B" | grep -q "android.hardware.type.watch" && pass "declares watch hardware" || fail "not a watch app"
echo "$B" | grep -q "launchable-activity: name='app.haven.health.wear.HavenSensorsActivity'" && pass "ECG & body screen in the watch launcher" || fail "watch sensors screen missing"
echo "$B" | grep -q "READ_ADDITIONAL_HEALTH_DATA" && pass "asks for Samsung's additional health data permission" || fail "additional health data permission missing"
echo "$B" | grep -q "android.permission.INTERNET" && fail "watch has INTERNET" || pass "watch has no INTERNET"

echo
echo "QA result: $FAILS failed check(s)"
exit $FAILS
