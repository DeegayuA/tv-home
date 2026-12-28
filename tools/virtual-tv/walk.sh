# The walk through the settings and over Home, on the virtual TV. A part of try.sh, and it uses its helpers: tv, key, shot, fail,
# front, ms, page, go_home, helper_back.
#
# PART ONE goes down the pages Lights, Settings and Screen saver. On every row it presses OK and writes one line into
# shots/walk.txt: page | row | value before | value after | what happened. A new value is put back with Left; a page or
# a dialog is closed with Back, and the same row has to have the focus again. Rows that leave the app, ask for a
# permission or restart something are not pressed: the tables below say which ones, and why.
# PART TWO presses the arrows on Home faster than a hand can. Then Home has to show the tile that has the focus.
# PART THREE opens "My films" and its page "Home servers", which has to end its search with the row "Look again".
#
# The time, counted for the virtual TV (28, 20 and 10 rows, six tiles on Home): 445 seconds.
#   92 looks at the screen of 3.2 s: Android waits a second for a still screen, and needs two to start and to read   294 s
#   the three pages, opened as try.sh opens them: Home 5.2 s, 1 s for each of 17 keys, 1 s to stand, the picture      39 s
#   83 commands with keys of 0.3 s, and the 11 quick ones of part two                                                 30 s
#   the six pages behind rows: until they are in front, a second there, until they are gone                           12 s
#   part two: Home at its beginning and at its end, two slow presses                                                  12 s
#   0.8 s after each of the 11 quick commands                                                                          9 s
#   part three: nine looks, twice the five seconds of a search, Home, ten commands with keys                          49 s
# The 3.2 s are not measured: nobody has run this yet. One row more costs 3.5 s, one with a dialog 7 s.

xml=/data/local/tmp/walk.xml; odd=0
echo "page | row | value before | value after | what happened" > "$out/walk.txt"
line() { echo "$screen | $1 | $2 | $3 | $4" >> "$out/walk.txt"; }   # a row, its value before and after OK, what happened
surprise() { odd=$((odd + 1)); line "$@"; shot "34-walk-surprise-$odd"; fail "$screen, $1: $4"; }   # the same, with a picture and an error
comes() { for _ in $(seq 1 15); do front | grep -q "$1" && return; sleep 0.2; done; false; }   # this page is in front, within six seconds

# Makes ten lines of what Android tells: the process of the app and how many lines its crashes have, the page in front,
# whose window that is, where the focus is (row: on a row of a page with settings, tile: on a tile of Home), the name of
# what has the focus and its value, the same two for the row below (only when the arrows can go there), the name that
# Home shows large, and the first text on the screen.
reader='
import sys, xml.etree.ElementTree as ET
facts, mark, dump = sys.stdin.read().partition("<hierarchy")
facts = facts.split()
try: nodes = list(ET.fromstring(mark + dump).iter("node"))
except ET.ParseError: nodes = []   # Android gave nothing
up = {child: node for node in nodes for child in node}
none = ET.Element("node")
def texts(node): return [n.get("text") for n in node.iter("node") if n.get("text")]
def called(node):   # the name of a row or a tile, and what it is set to
    t = texts(node)
    return [node.get("content-desc") or (t or [""])[0], t[-1] if len(t) > 1 else ""]
focus = next((n for n in nodes if n.get("focused") == "true"), none)
rows = list(up.get(focus, none))
if not up.get(focus, none).get("resource-id", "").endswith("Rows"): rows = []
below = (rows[rows.index(focus) + 1:] + [none])[0] if rows else none
if below.get("enabled") != "true": below = none   # the arrows go past a row that is switched off
where = "row" if rows else "tile" if focus.get("resource-id", "").endswith(":id/card") else "other"
large = [n.get("text") for n in nodes if n.get("resource-id", "").endswith(":id/heroName")]
answer = [" ".join(f for f in facts if f.isdigit()), next((f for f in facts if "/" in f), ""),
          nodes[0].get("package") if nodes else "", where] + called(focus) + called(below)
