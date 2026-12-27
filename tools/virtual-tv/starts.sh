# Random presses, and many starts of Home while apps change, on the virtual TV. A part of try.sh, which has started Home.

# Switches an app off and on for six seconds, with a pause after each: every time Android tells the home screen that
# the apps have changed. (The \$ are for the TV's own shell.)
changes() { tv "end=\$((\$(date +%s) + 6)); while [ \$(date +%s) -lt \$end ]; do pm disable-user --user 0 com.example.changes$1; sleep $2; pm enable com.example.changes$1; sleep $2; done" > /dev/null; }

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
