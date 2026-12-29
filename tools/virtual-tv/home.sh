# What Home and its pages do with the remote, on the virtual TV. A part of try.sh, which has started Home.

key DPAD_UP; sleep 2; shot 03-button
if in_focus MainActivity heroWatch || tv ping -c 1 -W 2 www.youtube.com | grep -q '^PING'; then
  key DPAD_RIGHT; sleep 2; shot 04-next-episode
  key DPAD_CENTER; sleep 2; expect com.google.android.youtube.tv "OK on the button opens YouTube"
  tv dumpsys activity activities | grep -m1 -oE 'dat=https://www.youtube.com/[^ ]*' || fail "no video was handed to YouTube"
else echo "::warning::this virtual TV has no internet, so Home has no big picture, and its button was not tried"; fi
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
page VideosActivity 20-films 3 DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_RIGHT DPAD_CENTER
key BACK; expect "$app/${own}MainActivity" "Back leaves the films"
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
helper_back
# The moon: the page of the screen saver. A quarter of the brightness, seen at once when its first row starts it.
page SaverSettingsActivity 26a-saver-page 3 $saver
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
echo "--- memory"; tv dumpsys meminfo $app | grep -E 'TOTAL|Graphics|Java Heap|Native Heap' | head -6
echo "--- frames"; tv dumpsys gfxinfo $app | grep -E 'Total frames|Janky|percentile' | head -7