answer += [(large + [""])[0], (texts(nodes[0]) + [""])[0] if nodes else ""]
print("\n".join(a.replace("\n", " ") for a in answer))
'
see() {   # one look at the TV, about three seconds; once more when Android gave nothing, because the screen did not stand still
  for _ in 1 2; do
    { read -r alive; read -r act; read -r pkg; read -r where; read -r row; read -r value
      read -r below; read -r below_value; read -r large; read -r first; } < <(tv "rm -f $xml
        uiautomator dump $xml > /dev/null 2>&1
        pidof $app; logcat -b crash -d | grep -c $app
        dumpsys activity activities | grep -m1 -E 'mResumedActivity|topResumedActivity'
        cat $xml 2> /dev/null" | python3 -X utf8 -c "$reader")
    [ -n "$pkg" ] && break
  done
}

# PART ONE. A table for each page: the name of a row, what OK does there, and a note. next: the next value. page: opens
# this page of the app. dialog: asks something. more: shows the rows below. out: is not pressed, and the note says why.
# The walk takes the rows from the screen, so a table may name rows that the virtual TV does not have.
rows_lights='Lights|next
Brightness|next
Same as the TV|next
TV by time of day|out|changes the brightness of the picture of the TV itself
Colours|next
Movement|next
Strength by day|next
Strength at night|next
Smoothness|next
Timing|next
Colour samples|next
Normal TV|next
Games|next
YouTube|out|OK asks for the microphone
Exact colours in YouTube|next
Music|out|OK asks for the microphone
Netflix and films|next
Your own films|out|OK asks for the microphone
Each app|dialog
Brightness in films|next
LEDs|page|StripActivity
LED colours|page|MatchActivity
Camera|page|EyeActivity
More settings|more
Open the WLED app|out|opens another app
Home screen|next
Screen saver|out|OK asks for the microphone
Updates|next
Light range|next
Game colours|next
Sound pattern|next
Music pattern|next
Only after dark|next'
rows_settings='TV settings|out|opens the settings of the TV
Native settings|out|opens the settings of the TV
Edit home screen|out|closes this page and lets Home move its tiles, so Back does not lead to this row again
Add a website|dialog
Lights|page|LightsActivity
Set up this TV|page|SetUpActivity
At switch-on|next
Open on start|dialog
Weather|dialog
Festival look|next
Home Assistant|dialog
Apps in a row|next
Rows below|next
First row|next
Clock|next
Wallpaper|dialog
Animations|next
More effects|next
Suggestions|dialog
Look of Home|dialog
Privacy policy|dialog
About this TV|dialog
Home app|out|opens the settings of the TV
Restart*|out|opens the menu that restarts the TV'
rows_saver='Start now|page|SaverActivity
Picture|next
Sound|next
Brightness|next
Lights|next
Clock|next
Quality|next
Your own films|next
Data saver|next
Another video|next
Bookmarks|out|OK forgets the bookmarks
Starts by itself|next
In the TV?s settings|out|opens the settings of the TV'

rule() { # a table, the name of a row: sets the kind of the row and the note; new when the table does not know it
  while IFS='|' read -r pattern kind note; do [[ $2 == $pattern ]] && return; done <<< "$1"
  kind=new; note=
}
there() { [ "$alive $pkg $act $where" = "$was $app $app/$own$class row" ]; }   # the app lives as before, and a row of the page has the focus

walk() { # the class of a page, its name, its table: OK on every row from the top to the bottom
  class=$1; screen=$2; see; was=$alive; title=$row; before=$value; step=; undo=
  there || { surprise "$title" "" "" "the page is not open (in front: $act)"; return; }
  while :; do
    rule "$3" "$title"; did=nothing; what=NOTHING
    # Left for the row above when OK has changed it, the step down, and OK where the table allows it: one command.
    # ponytail: the step and OK go together, to a row that the last look showed below. If one day OK on a row shows or
    # switches on the row under it, and Left takes that away again, OK lands one row too low. Then look before each OK.
    case $kind in
      out|new) [ -z "$step" ] || { tv input keyevent $undo $step; see; };;
      *) tv input keyevent $undo $step DPAD_CENTER;;
    esac
    undo=
    case $kind in
      next|more) see;;
      page) comes "$app/$own$note" && { did=page; what="opens $note, and Back closes it"; sleep 1; tv input keyevent BACK; comes "$app/$own$class"; }
        # No look at the page behind the row: the screen saver never stands still. After Back it can stay on the screen for
        # two seconds, while Android already names this page as the one in front: so up to three looks.
        for _ in 1 2 3; do see; there && break; done;;
      dialog) see
        if [ "$pkg $act $where" = "$app $app/$own$class other" ]; then   # the same page, but the focus has left its rows
          did=dialog; what="asks \"$first\", and Back closes it"
          [ "$title" = Wallpaper ] && sleep 2 && shot 36-walk-wallpapers   # the photos of the app are copied and read at this moment
          for _ in 1 2 3; do tv input keyevent BACK; see; [ "$where" = row ] && break; done   # the first Back may only put a keyboard away
        fi;;
    esac
    there || { surprise "$title" "$before" "" "the page or the app is gone (in front: $act)"; return; }
    if [ "$row" != "$title" ]; then
      [ $kind = more ] || { surprise "$title" "$before" "" "the focus is on \"$row\" and not on this row"; return; }
      line "$title" "$before" "" "shows more rows, and the focus goes to the first of them"; title=$row; before=$value; step=; continue
    fi
    case $kind in
      out) line "$title" "$before" "$value" "left out: $note";;
      new) surprise "$title" "$before" "$value" "walk.sh does not know this row: not pressed";;
      *) [ $did = nothing ] && [ "$value" != "$before" ] && { did=next; what="the next value"; undo=DPAD_LEFT; }
        if [ $did = $kind ]; then line "$title" "$before" "$value" "$what"; else surprise "$title" "$before" "$value" "$what, but walk.sh expects: $kind"; fi;;
    esac
    if [ -n "$below" ]; then title=$below; before=$below_value; step=DPAD_DOWN; continue; fi
    tv input keyevent $undo DPAD_DOWN; undo=; see   # the look did not say which row comes next: one step down, and a look
    there || { surprise "$title" "$before" "" "after Down the page or the app is gone (in front: $act)"; return; }
    [ "$row" = "$title" ] && return   # the focus has not moved: that was the last row
    title=$row; before=$value; step=
  done
}
page LightsActivity 31-walk-lights 1 $settings DPAD_DOWN DPAD_DOWN DPAD_DOWN DPAD_CENTER; walk LightsActivity Lights "$rows_lights"
page LauncherSettingsActivity 32-walk-settings 1 $settings; walk LauncherSettingsActivity Settings "$rows_settings"
page SaverSettingsActivity 33-walk-saver 1 DPAD_UP DPAD_UP DPAD_RIGHT DPAD_CENTER; walk SaverSettingsActivity "Screen saver" "$rows_saver"

