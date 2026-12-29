#!/usr/bin/env bash
# Puts this home screen on an Android TV over your home network, and allows it what the page "Set up this TV" asks for.
#   bash install.sh <address of the TV> [app file]                 put it on the TV, or a newer version of it
#   bash install.sh <address of the TV> [app file] --screensaver   the same, and use its screen saver
#   bash install.sh <address of the TV> --undo                     give the TV its old values back
# Without an app file it takes the one that lies next to this script. The TV's own home screen stays on the TV and stays
# switched on. How the TV was before is kept next to this script, in tv-home-before-<serial number>.txt.
[ -n "${BASH_VERSION:-}" ] || exec bash "$0" "$@"
set -uo pipefail
export LC_ALL=C

app=com.gathin.tvhome
helper=$app/.HomeKeyService listener=$app/$app.GuardRevival saver=$app/.LofiDream
settings="enabled_accessibility_services accessibility_enabled enabled_notification_listeners screensaver_components screensaver_enabled"
starts="AUTO_START APP_AUTO_START"   # TCL only: may an app start by itself after a restart. Other TVs do not know these.

tell() { printf '\n'; printf '%s\n' "$@"; }
die() { tell "$@" >&2; exit 1; }
usage() { sed -n '2,7s/^# \{0,1\}//p' "$0"; exit "$1"; }

# ---- talking to the TV ------------------------------------------------------------------------------

# Runs a command on the TV. What comes back is only text: no control characters, and nothing in it is ever run.
tv() { adb -s "$address" shell "$1" </dev/null 2>/dev/null | tr -cd '\n[:print:]'; }

# A value for the TV's shell, in single quotes whatever is in it.
quote() { printf "'%s'" "$(printf %s "$1" | sed "s/'/'\\\\''/g")"; }

# One of the TV's settings, "null" when it has none. The dot shows that the whole answer has arrived: a list that got
# lost on the way must not be mistaken for an empty one.
value() {
  local answer
  answer=$(tv "settings get secure $1 && echo .") || return 1
  case $answer in *$'\n.') printf %s "${answer%$'\n.'}" | tr -d '\n' ;; *) return 1 ;; esac
}

put() {
  if [ "$2" = null ]; then tv "settings delete secure $1"; else tv "settings put secure $1 $(quote "$2")"; fi >/dev/null
}

# A list with every part written the long way, a/a.B for a/.B, because the TV uses both; with a colon at both ends.
long() { printf ':%s:' "$1" | sed 's#:\([^:/]*\)/\.#:\1/\1.#g'; }

# has <list> <class of this app>
has() { case $(long "$1") in *":$app/$app.$2:"*) ;; *) return 1 ;; esac; }

# without <list> <what to leave out, a list too>. The other parts stay as they are written.
without() {
  local rest=$1: out='' one this leave
  leave=$(long "$2")
  [ "$1" != null ] || rest=''
  while [ -n "$rest" ]; do
    one=${rest%%:*} rest=${rest#*:}
    this=$(long "$one")
    case $leave in *"$this"*) ;; *) [ -z "$one" ] || out=$out${out:+:}$one ;; esac
  done
  printf %s "$out"
}

# The TV lets a new computer in only after somebody has said yes on its screen.
reach() {
  local state asked='' tries=0 silent=0
  echo "Looking for the TV at $address ..."
  adb start-server </dev/null >/dev/null 2>&1
  while [ $tries -lt 45 ] && [ $silent -lt 3 ]; do
    adb connect "$address" </dev/null >/dev/null 2>&1
    state=$(adb -s "$address" get-state </dev/null 2>&1)
    case $state in
      device) return ;;
      *unauthorized* | *authorizing*)
        silent=0
        [ -n "$asked" ] || tell "The TV now shows a question: \"Allow USB debugging?\"" \
          "It asks whether this computer may change things on the TV. Take the remote, tick \"Always allow from this" \
          "computer\", then choose \"Allow\" or \"OK\". Waiting for you ..."
        asked=1 ;;
      *) silent=$((silent + 1)) ;;
    esac
    tries=$((tries + 1))
    sleep 2
  done
  [ -z "$asked" ] || die "The question on the TV was not answered. Start this again and answer it with the remote." \
    "No question on the screen? Switch the TV off and on, then start this again."
  die "The TV does not answer. Please check:" \
    "1. The TV is on, and it is in the same network (Wi-Fi) as this computer." \
    "2. The address is right. You find it in the settings of the TV, under Network & Internet, on the page of your network." \
    "3. The TV lets a computer in. In its settings under System (or Device Preferences), About, press OK seven times on" \
    "   \"Build\". Go one page back, open \"Developer options\" and switch on \"USB debugging\"." \
    "4. Some TVs need \"Wireless debugging\" too. INSTALL.md shows how: \"If the script does not find the TV\"."
}

