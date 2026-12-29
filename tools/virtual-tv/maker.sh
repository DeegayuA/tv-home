# What Menu, Source and HDMI do on a TV of another maker, one without Google's home and at the end without an app that opens a
# socket. Stand-ins have the names of parts that such boards have (config.xml, source_panels). A part of try.sh, which has
# started Home.

theirs=com.google.android.tvlauncher   # the home that this virtual TV came with
lists() { tv dumpsys window windows | grep -c 'Window #.*PopupWindow'; }   # each little list of Home is a window of its own
stays() { # package, what it proves: in front, and still there after eight seconds, longer than the helper looks after Home
  expect "$1" "$2"; sleep 8; front | grep -q "$1" && echo "ok: and it stays there" || fail "$2, but then this comes: $(front)"
}
back() { button home; expect "$app/${own}MainActivity" "the Home button brings this home back"; sleep 2; }
helper_on() { tv settings put secure enabled_accessibility_services $app/${own}HomeKeyService; helper_back; }
again() { # Home starts anew, as after an installation, and looks at what this TV has
  tv am force-stop $app; sleep 2   # only now Android takes the helper out of its list, also one that was put in again before
  tv am start -W -n $app/${own}MainActivity > /dev/null; helper_on || helper_on || fail "the helper for the Home button does not come back"
  sleep 8
  echo "apps for channels now: $(tv cmd package query-activities --brief -a android.intent.action.VIEW -t vnd.android.cursor.item/channel | tr '\n' ' ')"
}

round() { # the focus on the round button for the sources
  key DPAD_UP DPAD_UP; for _ in 1 2 3 4 5 6; do in_focus MainActivity btnInputs && return; key DPAD_LEFT; done
  fail "Home has no round button for the sources"
}
# Some TVs give a button to one app of their own before anybody else sees it, and this virtual TV can do so with Source.
tv dumpsys window policy | grep 'KEYCODE_[A-Z_]*='
source_key() { ! tv dumpsys window policy | grep -q 'KEYCODE_TV_INPUT='; }

echo "--- the TV's own home, on purpose"
go_home; key MENU; sleep 1; shot 40-menu-button
[ "$(lists)" -gt 0 ] && echo "ok: the Menu button opens the little menu of Home" || fail "the Menu button does nothing on Home"
key DPAD_DOWN DPAD_DOWN DPAD_CENTER   # TV settings, Edit home screen, The TV's own home screen
stays $theirs "a row of that menu opens the TV's own home"; shot 41-own-home
tv am start -n com.netflix.ninja/android.app.Activity > /dev/null; expect com.netflix.ninja "an app opens over it"
key BACK; stays $theirs "Back leads to the TV's own home again"
back
tv input keyevent HOME; sleep 3; expect "$app/${own}MainActivity" "when it comes up unasked, this home takes its place as before"

echo "--- no app for a socket, but a list of sources by the name that CVTE boards have"
tv cmd package set-home-activity $app/${own}MainActivity   # as on a TV whose owner has chosen this home
tv pm disable-user --user 0 com.google.android.tv
also='<activity-alias android:name="com.cvte.tv.globalui.InputSourceActivity" android:targetActivity="android.app.Activity" android:exported="true"/>' \
  stand_in com.cvte.tv.globalui Sources apple || fail "the list of sources cannot be installed"
also='<activity-alias android:name="com.example.files.Open" android:targetActivity="android.app.Activity" android:exported="true"><intent-filter><action android:name="android.intent.action.VIEW"/><category android:name="android.intent.category.DEFAULT"/><data android:scheme="content" android:mimeType="*/*"/></intent-filter></activity-alias>' \
  stand_in com.example.files Files apple || fail "the file manager cannot be installed"
# The virtual TV has no sockets: the first tile becomes one.
echo '{"launch_actions": ["com.google.android.youtube.tv=input:com.example.tv/.Sockets/HW6"]}' > config.json
adb push config.json /sdcard/Android/data/$app/files/config.json || fail "the tile for a socket cannot be set"
again; shot 42-another-maker
if source_key; then key TV_INPUT; expect com.cvte.tv.globalui "the Source button opens the TV's own list"; back
else echo "::warning::not tried: the Source button, which this virtual TV gives to its television app before anybody else"; fi
key DPAD_CENTER; expect com.cvte.tv.globalui "the tile of a socket opens that list, and no file manager"; back
round; shot 43-round-button; key DPAD_CENTER; expect com.cvte.tv.globalui "the round button opens that list"; back

echo "--- no app for a socket, and a list of sources that nobody knows"
adb uninstall com.cvte.tv.globalui; again
if source_key; then key TV_INPUT; else round; key DPAD_CENTER; fi; sleep 1; shot 44-sources
[ "$(lists)" -gt 0 ] && echo "ok: a list of sources opens on Home" || fail "no list of sources opens on Home"
key DPAD_CENTER; stays $theirs "its row opens the TV's own home"; back   # the only row here
key DPAD_CENTER; stays $theirs "the tile of a socket opens the TV's own home, and no file manager"
key SLEEP; sleep 5; key WAKEUP; sleep 5; echo "after standby in the TV's own home, this is in front: $(front)"
go_home

echo "--- About this TV"
page LauncherSettingsActivity 45-settings 1 $settings
about() { in_focus LauncherSettingsActivity about_tv; }
windows() { tv dumpsys window windows | grep -c 'Window #.*LauncherSettingsActivity'; }   # a dialog is a window more
tv input keyevent $(printf 'DPAD_DOWN %.0s' $(seq 40)); sleep 1; for _ in 1 2 3 4 5; do about && break; key DPAD_UP; done
about || fail "Settings has no row About this TV"
alone=$(windows); key DPAD_CENTER; sleep 1; key MENU; sleep 1; shot 46-about-this-tv
tv "uiautomator dump /data/local/tmp/about.xml > /dev/null; cat /data/local/tmp/about.xml" > "$out/46-about-this-tv.xml"
grep -q 'KEYCODE_MENU, 82' "$out/46-about-this-tv.xml" && echo "ok: the page About this TV names the button that was pressed" || fail "About this TV does not name the Menu button"
grep -oE 'text="[^"]*own home[^"]*"' "$out/46-about-this-tv.xml" | head -3
grep -q 'Homes: [^&]*com.google.android.tvlauncher/' "$out/46-about-this-tv.xml" && grep -q 'HDMI opens in: [^&]*com.example.files/' "$out/46-about-this-tv.xml" \
  && echo "ok: and every home, and who opens HDMI" || fail "About this TV does not say which homes there are and who opens HDMI"
[ "$(windows)" -gt "$alone" ] || fail "About this TV is no window of its own"
key BACK; sleep 1; expect "$app/${own}LauncherSettingsActivity" "Back leads to the page again"
[ "$(windows)" = "$alone" ] && echo "ok: and closes the box" || fail "Back does not close About this TV"