# PART TWO. First slowly from the left to the right, for the name that Home shows large for each tile: the name of a new
# video where the tile has one, else the name of the tile. Then the quick presses: r l u d are Right, Left, Up and Down,
# and all keys of a word go in one command. Each word ends with Right Left or Left Right: so its last press selects
# another tile, and Home has to show that one from its beginning. Up always comes twice, and then Down once: the first
# Up selects the button of a video where the tile has one (Left and Right would turn to other videos there), after the
# second one the focus is in the top bar in any case, and Down leads from there to the tile again. Down on a tile is not
# pressed: with more apps than fit in the first row it would go to a row below, and this file cannot know that.
screen=Home; echo "Home | keys | tile with the focus | name shown large | what happened" >> "$out/walk.txt"
go_home; key DPAD_RIGHT DPAD_LEFT; see; was=$alive; declare -A shows
while [ "$where" = tile ] && [ -z "${shows[$row]+known}" ]; do
  shows[$row]=$large; line "one slow press" "$row" "$large" "so Home shows this tile"; tv input keyevent DPAD_RIGHT; see
done
quick() { # keys as letters: sends them at once, waits 0.8 s, and Home has to show the tile that has the focus
  keys=$(echo $1 | sed 's/r/DPAD_RIGHT /g; s/l/DPAD_LEFT /g; s/u/DPAD_UP /g; s/d/DPAD_DOWN /g')
  from=$(ms); tv input keyevent $keys; took=$(($(ms) - from)); sleep 0.8; see
  if [ "$alive $act $where" = "$was $app/${own}MainActivity tile" ] && [ -n "${shows[$row]+known}" ] && [ "$large" = "${shows[$row]}" ]
  then line "$1" "$row" "$large" "$took ms"
  else surprise "$1" "$row" "$large" "$took ms, and Home is not as after a slow press on this tile (in front: $act)"; fi
}
if [ ${#shows[@]} -gt 1 ]; then
  for burst in rrlrl ruudlr lrrlrrl rruudrl llrrrrlr rlrlrlrrl lluudrrrlr rrrrrllllrl rlrruudllrlr llllllrrrrlr; do quick $burst; done
  quick rlrlrlrlrlrlrlrlrlrlrlrlrlrlrl   # 30 presses
else surprise "one slow press" "$row" "$large" "Home has no row of tiles to walk along (in front: $act)"; fi

# PART THREE. "My films" and its page "Home servers". The virtual TV has no media server in its network: after the search
# the page has to say so with the row "Look again", and OK there has to search once more. Nothing may crash on the way.
# Whether OK searched again shows in the row itself: every search builds its rows anew, so the row after it is another one.
# About 49 seconds: nine looks, and twice the five seconds of a search.
screen="My films"; echo "My films | step | what has the focus | its value | what happened" >> "$out/walk.txt"
rowview() { # the first row of the page "Home servers", as Android names it: another one after each search
  tv dumpsys activity top | sed -n '/ACTIVITY .*ServersActivity/,$p' | grep -m1 -A1 'app:id/settingsRows[ }]' | tail -1 | grep -o '{[0-9a-f]*'
}
servers() {
  go_home; see; was=$alive; old=
  for _ in 1 2 3 4 5 6 7 8; do [ "$row" = "My films" ] && break; tv input keyevent DPAD_RIGHT; see; done
  [ "$where $row" = "tile My films" ] || { surprise "the tile on Home" "$row" "" "the first row of Home has no tile \"My films\" (in front: $act)"; return; }
  tv input keyevent DPAD_CENTER
  comes "$app/${own}VideosActivity" || { surprise "OK on the tile" "" "" "the page \"My films\" did not open (in front: $(front))"; return; }
  for _ in 1 2 3; do see; [ "$row" = "Add films" ] && break; done   # the page reads its films first, and then "Add films" has the focus
  tv input keyevent DPAD_RIGHT; see   # the second tile is beside it
  [ "$row" = "Home servers" ] || { surprise "Right in My films" "$row" "$value" "the focus is not on the tile \"Home servers\""; return; }
  line "Right in My films" "$row" "$value" "the second tile has the focus"
  tv input keyevent DPAD_CENTER
  comes "$app/${own}ServersActivity" || { surprise "OK on Home servers" "" "" "its page did not open (in front: $(front))"; return; }
  for press in "the search" "OK on Look again"; do
    sleep 5; see   # the search listens for three seconds
    [ "$press" = "the search" ] && shot 35-walk-servers
    if [ "$alive $act $where $row" != "$was $app/${own}ServersActivity row Look again" ]; then
      surprise "$press" "$row" "$value" "the page does not end its search with the row \"Look again\" (in front: $act)"; return
    fi
    new=$(rowview)
    [ -n "$new" ] || { surprise "$press" "$row" "$value" "Android does not name the first row, so walk.sh cannot tell whether OK searched again"; return; }
    if [ -n "$old" ] && [ "$new" = "$old" ]; then
      surprise "$press" "$row" "$value" "OK on \"Look again\" did not search again: the row is the one from before"; return
    fi
    line "$press" "$row" "$value" "no server answered, and the page says how one shows up"
    old=$new
    [ "$press" = "the search" ] && tv input keyevent DPAD_CENTER
  done
  tv input keyevent BACK; comes "$app/${own}VideosActivity" || { surprise "Back" "" "" "Back does not lead to \"My films\" (in front: $(front))"; return; }
  tv input keyevent BACK; comes "$app/${own}MainActivity" || surprise "Back" "" "" "Back does not lead to Home (in front: $(front))"
}
servers

helper_back   # each look switched the helper off for a moment
echo "--- walk.txt"; cat "$out/walk.txt"; echo "--- end of walk.txt"