# ---- how the TV is now ------------------------------------------------------------------------------

# Which of the rights the app has.
granted() {
  local dump right
  dump=$(tv "dumpsys package $app")
  for right in $rights; do case $dump in *"android.permission.$right: granted=true"*) printf '%s ' "$right" ;; esac; done
}

starting() {
  local op
  for op in $starts; do case $(tv "cmd appops get $app $op") in *"$op: allow"*) printf '%s ' "$op" ;; esac; done
}

# Written once, before anything is changed. A second run would only see its own changes, so it leaves the file alone.
remember() {
  local name now
  if [ -e "$before" ]; then echo "How the TV was before is already kept in $before"; return; fi
  if (
    echo "# How this TV was before the home screen came. To put it back: bash install.sh <address of the TV> --undo"
    for name in $settings; do now=$(value "$name") || exit 1; printf '%s=%s\n' "$name" "$now"; done
    printf 'rights=%s\nstarts=%s\n' "$(granted)" "$(starting)"
    value accessibility_enabled >/dev/null   # still there, so the last two lines are true as well
  ) > "$before.new" && mv "$before.new" "$before"; then
    echo "How the TV was before is kept in $before"
  else
    rm -f "$before.new"
    die "The old values of the TV could not be kept in $before" \
      "Nothing was changed. Does the TV still answer, and may you write in that folder?"
  fi
}

saved() { sed -n "s/^$1=//p" "$before" | head -n 1; }

# ---- installing -------------------------------------------------------------------------------------

worked='' refused=''
report() { if [ "$1" = yes ]; then worked="$worked  $2"$'\n'; else refused="$refused  $2"$'\n'; fi; }

