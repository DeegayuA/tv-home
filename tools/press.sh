#!/usr/bin/env bash
# Presses a button the way a real remote does: bash tools/press.sh home [milliseconds it is held]
# Android's own tool "hid" plugs in a virtual remote for a moment. "input keyevent" is no test for the Home button: it
# goes past the helper that takes it. With several devices, name the TV in ANDROID_SERIAL.
# The id 4660/22136 belongs to nobody, so the general key table is used. Some TVs have their own table for 1/1.
set -eu
case "${1:-}" in   # usages of a HID consumer control, low byte first
  home) usage=35,2 ;; up) usage=66,0 ;; volume-up) usage=233,0 ;; volume-down) usage=234,0 ;; info) usage=96,0 ;;
  *) echo "home, up, info, volume-up or volume-down"; exit 1 ;;
esac
file=$(mktemp)
cat > "$file" <<X
{"id":1,"command":"register","name":"Test remote","vid":4660,"pid":22136,"bus":"bluetooth","descriptor":[5,12,9,1,161,1,133,1,21,0,38,255,3,25,0,42,255,3,117,16,149,1,129,0,192]}
{"id":1,"command":"delay","duration":1500}
{"id":1,"command":"report","report":[1,$usage]}
{"id":1,"command":"delay","duration":${2:-100}}
{"id":1,"command":"report","report":[1,0,0]}
{"id":1,"command":"delay","duration":300}
X
adb push "$file" /data/local/tmp/press.json > /dev/null 2>&1
adb shell "hid /data/local/tmp/press.json; rm /data/local/tmp/press.json" </dev/null
rm "$file"
