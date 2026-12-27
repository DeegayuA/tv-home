#!/usr/bin/env bash
# Runs on GitHub's virtual TV: starts the home screen, presses the buttons of the remote and takes pictures.
# Ends with an error when the home screen crashes, hangs or does not do what a button promises.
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

go_home() {   # for the next picture; whether the button works is tested on its own
  button home; for _ in $(seq 1 25); do front | grep -q "$app/${own}MainActivity" && { sleep 2; return; }; sleep 0.2; done
  tv am start -n $app/${own}MainActivity > /dev/null; sleep 2
}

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
# Switches an app off and on for six seconds, with a pause after each: every time Android tells the home screen that
# the apps have changed. (The \$ are for the TV's own shell.)
changes() { tv "end=\$((\$(date +%s) + 6)); while [ \$(date +%s) -lt \$end ]; do pm disable-user --user 0 com.example.changes$1; sleep $2; pm enable com.example.changes$1; sleep $2; done" > /dev/null; }
# How many tiles have the focus: Android writes an F into the second group of letters of a view that has it.
focused() { tv dumpsys activity $app/${own}MainActivity | grep -cE ' [A-Z.]F[A-Za-z.]{6} [-0-9,]+ #[0-9a-f]+ app:id/card'; }

adb install -r app-release.apk || fail "the app cannot be installed"
adb logcat -c
# As on the real TV: Google's home stays switched on, and the helper brings this home up instead of it.
echo '{"stock_home_redirect": "com.google.android.tvlauncher"}' | timeout 60 adb shell content write --uri content://$app.theme/config.json
echo "its settings: $(tv content read --uri content://$app.theme/config.json)"
tv settings put secure enabled_accessibility_services $app/${own}HomeKeyService
tv settings put secure accessibility_enabled 1
for _ in $(seq 1 20); do tv dumpsys accessibility | grep -q 'Bound services:{Service' && break; sleep 0.5; done
tv dumpsys accessibility | grep -E 'Bound services|Crashed services'
tv am start -W -n $app/${own}MainActivity | grep -E 'TotalTime|Status'
sleep 4; shot 01-first-start; SECONDS=4
for _ in $(seq 1 20); do   # the lists load by themselves, at most 100 seconds; with a picture the screen is a larger file
  shot 02-tv > /dev/null; [ "$(wc -c < "$out/02-tv.png")" -gt 600000 ] && break; sleep 5
