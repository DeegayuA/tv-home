#!/usr/bin/env bash
# Runs on GitHub's virtual TV: starts the home screen, presses the buttons of the remote and takes pictures.
# Ends with an error when the home screen crashes, hangs or does not do what a button promises.
set -u
here=$(cd "$(dirname "$0")" && pwd)
app=com.gathin.tvhome
out=$PWD/shots; mkdir -p "$out"
bad=0
fail() { echo "::error::$1"; bad=1; }
shot() { adb exec-out screencap -p > "$out/$1.png"; echo "picture $1"; }
key() { for k in "$@"; do adb shell input keyevent "$k"; sleep 0.7; done; }
front() { adb shell dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity' | tr -d '\r'; }
expect() { # package, what it proves: waits up to six seconds
  t=$(date +%s%3N)
  for _ in $(seq 1 30); do front | grep -q "$1" && { echo "ok: $2 ($(($(date +%s%3N) - t)) ms)"; return; }; sleep 0.2; done
  fail "$2, but in front is: $(front)"
}
# A press on the real button: "input keyevent" goes past the helper that takes the Home button, the kernel does not.
home_button() {
  for v in 1 0; do adb shell "sendevent $pad 1 $home $v; sendevent $pad 0 0 0"; done
}

go_home() { home_button; for _ in $(seq 1 25); do front | grep -q "$app" && break; sleep 0.2; done; sleep 1; }

# Stand-ins for the apps of the first row: they have the real package names and only show an empty screen.
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
jar=$(ls "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -1)
key=$PWD/test.keystore
keytool -genkeypair -keystore "$key" -storepass android -alias t -keyalg RSA -validity 30 -dname CN=Test 2>/dev/null
stand_in() { # package, name, picture
  d=$(mktemp -d); mkdir -p "$d/res/drawable-nodpi"; cp "$here/$3.png" "$d/res/drawable-nodpi/banner.png"
  cat > "$d/AndroidManifest.xml" <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$1">
  <application android:hasCode="false" android:label="$2" android:banner="@drawable/banner" android:icon="@drawable/banner">
    <activity android:name="android.app.Activity" android:exported="true">
      <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LEANBACK_LAUNCHER"/></intent-filter>
      <intent-filter><action android:name="android.intent.action.VIEW"/><category android:name="android.intent.category.DEFAULT"/><category android:name="android.intent.category.BROWSABLE"/><data android:scheme="https" android:host="www.youtube.com"/></intent-filter>
    </activity>
  </application>
</manifest>
X
  "$tools/aapt2" compile --dir "$d/res" -o "$d/res.zip" &&
  "$tools/aapt2" link -I "$jar" --manifest "$d/AndroidManifest.xml" --min-sdk-version 26 --target-sdk-version 31 -o "$d/raw.apk" "$d/res.zip" &&
  "$tools/zipalign" -f 4 "$d/raw.apk" "$d/app.apk" &&
  "$tools/apksigner" sign --ks "$key" --ks-pass pass:android "$d/app.apk" &&
  adb install -r "$d/app.apk" > /dev/null && echo "stand-in $2"
}
stand_in com.google.android.youtube.tv YouTube youtube
stand_in com.netflix.ninja Netflix netflix
stand_in com.amazon.amazonvideo.livingroom "Prime Video" prime
stand_in com.apple.atve.androidtv.appletv "Apple TV" apple

adb root > /dev/null; sleep 3; adb wait-for-device   # only to look into the app's folder
adb install -r app-release.apk || fail "the app cannot be installed"
adb logcat -c
# As on the real TV: Google's home stays switched on, and the helper brings this home up instead of it.
echo '{"stock_home_redirect": "com.google.android.tvlauncher"}' | adb shell content write --uri content://$app.theme/config.json
adb shell settings put secure enabled_accessibility_services $app/.HomeKeyService
adb shell settings put secure accessibility_enabled 1
layout=$(adb shell dumpsys input | grep -A 25 'qwerty2' | grep -m1 -oE 'KeyLayoutFile: [^ ]+' | cut -d' ' -f2 | tr -d '\r')
home=$(adb shell cat "$layout" | awk '$1=="key" && $3 ~ /^HOME/ {print $2; exit}'); home=${home:-172}
pad=$(adb shell getevent -pl | tr -d '\r' | awk '/add device/{d=$NF} /name:.*qwerty2/{print d; exit}')
echo "the Home button is key $home of $pad ($layout)"
adb shell am start -W -n $app/.MainActivity | grep -E 'TotalTime|Status'
sleep 4; shot 01-first-start
for _ in $(seq 1 20); do   # the lists load by themselves, at most 100 seconds
  n=$(adb shell ls /data/data/$app/files/shelf 2>/dev/null | grep -c tsv); [ "$n" -ge 10 ] && break; sleep 5
done
sleep 12; shot 02-tv
expect "$app" "Home is in front"
key DPAD_UP; sleep 2; shot 03-button
key DPAD_RIGHT; sleep 2; shot 04-next-episode
key DPAD_CENTER; sleep 2; expect com.google.android.youtube.tv "OK on the button opens YouTube"
adb shell dumpsys activity activities | grep -m1 -oE 'dat=https://www.youtube.com/[^ ]*' || fail "no video was handed to YouTube"
home_button; expect "$app" "the Home button brings the home screen back"; sleep 2; shot 05-after-home
key DPAD_RIGHT DPAD_CENTER; expect com.google.android.youtube.tv "OK on the YouTube tile opens YouTube"
adb shell input keyevent HOME; expect "$app" "when Google's home comes up, this home takes its place"
key DPAD_DOWN DPAD_DOWN; shot 06-all-apps; key BACK; sleep 1; shot 07-after-back
go_home; i=8
for tile in youtube netflix prime apple ps5; do key DPAD_RIGHT; sleep 3; shot "$(printf %02d $i)-$tile"; i=$((i+1)); done
key DPAD_CENTER; sleep 2; shot 13-ps5-without-input; go_home
key DPAD_CENTER; sleep 2; shot 14-tv-without-input; go_home
key DPAD_UP DPAD_UP; shot 15-top-bar; go_home

echo "--- memory"; adb shell dumpsys meminfo $app | grep -E 'TOTAL|Graphics|Java Heap|Native Heap' | head -6
echo "--- frames"; adb shell dumpsys gfxinfo $app | grep -E 'Total frames|Janky|percentile' | head -7
echo "--- 1500 random presses on the remote"
adb shell monkey -p $app -c android.intent.category.HOME --throttle 40 --pct-nav 45 --pct-majornav 45 --pct-appswitch 10 --pct-syskeys 0 --pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-anyevent 0 --pct-rotation 0 --pct-flip 0 --pct-pinchzoom 0 1500 | tail -4
home_button; expect "$app" "Home still works afterwards"; sleep 3; shot 16-after-random-presses
adb logcat -d > "$out/log.txt"
grep -E "FATAL EXCEPTION|ANR in" -A 12 "$out/log.txt" | grep -A 12 -E "$app|FATAL|ANR" | head -40 > "$out/crashes.txt"
[ -s "$out/crashes.txt" ] && { cat "$out/crashes.txt"; fail "the log shows a crash"; }
exit $bad
