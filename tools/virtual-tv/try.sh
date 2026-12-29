#!/usr/bin/env bash
# Runs on GitHub's virtual TV: starts the home screen, presses the buttons of the remote and takes pictures.
# Ends with an error when the home screen crashes, hangs or does not do what a button promises.
# This is the beginning and the end. PART names the file between them, so that several virtual TVs share the work: home, walk,
# lights, starts or maker.
set -u
here=$(cd "$(dirname "$0")" && pwd)
app=${APP:-com.gathin.tvhome}   # its name on the TV; the one for Google Play has another
own=com.gathin.tvhome.; [ "$app." = "$own" ] && own=.   # how Android writes the names of its parts
out=$PWD/shots; mkdir -p "$out"
bad=0
fail() { echo "::error::$1"; bad=1; }
tv() { timeout 60 adb shell "$@" </dev/null | tr -d '\r'; }   # never waits for ever, neither for an answer nor for a text
shot() { timeout 60 adb exec-out screencap -p > "$out/$1.png"; echo "picture $1"; }
key() { for k in "$@"; do tv input keyevent "$k"; sleep 0.7; done; }
front() { tv dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'; }
top() { tv dumpsys activity activities | grep -m1 -E 'Hist +#'; }   # also behind a dark screen
ms() { awk '{ printf "%d", $1 * 1000 }' /proc/uptime; }   # the clock of GitHub's computers jumps, this one does not
expect() { # package, what it proves: waits up to six seconds
  t=$(ms)
  for _ in $(seq 1 30); do front | grep -q "$1" && { echo "ok: $2 ($(($(ms) - t)) ms)"; return; }; sleep 0.2; done
  fail "$2, but in front is: $(front)"
}
button() { timeout 60 bash "$here/../press.sh" "$@"; }   # a real remote, as far as Android can tell
helper_back() { for _ in $(seq 1 20); do tv dumpsys accessibility | grep -q 'Bound services:{Service' && return; sleep 0.5; done; false; }

go_home() {   # for the next picture; whether the button works is tested on its own
  button home; for _ in $(seq 1 25); do front | grep -q "$app/${own}MainActivity" && { sleep 2; return; }; sleep 0.2; done
  tv am start -n $app/${own}MainActivity > /dev/null; sleep 2
}

no_keyboard() { for _ in 1 2 3 4 5; do tv dumpsys input_method | grep -q 'mInputShown=true' && { key BACK; break; }; sleep 0.5; done; }   # it can come late
# The other pages of this app, opened with the remote: they are not open to other programs, so not to this test either.
page() { # class, picture, seconds, the keys that open it from Home
  go_home; name=$1; picture=$2; wait=$3; shift 3
  key "$@"; expect "$app/$own$name" "the remote opens $name"; sleep "$wait"; shot "$picture"
}
# The gear is the last of the round buttons, and Right stops there. So this does not depend on where Up arrives: that is another
# button when there is no internet, because Home then has no big picture with a button of its own. Five times Right is enough for
# six buttons, the most that Home shows here: sources, Wi-Fi, lights, house, moon, gear.
settings="DPAD_UP DPAD_UP DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER"
saver="${settings% *} DPAD_LEFT DPAD_CENTER"   # the moon, next to the gear
in_focus() { tv dumpsys activity "$app/$own$1" | grep -qE " [A-Z.]F[A-Za-z.]{6} [-0-9,]+ #[0-9a-f]+ app:[a-z]+/$2[ }]"; }   # a page, a row: see focused

# Stand-ins for the apps of the first row: they have the real package names and only show an empty screen, or a colour along
# each edge of it.
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
jar=$(ls "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -1)
key=$PWD/test.keystore
keytool -genkeypair -keystore "$key" -storepass android -alias t -keyalg RSA -validity 30 -dname CN=Test 2>/dev/null
edge() { echo "<item android:gravity=\"$1\" android:$2><color android:color=\"#$3\"/></item>"; }
stand_in() { # package, name, picture of its tile, the colours at the top, right, bottom and left; more parts of it in $also
  d=$(mktemp -d); mkdir -p "$d/res/drawable-nodpi" "$d/res/values"; cp "$here/$3.png" "$d/res/drawable-nodpi/banner.png"
  theme=
  if [ $# = 7 ]; then
    theme='android:theme="@style/edges"'
    echo '<resources><style name="edges" parent="@android:style/Theme.Black.NoTitleBar.Fullscreen"><item name="android:windowBackground">@drawable/edges</item></style></resources>' > "$d/res/values/edges.xml"
    { echo '<layer-list xmlns:android="http://schemas.android.com/apk/res/android"><item><color android:color="#000000"/></item>'
      edge right 'width="440px"' "$5"; edge left 'width="440px"' "$7"; edge top 'height="240px"' "$4"; edge bottom 'height="240px"' "$6"
      echo '</layer-list>'; } > "$d/res/drawable-nodpi/edges.xml"
  fi
  cat > "$d/AndroidManifest.xml" <<X
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$1">
  <application android:hasCode="false" android:label="$2" android:banner="@drawable/banner" android:icon="@drawable/banner" $theme>
    <activity android:name="android.app.Activity" android:exported="true">
      <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LEANBACK_LAUNCHER"/></intent-filter>
      <intent-filter><action android:name="android.intent.action.VIEW"/><category android:name="android.intent.category.DEFAULT"/><category android:name="android.intent.category.BROWSABLE"/><data android:scheme="https" android:host="www.youtube.com"/></intent-filter>
    </activity>
    ${also:-}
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
# How many tiles have the focus: Android writes an F into the second group of letters of a view that has it.
focused() { tv dumpsys activity $app/${own}MainActivity | grep -cE ' [A-Z.]F[A-Za-z.]{6} [-0-9,]+ #[0-9a-f]+ app:id/card'; }

adb install -r app-release.apk || fail "the app cannot be installed"
adb logcat -c
# As on the real TV: Google's home stays switched on, and the helper brings this home up instead of it. It is not the home
# that the app knows by name, so the app has to find out by itself what this TV came with.
echo "the home of this TV: $(tv cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tr '\n' ' ')"
echo "its app for channels: $(tv cmd package query-activities --brief -a android.intent.action.VIEW -t vnd.android.cursor.item/channel | tr '\n' ' ')"
tv settings put secure enabled_accessibility_services $app/${own}HomeKeyService
tv settings put secure accessibility_enabled 1
helper_back
tv dumpsys accessibility | grep -E 'Bound services|Crashed services'
tv am start -W -n $app/${own}MainActivity | grep -E 'TotalTime|Status'
sleep 4; shot 01-first-start; SECONDS=4
for _ in $(seq 1 20); do   # the lists load by themselves, at most 100 seconds; with a picture the screen is a larger file
  shot 02-tv > /dev/null; [ "$(wc -c < "$out/02-tv.png")" -gt 600000 ] && break; sleep 5
done
echo "pictures after $SECONDS s"; sleep 2; shot 02-tv
expect "$app" "Home is in front"
[ "$(focused)" = 1 ] && echo "ok: one tile has the focus" || fail "after its first start Home has $(focused) tiles in focus, so the next presses go elsewhere"
tv pm grant $app android.permission.READ_EXTERNAL_STORAGE
tv appops set $app WRITE_SETTINGS allow   # as the README says for a TV without the page "Modify system settings": walk.sh presses the row
. "$here/${PART:-home}.sh" || fail "the part ${PART:-home} broke off"
adb logcat -d > "$out/log.txt"
grep -E "FATAL EXCEPTION|ANR in|>>> $app" -A 12 "$out/log.txt" > "$out/crashes.txt"; head -80 "$out/crashes.txt"
if grep -qE "Process: $app|ANR in $app|>>> $app" "$out/crashes.txt"; then fail "the log shows a crash"
elif [ -s "$out/crashes.txt" ]; then echo "::warning::another program crashed, not this app"; fi   # Android's own page for the screensaver does
exit $bad
