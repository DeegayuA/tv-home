# The lights and the camera mode. lights.py plays the LEDs behind this TV, and camera.py a camera in the home network that looks at
# it. "Set up the LEDs" gets the address of the lights, "Learn the screen" has to find the edge of the screen in the pictures of
# the camera, and then the LEDs have to show the colours of other apps. A part of try.sh, which has started Home.

said() {   # the line that a page with rows says on its left; nothing while a box is open over the page
  tv "rm -f /data/local/tmp/eye.xml; uiautomator dump /data/local/tmp/eye.xml > /dev/null 2>&1; cat /data/local/tmp/eye.xml 2> /dev/null" |
    sed -nE 's/.* text="([^"]*)" resource-id="[^"]*:id\/settingsSays".*/\1/p'
}
wall() { curl -s -m 5 http://127.0.0.1/wall; }
shows() { # what has to be seen on the wall behind the TV (lights.py), what that proves, the seconds it may take
  t=$(ms)
  while [ $(($(ms) - t)) -lt ${3}000 ]; do
    case "$(wall)" in *"$1"*) echo "ok: $2 ($(($(ms) - t)) ms)"; return;; esac; sleep 0.2
  done
  fail "$2: not within $3 seconds. On the wall: $(wall)"; false
}
right() { printf 'DPAD_RIGHT %.0s' $(seq "$1"); }
set_up() {   # from the row "LEDs" of the page Lights, and back to it
  key DPAD_CENTER; expect "$app/${own}StripActivity" "the remote opens the set-up of the LEDs"
  key DPAD_CENTER; sleep 2; no_keyboard; tv input text 10.0.2.2; shot 36d-lights-box; key ENTER
  # The search from before the box may still run, and the one of the page Lights: the address has to wait for both.
  if shows "first green, last red" "the lights at the typed address show their first and their last LED" 40; then
    shot 36e-lights-count   # all of them are there: OK. Then the white light goes from corner to corner, clockwise from the top left
    tv input keyevent DPAD_CENTER DPAD_CENTER $(right 12) DPAD_CENTER $(right 8) DPAD_CENTER $(right 12) DPAD_CENTER
    shows "top red, right green, bottom blue, left yellow" "every side of the TV has its own LEDs" 10
    shot 36f-lights-check; key DPAD_CENTER
  fi
  for _ in 1 2 3 4 5 6; do front | grep -q LightsActivity && return; key BACK; sleep 1; done
}
learn() { # the port of the camera
  page LightsActivity 36-camera-lights 1 $settings DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER
  for _ in $(seq 1 45); do in_focus LightsActivity lightsLeds && break; tv input keyevent DPAD_DOWN; done
  in_focus LightsActivity lightsLeds || { fail "Down does not reach the row \"LEDs\", so not the camera below it either"; return; }
  set_up
  key DPAD_DOWN DPAD_DOWN DPAD_CENTER; expect "$app/${own}EyeActivity" "the remote opens the page of the camera"
  front | grep -q EyeActivity || return
  sleep 3; front | grep -q EyeActivity && echo "ok: no question about the camera where none is plugged in" || fail "a question lies over the page of the camera: $(front)"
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
  # "More settings", and there the last row, "Only after dark": else the lights stay off after standby whenever this runs by day.
  key DPAD_DOWN DPAD_CENTER; for _ in $(seq 1 15); do in_focus LightsActivity lightsDarkOnly && break; tv input keyevent DPAD_DOWN; done
  in_focus LightsActivity lightsDarkOnly && key DPAD_CENTER || fail "Down does not reach the row \"Only after dark\""
  key BACK BACK; expect "$app/${own}MainActivity" "Back leads from the lights to Home"
  follow "$1"
}
look() { # the port of the camera: it looks at the TV from now on
  /usr/bin/python3 "$here/camera.py" "$1" >> "$out/36-camera.txt" 2>&1 & camera=$!   # not another python3, which would not have its libraries
}
no_look() { kill "$camera"; wait "$camera" 2> /dev/null; }   # a "wait" further down would wait for it for ever
shine() { /usr/bin/python3 "$here/lights.py" >> "$out/36-lights.txt" 2>&1 & lights=$!; }
no_lights() { kill "$lights"; wait "$lights" 2> /dev/null; }
marks() { tv dumpsys window windows | grep -c 'TV Home camera mark'; }
heard() { wc -l < "$out/36-lights.txt"; }   # so many messages the lights have had
once() { # what shows() has returned, when that was, and heard() from before it: another look in between makes the lights dark
  took=$(($(ms) - t)); [ "$1" = 0 ] || return; sleep 1
  if ! tail -n "+$(($3 + 1))" "$out/36-lights.txt" | grep -q ' {"on":false'; then echo "ok: $2 the lights change once, and are never dark"
  elif [ $took -lt 7000 ]; then fail "$2 the lights go dark in between, and the camera was not late ($took ms)"
  else echo "note: $2 the camera was late ($took ms), and the lights went with the sound first"; fi   # they wait for Lights.FIRST_LOOK_MS
}
follow() { # the port of the camera, which has learnt the screen: the LEDs show what no app may look at
  helper_back   # the looks at the page have switched it off for a moment
  stand_in com.netflix.ninja Netflix netflix 00B000 0000E0 D0B000 D00000
  stand_in com.amazon.amazonvideo.livingroom "Prime Video" prime D0B000 D00000 00B000 0000E0
  sleep 3; before=$(heard); tv am start -W -n com.netflix.ninja/android.app.Activity > /dev/null
  shows "on live | top green, right blue, bottom yellow, left red" "the LEDs have the colours of an app that only the camera sees" 30; once $? "from Home to the app" "$before"
  shot 36g-camera-app; curl -sf -m 10 -o "$out/36g-camera-sees.jpg" "http://127.0.0.1:$1/picture"
  [ "$(marks)" -gt 0 ] || fail "the grey mark is not on the screen while the camera looks"
  tv am start -W -n com.amazon.amazonvideo.livingroom/android.app.Activity > /dev/null
  shows "on live | top yellow, right red, bottom green, left blue" "and those of the next app" 15
  tv input keyevent SLEEP; shows "off |" "the lights go off with the TV" 15; sleep 2
  before=$(heard); tv input keyevent WAKEUP
  shows "on live | top yellow, right red, bottom green, left blue" "the TV is on again, and so are the colours" 30; once $? "after the switch-on" "$before"
  no_look; shows "on sound" "without the camera the lights go with the sound again" 30
  [ "$(marks)" = 0 ] && echo "ok: the grey mark goes with the camera" || fail "the grey mark stays on the screen without the camera"
  # The lights lose their power for a moment, and start dark. The app has to see that at its next look, every five minutes, and
  # nobody touches the remote until then: so no screen saver now.
  tv settings put system screen_off_timeout 1800000
  no_lights; shine; for _ in $(seq 1 20); do wall | grep -q '^off |' && break; sleep 0.5; done
  wall | grep -q '^off |' && echo "ok: the lights have started anew, and are dark" || fail "the lights do not start again: $(wall)"
  shows "on sound" "they come back by themselves" 360
  look "$1"; shows "on live | top yellow, right red, bottom green, left blue" "the camera is back, and so are the colours" 30
  go_home; sleep 3
  tail -1 "$out/36-camera.txt" | grep -q "nobody looks" && echo "ok: Home closes the camera" || fail "the camera stays open on Home: $(tail -1 "$out/36-camera.txt")"
  key DPAD_UP DPAD_UP; for _ in 1 2 3 4 5; do in_focus MainActivity btnLights && break; key DPAD_RIGHT; done
  key DPAD_CENTER; expect "$app/${own}LightsActivity" "Home has a button for the lights now"
  key DPAD_CENTER; shows "off |" "the first row of its page switches them off" 15
}
apt() { sudo timeout 120 apt-get "$@" < /dev/null > /dev/null; }
need="python3-numpy python3-pil"; apt install -y -qq $need || { apt update -qq; apt install -y -qq $need; } || fail "the camera's libraries cannot be installed"
sudo sysctl -q -w net.ipv4.ip_unprivileged_port_start=80   # WLED always has port 80
shine; look 8099
for _ in $(seq 1 20); do grep -q ready "$out/36-camera.txt" && grep -q ready "$out/36-lights.txt" && break; sleep 0.5; done
if grep -q ready "$out/36-camera.txt" && grep -q ready "$out/36-lights.txt"; then learn 8099; else fail "the camera or the lights do not start"; fi
go_home; no_look; no_lights
echo "--- the camera"; cat "$out/36-camera.txt"; echo "--- the lights"; tail -40 "$out/36-lights.txt" | cut -c1-300