install() {
  local answer list others right op name have tries
  echo "Installing. This can take a minute. If the TV asks something, answer with the remote."
  answer=$(adb -s "$address" install -r "$file" </dev/null 2>&1 | tr -cd '\n[:print:]')
  case $answer in
    *Success*) report yes "The app is on the TV" ;;
    *UPDATE_INCOMPATIBLE*) die "This app is on the TV already, but it comes from somebody else." \
      "Remove that one first (TV settings, Apps, Home, Uninstall), then start this again." ;;
    *VERSION_DOWNGRADE*) die "The TV already has a newer version of this app. Nothing was changed." ;;
    *INSUFFICIENT_STORAGE*) die "The TV has not enough free memory. Remove an app that nobody uses, then start this again." ;;
    *) die "The TV did not take the app. It says:" "$answer" ;;
  esac
  tv "pm enable --user 0 $app" >/dev/null
  for right in $rights; do tv "pm grant $app android.permission.$right" >/dev/null; done
  for op in $starts; do tv "cmd appops set $app $op allow" >/dev/null; done
  tv "appops write-settings" >/dev/null   # or a TCL forgets it at the next restart

  # The app alone, and not "as the home": Google TV would then no longer open apps with the buttons of the remote.
  case $(tv "am start -W -n $app/.MainActivity") in *'Status: ok'*) have=yes ;; *) have=no ;; esac
  report $have "It is open on the TV"

  # Before the helper: it only asks what is playing when it starts, and only when that is allowed by then.
  if [ "$sdk" -ge 27 ]; then
    tv "cmd notification allow_listener $listener" >/dev/null
  else
    list=$(value enabled_notification_listeners) || die "The TV stopped answering. Start this again."
    others=$(without "$list" "$listener")
    put enabled_notification_listeners "$others${others:+:}$listener"
  fi

  # The helpers of other apps stay. Android starts one only when the list changes, and the installation has just stopped
  # ours: so it goes out of the list first and then in again.
  list=$(value enabled_accessibility_services) || die "The TV stopped answering. Start this again."
  others=$(without "$list" "$helper")
  if has "$list" HomeKeyService; then put enabled_accessibility_services "$others"; sleep 1; fi
  put enabled_accessibility_services "$others${others:+:}$helper"
  put accessibility_enabled 1

  if [ -n "$screensaver" ]; then
    case $(tv "dumpsys package $app") in
      *"$saver"*) put screensaver_components "$saver"; put screensaver_enabled 1 ;;
      *) echo "This version of the app has no screen saver." ;;
    esac
  fi

  # What the TV really has now: some accept everything and do nothing, and some need a moment.
  tries=0
  until { has "$(value enabled_notification_listeners)" GuardRevival && [ $tries -ge 2 ]; } || [ $tries -ge 5 ]; do
    sleep 1
    tries=$((tries + 1))
  done
  has "$(value enabled_accessibility_services)" HomeKeyService && [ "$(value accessibility_enabled)" = 1 ] && have=yes || have=no
  report $have "Home button (the helper for the remote)"
  has "$(value enabled_notification_listeners)" GuardRevival && have=yes || have=no
  report $have "What is playing (for the lights and the suggestions)"
  answer=" $(granted)"
  for right in $rights; do
    case $right in
      READ_TV_LISTINGS) name="Suggestions from your apps" ;;
      WRITE_EXTERNAL_STORAGE) name="Adding films from a phone" ;;
      *) name="Your own films" ;;
    esac
    case $answer in *" $right "*) have=yes ;; *) have=no ;; esac
    report $have "$name"
  done
  if [ -n "$screensaver" ]; then
    has "$(value screensaver_components)" LofiDream && have=yes || have=no
    report $have "Screen saver"
  fi

  tell "This worked:"
  printf %s "$worked"
  if [ -n "$refused" ]; then
    tell "The TV refused this:"
    printf %s "$refused"
    echo "The home screen works without it. Start this script once more, or do it on the TV: on the page \"Set up this TV\"."
  fi
  tell "Now press Home on the remote: the new home screen comes. If it is still the old one, open the new one there like" \
    "any other app (its name is Home), then Home screen settings, Set up this TV, and do step 1." \
    "You can switch \"USB debugging\" off on the TV again. To go back, switch it on and type:" \
    "    bash install.sh ${address%:5555} --undo"
  [ "${address##*:}" = 5555 ] || echo "The same goes for \"Wireless debugging\". It has another port then: use that one."
}

# ---- and back ---------------------------------------------------------------------------------------

# back <setting> <old value>
back() {
  put "$1" "$2"
  [ "$(value "$1")" = "$2" ] || echo "The TV refused to put this back: $1=$2"
}