done
echo "pictures after $SECONDS s"; sleep 2; shot 02-tv
expect "$app" "Home is in front"
[ "$(focused)" = 1 ] && echo "ok: one tile has the focus" || fail "after its first start Home has $(focused) tiles in focus, so the next presses go elsewhere"
key DPAD_UP; sleep 2; shot 03-button
key DPAD_RIGHT; sleep 2; shot 04-next-episode
key DPAD_CENTER; sleep 2; expect com.google.android.youtube.tv "OK on the button opens YouTube"
tv dumpsys activity activities | grep -m1 -oE 'dat=https://www.youtube.com/[^ ]*' || fail "no video was handed to YouTube"
button home; expect "$app" "the Home button brings the home screen back"; sleep 2; shot 05-after-home
# No HDMI here, so no tiles for the TV and the PS5: YouTube is the first one.
key DPAD_CENTER; expect com.google.android.youtube.tv "OK on the YouTube tile opens YouTube"
tv input keyevent HOME; expect "$app" "when Google's home comes up, this home takes its place"
# Standby and back, then the screensaver: Home has to end it, although Android never sees the press.
key SLEEP; sleep 3; key WAKEUP; expect "$app" "this home is there after standby"
tv settings put secure screensaver_enabled 1; tv settings put secure screensaver_components $app/${own}ClockDream
tv am start -n com.android.systemui/.Somnambulator > /dev/null; sleep 3
awake() { tv dumpsys power | grep -m1 -oE 'mWakefulness=[A-Za-z]+'; }
[ "$(awake)" = mWakefulness=Dreaming ] || fail "the screensaver does not start: $(awake)"
shot 05b-screensaver; button home; sleep 2
[ "$(awake)" = mWakefulness=Awake ] && echo "ok: the Home button ends the screensaver" || fail "the screensaver stays: $(awake)"
expect "$app" "and this home is there"
key DPAD_DOWN DPAD_DOWN; shot 06-all-apps; key BACK; sleep 1; shot 07-after-back
go_home; i=8
for tile in netflix prime apple films store; do key DPAD_RIGHT; sleep 3; shot "$(printf %02d $i)-$tile"; i=$((i+1)); done
go_home
key DPAD_UP DPAD_UP; shot 15-top-bar; go_home
button up 1500; shot 15b-up-held   # a held Up stops at the title
no_keyboard() { for _ in 1 2 3 4 5; do tv dumpsys input_method | grep -q 'mInputShown=true' && { key BACK; break; }; sleep 0.5; done; }   # it can come late
# The other pages of this app, opened with the remote: they are not open to other programs, so not to this test either.
page() { # class, picture, seconds, the keys that open it from Home
  go_home; name=$1; picture=$2; wait=$3; shift 3
  key "$@"; expect "$app/$own$name" "the remote opens $name"; sleep "$wait"; shot "$picture"
}
tv pm grant $app android.permission.READ_EXTERNAL_STORAGE
tv pm grant $app android.permission.CAMERA   # else Android's question lies over the page "Camera" as soon as that opens
tv appops set $app WRITE_SETTINGS allow   # as the README says for a TV without the page "Modify system settings": walk.sh presses the row
page VideosActivity 20-films 3 DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER
key BACK; expect "$app/${own}MainActivity" "Back leaves the films"
settings="DPAD_UP DPAD_UP DPAD_RIGHT DPAD_RIGHT DPAD_CENTER"   # the gear
page LauncherSettingsActivity 25-settings 1 $settings
page LightsActivity 22-lights 4 $settings DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER   # no lights here, so there is no button for them on Home
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; shot 23-lights-below
page SetUpActivity 24-set-up 2 $settings DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER
# The helper for the buttons: Android's page opens only after "Agree". Back is no yes (a rule of Google Play).
helpers=$(tv settings get secure enabled_accessibility_services)
tv settings delete secure enabled_accessibility_services > /dev/null
page SetUpActivity 24b-helper-off 1 $settings DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_DOWN DPAD_CENTER; sleep 1; shot 24c-consent
asks() { tv dumpsys window windows | grep -cE "Window\{.*$app/com.gathin.tvhome.SetUpActivity\}"; }   # the page, and the question over it
[ "$(asks)" -ge 2 ] || fail "nobody is asked before the helper is switched on"
key BACK; sleep 1; expect "$app/${own}SetUpActivity" "Back at the question opens nothing"
key DPAD_CENTER; sleep 1; key DPAD_CENTER; sleep 2; shot 24d-agreed
front | grep -q "$app" && fail "after Agree the settings of the TV do not open"
tv settings put secure enabled_accessibility_services "$helpers"
for _ in $(seq 1 20); do tv dumpsys accessibility | grep -q 'Bound services:{Service' && break; sleep 0.5; done
# The moon: the page of the screen saver. A quarter of the brightness, seen at once when its first row starts it.
page SaverSettingsActivity 26a-saver-page 3 DPAD_UP DPAD_UP DPAD_RIGHT DPAD_CENTER
key DPAD_DOWN DPAD_RIGHT; sleep 1; shot 26b-saver-picture
key DPAD_LEFT DPAD_DOWN DPAD_DOWN DPAD_LEFT; sleep 1; shot 26c-saver-brightness
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN; sleep 1; shot 26d-saver-below
key DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_UP DPAD_CENTER
expect "$app/${own}SaverActivity" "its first row starts the screen saver"
# GitHub's computers have no graphics chip and need seconds for its first pictures. The buttons must not wait for them.
for _ in $(seq 1 15); do reached=$(tv dumpsys input | grep -A1 FocusedWindows: | grep -c SaverActivity); [ "$reached" = 0 ] || break; sleep 0.2; done
[ "$reached" = 0 ] && fail "no button reaches the screen saver while it draws its first pictures" || echo "ok: the buttons reach the screen saver ($(($(ms) - t)) ms)"
sleep 6; shot 26e-saver-dark
key BACK; sleep 1; expect "$app/${own}SaverSettingsActivity" "Back leads to its page again"
key DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_RIGHT   # as bright as the TV again
go_home
tv settings put secure screensaver_components $app/${own}LofiDream
tv am start -n com.android.systemui/.Somnambulator > /dev/null; sleep 6
[ "$(awake)" = mWakefulness=Dreaming ] || fail "the calm scenes do not start: $(awake)"
shot 26-lofi; button home; sleep 2; expect "$app" "Home comes back from the calm scenes"
go_home
# The page where the lights see a YouTube video. Whether YouTube plays it here is up to YouTube: some computers are refused.
tv am start -W -n $app/${own}TubeActivity --es id aqz-KE-bpKQ --es title "'Big Buck Bunny'" --el at 20000 | grep -E 'TotalTime|Status'
expect "$app/${own}TubeActivity" "a YouTube video opens on a page of this app"; sleep 6; shot 27-real-picture
case "$(front)" in *TubeActivity*) key DPAD_RIGHT DPAD_CENTER; sleep 1; shot 28-real-picture-paused; key BACK; sleep 2; front;; esac
go_home
# Another app needs memory: Home gives its big picture back but keeps the tiles, or it would stand still when it comes back.
key DPAD_CENTER; expect com.google.android.youtube.tv "YouTube is in front"
tv am send-trim-memory $app RUNNING_CRITICAL; sleep 1
tiles=$(tv dumpsys activity $app/${own}MainActivity | grep -c 'app:id/card')
[ "$tiles" -ge 5 ] && echo "ok: $tiles tiles stay when memory is short" || fail "only $tiles tiles stay when memory is short"
button home; expect "$app" "Home comes back when memory was short"; sleep 2; shot 29-after-short-memory
# A TV that is short of memory may end this app in standby. Android brings the helper back in the dark, and it has forgotten
# what was in front. Switched on again, "TV Home" has to come over the app of last time all the same. (No other way to end
# it here: this TV has no root. A force stop also takes the helper off the list.)
at_switch_on() { page LauncherSettingsActivity "$1" 1 $settings DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_DOWN "$2"; go_home; }
at_switch_on 25b-switch-on-home DPAD_RIGHT
key DPAD_CENTER; expect com.google.android.youtube.tv "YouTube is in front before standby"
old=$(tv pidof $app); key SLEEP; sleep 2; tv am force-stop $app
tv settings put secure enabled_accessibility_services $app/${own}HomeKeyService; sleep 8; new=$(tv pidof $app)
[ -n "$new" ] && [ "$new" != "$old" ] || fail "the app was not ended in the dark, or the helper did not come back: $old, $new"
waits() {   # TV Home stands behind the dark screen already, and has not lit it
  [ "$(awake)" = mWakefulness=Asleep ] || fail "the TV does not stay off: $(awake)"
  top | grep -q "$app/${own}MainActivity" && echo "ok: TV Home waits behind the dark screen" || fail "behind the dark screen waits: $(top)"
}
waits; key WAKEUP; expect "$app/${own}MainActivity" "switched on, TV Home is there and not YouTube"
[ $(($(ms) - t)) -lt 800 ] || fail "TV Home came late at switch-on"
sleep 2; shot 30-switched-on
# Off and on at once, with the page of a YouTube video in front: it must not open YouTube's app over Home.
video() { tv am start -W -n $app/${own}TubeActivity --es id aqz-KE-bpKQ --es title "'Big Buck Bunny'" --el at 20000 > /dev/null; }
tv am force-stop com.google.android.youtube.tv; video; key SLEEP; sleep 2; key WAKEUP; sleep 4
[ -z "$(tv pidof com.google.android.youtube.tv)" ] || fail "at switch-on the video's page opens YouTube, although TV Home was chosen"
expect "$app/${own}MainActivity" "switched on, TV Home comes instead of the video's page"
# After some seconds in the dark Home waits there, and not the page. What a button of the remote opens on the sleeping TV
# stays in front, also the app of last time.
key DPAD_CENTER; expect com.google.android.youtube.tv "YouTube is in front once more"; video; key SLEEP; sleep 6; waits
tv am start -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -p com.google.android.youtube.tv > /dev/null
key WAKEUP; sleep 6; expect com.google.android.youtube.tv "switched on with YouTube's button, YouTube stays"
# The page with a YouTube video waits in standby, and the video goes on in YouTube's app at the same second.
at_switch_on 25c-switch-on-same DPAD_LEFT
tv am force-stop com.google.android.youtube.tv   # Android shows only the link that started it
video; key SLEEP; sleep 6; key WAKEUP; expect com.google.android.youtube.tv "after standby the video goes on in YouTube's app"
tv dumpsys activity activities | grep -m1 -oE 'dat=https://www.youtube.com/[^ ]*t=2[0-9]s' || fail "YouTube's app did not get the second"
go_home
# A website as a tile: the third row of Settings asks for it, Enter saves, and Home stands on the new tile, which opens it.
# Last of all, so that no tile before it moves. A keyboard on the screen would take Enter for one of its own keys.
page LauncherSettingsActivity 30-site-row 1 $settings
key DPAD_DOWN DPAD_DOWN DPAD_CENTER; sleep 2
no_keyboard
tv input text example.org; shot 30a-site-box; key ENTER
expect "$app/${own}MainActivity" "Enter saves the website and leads to Home"; sleep 3; shot 30b-site-tile
key DPAD_CENTER; expect "$app/${own}HouseActivity" "OK on the new tile opens the website"; sleep 6; shot 30c-site
key BACK; expect "$app/${own}MainActivity" "Back leaves the website"
go_home
[ "$app" != com.gathin.tvhome ] || . "$here/walk.sh" || fail "the walk through the settings broke off"   # every row of the settings and quick presses on Home: once is enough, so not for the app's other name

