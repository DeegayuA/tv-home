# Random presses, and many starts of Home while apps change, on the virtual TV. A part of try.sh, which has started Home.

# Switches an app off and on for six seconds, with a pause after each: every time Android tells the home screen that
# the apps have changed. (The \$ are for the TV's own shell.)
changes() { tv "end=\$((\$(date +%s) + 6)); while [ \$(date +%s) -lt \$end ]; do pm disable-user --user 0 com.example.changes$1; sleep $2; pm enable com.example.changes$1; sleep $2; done" > /dev/null; }

echo "--- 1500 random presses on the remote"
# Without the helper for the buttons, Home has no row "Restart". That row opens Android's power menu, which breaks down on this
# virtual TV and ends the random presses, and a press on "Power off" there would end the whole test.
tv settings delete secure enabled_accessibility_services > /dev/null; sleep 3
says=$(timeout 300 adb shell monkey -p $app -c android.intent.category.HOME --throttle 40 --pct-nav 45 --pct-majornav 45 --pct-appswitch 10 --pct-syskeys 0 --pct-touch 0 --pct-motion 0 --pct-trackball 0 --pct-anyevent 0 --pct-rotation 0 --pct-flip 0 --pct-pinchzoom 0 1500 </dev/null | tr -d '\r' | tail -8)
echo "$says"; did=$(echo "$says" | sed -n 's/^Events injected: //p')
[ "${did:-0}" -ge 1500 ] && echo "ok: all of the random presses arrived" || fail "only ${did:-0} of the 1500 random presses arrived"
tv settings put secure enabled_accessibility_services $app/${own}HomeKeyService
helper_back || fail "the helper for the Home button does not come back"
button home; expect "$app/${own}MainActivity" "Home still works afterwards"; sleep 3; shot 16-after-random-presses
on_top() { tv dumpsys window | grep -m1 mCurrentFocus; }   # a menu of Android's own is no page: "front" does not see it
on_top | grep -q "$app/" || { echo "something lies over Home, so Back: $(on_top)"; key BACK; on_top | grep -q "$app/" || fail "after the random presses something stays over Home: $(on_top)"; }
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

# On some TVs the shared storage comes later than Home when they start (a Xiaomi with Google TV 14 is one). A wallpaper that
# somebody has chosen lies there. So Home has to start without it, and to show it by itself as soon as the storage is there.
# How bright the left edge of the screen is, where nothing but the wallpaper is: 11 without one, 152 with the first photo. The
# value in the middle of all, because it can snow there.
brightness() { timeout 60 adb exec-out screencap | python3 -I -c 'import statistics, struct, sys
d = sys.stdin.buffer.read(); w, h = struct.unpack("<II", d[:8]); start = len(d) - w * h * 4
print(int(statistics.median(sum(d[start + (y * w + x) * 4:][:3]) for y in range(h * 3 // 10, h // 2, 7) for x in range(0, 40, 3))))'; }
photo() { tv dumpsys activity $app/${own}MainActivity | grep -cE 'ImageView\{[0-9a-f]+ V[^ ]* [^ ]* 0,0-1920,1080( aid=[0-9]+)?\}'; }   # it has no name
storage() { tv "sm $1 'emulated;0' 2>&1; sm list-volumes emulated" | tr '\n' ' '; }
tile() { tv dumpsys activity $app/${own}MainActivity | grep -oE '\{[0-9a-f]+ [^ ]+ [A-Z.]F[A-Za-z.]{6} [-0-9,]+ #[0-9a-f]+ app:id/card' | cut -d' ' -f1; }   # the one in focus: a tile that is made anew has another number
echo "--- the shared storage comes after Home"
page LauncherSettingsActivity 33-settings 1 $settings
for _ in $(seq 1 25); do in_focus LauncherSettingsActivity wallpaper_label && break; tv input keyevent DPAD_DOWN; done
in_focus LauncherSettingsActivity wallpaper_label || fail "Settings has no row Wallpaper"
[ "$(photo)" = 0 ] || fail "Home has a wallpaper before anybody chose one, so the next lines show nothing"
key DPAD_CENTER; sleep 4; shot 33a-wallpapers; key DPAD_CENTER; sleep 1; go_home; sleep 2; shot 33b-wallpaper
[ "$(photo)" = 1 ] && echo "ok: the chosen wallpaper is on Home" || fail "the chosen wallpaper is not on Home"
tv am force-stop $app; sleep 1; gone=$(storage unmount); echo "the storage: $gone"
tv settings put secure enabled_accessibility_services $app/${own}HomeKeyService; sleep 1
tv am start -W -n $app/${own}MainActivity | grep -E 'TotalTime|Status'; sleep 5; shot 34-no-storage
case $gone in
  *unmounted*)
    expect "$app/${own}MainActivity" "Home starts without the shared storage"
    [ "$(focused)" = 1 ] && echo "ok: and a tile has the focus" || fail "without the shared storage $(focused) tiles have the focus"
    [ "$(photo)" = 0 ] || fail "the wallpaper is there without its storage, so the next line shows nothing"
    key DPAD_RIGHT; sleep 1; before=$(tile); dark=$(brightness)   # somebody is choosing something at that moment
    t=$(ms); echo "the storage: $(storage mount)"
    for _ in $(seq 1 20); do [ "$(photo)" = 1 ] && break; sleep 1; done
    [ "$(photo)" = 1 ] && echo "ok: the wallpaper came by itself with the storage ($(($(ms) - t)) ms)" || fail "the storage is there, and Home still has no wallpaper"
    sleep 1; after=$(tile); shot 35-storage-came; bright=$(brightness)
    [ -n "$dark" ] && [ "${bright:-0}" -gt $((dark + 60)) ] && echo "ok: and its picture is drawn (the edge of the screen: $dark before, $bright now)" || fail "the wallpaper came without a picture: the edge of the screen has $dark before and $bright now"
    [ -n "$before" ] && [ "$after" = "$before" ] && echo "ok: and the same tile has the focus as before" || fail "the wallpaper came, and the focus went from tile $before to ${after:-none}";;
  *) echo "::warning::this virtual TV keeps its shared storage, so this run does not show what Home does without it"; storage mount;;
esac