undo() {
  local name now was added right op
  [ -f "$before" ] || die "There is no file $before" "Without it the old values are not known, so nothing was changed." \
    "On the TV itself: Settings, Accessibility switches the helper off, and Settings, Apps removes the app."
  for name in $settings rights starts; do
    grep -q "^$name=" "$before" || die "The file $before is not complete, \"$name\" is missing. Nothing was changed."
  done

  # The rights first, or the app could put its helper back.
  was=" $(saved rights) $(saved starts) "
  for right in $rights; do case $was in *" $right "*) ;; *) tv "pm revoke $app android.permission.$right" >/dev/null ;; esac; done
  for op in $starts; do case $was in *" $op "*) ;; *) tv "cmd appops set $app $op default" >/dev/null ;; esac; done
  tv "appops write-settings" >/dev/null

  # What somebody has switched on since then is not ours to switch off.
  now=$(value enabled_accessibility_services) || die "The TV stopped answering. Start this again."
  was=$(saved enabled_accessibility_services)
  added=$(without "$now" "$was:$helper")
  if [ -z "$added" ]; then
    back enabled_accessibility_services "$was"
    back accessibility_enabled "$(saved accessibility_enabled)"
  else
    was=$(without "$was" '')
    back enabled_accessibility_services "$was${was:+:}$added"
    echo "Still on, because it was switched on later: $added"
  fi

  was=$(saved enabled_notification_listeners)
  if has "$was" GuardRevival; then :
  elif [ "$sdk" -ge 27 ]; then tv "cmd notification disallow_listener $listener" >/dev/null
  else
    now=$(value enabled_notification_listeners) || die "The TV stopped answering. Start this again."
    now=$(without "$now" "$listener")
    back enabled_notification_listeners "${now:-$was}"
  fi

  # Only while it is ours: somebody may have chosen another one meanwhile.
  now=$(value screensaver_components) || die "The TV stopped answering. Start this again."
  case $now in "$app"/*)
    back screensaver_components "$(saved screensaver_components)"
    back screensaver_enabled "$(saved screensaver_enabled)" ;;
  esac

  tell "The TV has its old values back." \
    "Did you choose this home screen in step 1 of \"Set up this TV\"? Then open that step again and choose the old one." \
    "The app itself is still on the TV. To remove it: TV settings, Apps, Home, Uninstall." \
    "Or on this computer: adb -s $address uninstall $app"
}

# ---- start ------------------------------------------------------------------------------------------

undo='' screensaver='' address='' file=''
for word in "$@"; do
  case $word in
    --undo) undo=1 ;;
    --screensaver) screensaver=1 ;;
    -h | --help) usage 0 ;;
    -*) echo "What is $word?" >&2; usage 1 >&2 ;;
    *) if [ -z "$address" ]; then address=$word; elif [ -z "$file" ]; then file=$word; else usage 1 >&2; fi ;;
  esac
done
[ -n "$address" ] || usage 1 >&2
case $address in *[!A-Za-z0-9.:_-]*) die "This is not the address of a TV: $address" "An address looks like this: 192.0.2.10" ;; esac
case $address in *:*) ;; *) address=$address:5555 ;; esac

here=$(cd "$(dirname "$0")" && pwd) || exit 1
if [ -z "$undo" ]; then
  if [ -z "$file" ]; then
    set -- "$here"/*.apk
    [ $# = 1 ] && [ -f "$1" ] || die "Which app file? Put one file that ends in .apk next to this script, or name it after the address."
    file=$1
  fi
  [ -f "$file" ] || die "There is no file $file"
fi

command -v adb >/dev/null || die "This needs the program \"adb\". It is free and comes from Google." \
  "On a Mac:            brew install android-platform-tools" \
  "On Ubuntu or Debian: sudo apt install adb" \
  "Or from this page:   https://developer.android.com/tools/releases/platform-tools"

reach
sdk=$(tv 'getprop ro.build.version.sdk' | tr -cd 0-9)
model=$(tv 'getprop ro.product.model' | tr -d '\n')
[ -n "$sdk" ] || die "The TV stopped answering. Nothing was changed."
case $(tv 'pm list features') in
  *android.software.leanback* | *android.hardware.type.television*) ;;
  *) die "This is no Android TV or Google TV: ${model:-unknown}. Nothing was changed." ;;
esac
[ "$sdk" -ge 26 ] || die "${model:-This TV} has Android $(tv 'getprop ro.build.version.release' | tr -d '\n')." \
  "The app needs Android 8 or newer. Nothing was changed."
echo "Found: ${model:-a TV}"

rights="READ_TV_LISTINGS"
if [ "$sdk" -ge 33 ]; then rights="$rights READ_MEDIA_VIDEO"
elif [ "$sdk" -ge 30 ]; then rights="$rights READ_EXTERNAL_STORAGE"
else rights="$rights READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE"; fi

serial=$(tv 'getprop ro.serialno' | tr -cd 'A-Za-z0-9._-')
[ -n "$serial" ] || serial=$(tv 'settings get secure android_id' | tr -cd 'A-Za-z0-9')
before=$here/tv-home-before-${serial:-${address%:*}}.txt

if [ -n "$undo" ]; then undo; else remember; install; fi