# The camera mode. camera.py plays a camera in the home network that looks at this TV: "Learn the screen" has to find the edge
# of the screen in its pictures. After the walk, because the app keeps what it has learnt.
in_focus() { tv dumpsys activity "$app/$own$1" | grep -qE " [A-Z.]F[A-Za-z.]{6} [-0-9,]+ #[0-9a-f]+ app:id/$2[ }]"; }   # a page, a row: see focused
said() {   # the line that a page with rows says on its left; nothing while a box is open over the page
  tv "rm -f /data/local/tmp/eye.xml; uiautomator dump /data/local/tmp/eye.xml > /dev/null 2>&1; cat /data/local/tmp/eye.xml 2> /dev/null" |
    sed -nE 's/.* text="([^"]*)" resource-id="[^"]*:id\/settingsSays".*/\1/p'
}
learn() { # the port of the camera
  page LightsActivity 36-camera-lights 1 $settings DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER
  for _ in $(seq 1 45); do in_focus LightsActivity lightsMatch && break; tv input keyevent DPAD_DOWN; done
  in_focus LightsActivity lightsMatch || { fail "Down does not reach the row \"LED colours\", so not the camera below it either"; return; }
  key DPAD_DOWN DPAD_CENTER; expect "$app/${own}EyeActivity" "the remote opens the page of the camera"
  front | grep -q EyeActivity || return
  key DPAD_CENTER; sleep 2; no_keyboard
  tv input text "10.0.2.2:$1"; shot 36a-camera-box; key ENTER; sleep 1; key DPAD_DOWN   # to "Learn the screen"
  for _ in 1 2 3; do before=$(said); [ -n "$before" ] && break; done   # Android gives nothing while the screen does not stand still
  [ -n "$before" ] || { shot 36b-camera-no-page; fail "Enter does not save the address of the camera: its box is still open, or the page says nothing"; return; }
  key DPAD_CENTER; began=$(ms); sleep 10
  # A picture during the lesson, and it is the camera's own: one more screenshot of the TV now would make the camera late.
  curl -sf -m 10 -o "$out/36b-camera-lesson.jpg" "http://127.0.0.1:$1/picture" && echo "picture 36b-camera-lesson" || fail "the camera has no picture during the lesson"
  # The app writes the end of the lesson into Android's log. A look at the page meanwhile would take the processor from the camera.
  while [ $(($(ms) - began)) -lt 170000 ] && ! tv logcat -d -s TvHome.Eye:I | grep 'the lesson is over'; do sleep 3; done
  for _ in 1 2 3; do says=$(said); [ -n "$says" ] && [ "$says" != "$before" ] && break; sleep 1; done
  shot 36c-camera-learnt   # the line stays the same during the lesson, and then it says what came out of it
  sees=$(echo "$says" | grep -oE '[0-9]+ ?%' | head -1 | tr -dc 0-9)
  [ "${sees:-0}" -ge 90 ] || { fail "after $(($(ms) - began)) ms the camera has not learnt at least 90 percent of the edge. The page says: \"$says\""; return; }
  echo "ok: the camera sees $sees percent of the edge ($(($(ms) - began)) ms): $says"
  key BACK; expect "$app/${own}LightsActivity" "Back leaves the page of the camera"
  key BACK BACK; expect "$app/${own}MainActivity" "Back leads from the lights to Home"
}
if [ "$app" = com.gathin.tvhome ]; then
  apt() { sudo timeout 120 apt-get "$@" < /dev/null > /dev/null; }
  need="python3-numpy python3-pil"; apt install -y -qq $need || { apt update -qq; apt install -y -qq $need; } || fail "the camera's libraries cannot be installed"
  /usr/bin/python3 "$here/camera.py" 8099 > "$out/36-camera.txt" 2>&1 & camera=$!   # not another python3, which would not have them
  for _ in $(seq 1 20); do grep -q ready "$out/36-camera.txt" && break; sleep 0.5; done
  if grep -q ready "$out/36-camera.txt"; then learn 8099; else fail "the camera does not start"; fi
  go_home; kill "$camera"; wait "$camera" 2> /dev/null   # a "wait" further down would wait for it for ever
  echo "--- the camera"; cat "$out/36-camera.txt"
fi

echo "--- memory"; tv dumpsys meminfo $app | grep -E 'TOTAL|Graphics|Java Heap|Native Heap' | head -6
echo "--- frames"; tv dumpsys gfxinfo $app | grep -E 'Total frames|Janky|percentile' | head -7
echo "--- 1500 random presses on the remote"
timeout 300 adb shell monkey -p $app -c android.intent.category.HOME --throttle 40 --pct-nav 45 --pct-majornav 45 --pct-appswitch 10 --pct-syskeys 0 --pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-anyevent 0 --pct-rotation 0 --pct-flip 0 --pct-pinchzoom 0 1500 </dev/null | tail -4
button home; expect "$app/${own}MainActivity" "Home still works afterwards"; sleep 3; shot 16-after-random-presses
# Apps that change in the very moment in which Home starts, as Google's own apps do after a restart of the TV: a tile
# gets the focus all the same. Two more apps with a tile change for that, in two rhythms, because Android tells a home
# screen only about apps that it can see. Twenty-four starts, each a little later among the changes, because it takes
# an unlucky moment. Home writes a line into the log each time it met that moment, and they are counted: with none, the
# starts show nothing. (A force stop takes the helper off the list, so it is put back each time.)
for n in 1 2; do stand_in com.example.changes$n "Changes $n" youtube || fail "an app that only changes cannot be installed"; done
sleep 3; shot 31-two-more-apps
[ "$(focused)" = 1 ] && echo "ok: two new apps, and a tile still has the focus" || fail "two new apps came, and now $(focused) tiles have the focus"
met() { tv logcat -d -s TvHome.Focus:I | sed -n '/the starts begin/,$p' | grep -c 'laid out at once'; }
lost=0; tv log -t TvHome.Focus the starts begin
for n in $(seq 0 23); do
  tv am force-stop $app; tv settings put secure enabled_accessibility_services $app/${own}HomeKeyService; sleep 1
  changes 1 0.2 & changes 2 0.35 &
  sleep 0.$(printf %02d $((n * 2))); tv am start -W -n $app/${own}MainActivity > /dev/null; wait
  for _ in $(seq 1 15); do [ "$(focused)" = 1 ] && break; sleep 1; done   # Home may still be busy with the last changes
  [ "$(focused)" = 1 ] && continue
  lost=$((lost + 1)); shot 32-no-focus-$n
  tv dumpsys activity $app/${own}MainActivity | grep 'app:id/' > "$out/32-no-focus-$n.txt" || true   # an F in a line: that view has the focus
done
[ $lost = 0 ] && echo "ok: twenty-four starts while apps change, and a tile has the focus each time" || fail "$lost of twenty-four starts left Home without a tile in focus while apps changed"
times=$(met)
[ "$times" -gt 0 ] && echo "ok: $times times in these starts the apps changed in the very moment that could cost the focus" || echo "::warning::in none of these starts did the apps change in the very moment that could cost the focus, so this run does not show that the focus survives it"
adb logcat -d > "$out/log.txt"
grep -E "FATAL EXCEPTION|ANR in|>>> $app" -A 12 "$out/log.txt" > "$out/crashes.txt"; head -80 "$out/crashes.txt"
if grep -qE "Process: $app|ANR in $app|>>> $app" "$out/crashes.txt"; then fail "the log shows a crash"
elif [ -s "$out/crashes.txt" ]; then echo "::warning::another program crashed, not this app"; fi   # Android's own page for the screensaver does
exit $bad
