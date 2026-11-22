#!/usr/bin/env bash
# Smoke test on a tablet emulator (CI): install the release APK, walk the catalogue,
# switch the kiosk mode on and off, load content from the tablet's folder, check the
# phone layout, and take real screenshots on the way.
set -euo pipefail
APK=${1:-out/TabletCatalog.apk}
OUT=${2:-shots}
PKG=ru.nnk.tabletcatalog
ACT="$PKG/.MainActivity"
mkdir -p "$OUT"

dump_raw() {
  for _ in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1 && return 0
    sleep 1
  done
  echo "uiautomator dump failed"
}
# A slow CI emulator now and then shows "<system app> isn't responding" over everything: wait it out.
dump() {
  dump_raw
  for _ in 1 2 3; do
    grep -q "responding" "$OUT/ui.xml" || return 0
    echo "ANR dialog on screen: pressing Wait"
    local b
    b=$(grep -o '<node [^>]*text="Wait"[^>]*>' "$OUT/ui.xml" | head -1 | grep -o '[0-9][0-9]*' | tail -4 | tr '\n' ' ')
    if [ -n "$b" ]; then set -- $b; adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 )); else adb shell input keyevent KEYCODE_BACK; fi
    sleep 3
    dump_raw
  done
}
shot() { sleep 1; adb exec-out screencap -p > "$OUT/$1.png"; dump; cp "$OUT/ui.xml" "$OUT/$1.xml" || true; echo "screenshot $1"; }
has() { grep -q "$1" "$OUT/ui.xml"; }
must() { dump; has "$1" || { echo "FAIL: «$1» not on screen ($2)"; exit 1; }; }
mustnt() { dump; if has "$1"; then echo "FAIL: «$1» still on screen ($2)"; exit 1; fi; }

# Bounds "x1 y1 x2 y2" of the first node whose text, content-desc or resource-id matches.
bounds() {
  dump
  # An exact match first («Обеденные столы» the tile, not «Обеденные столы, стулья…» the description).
  local node
  # (|| true: with pipefail a grep that finds nothing would end the script without a word.)
  node=$(grep -o "<node [^>]*\(text\|content-desc\|resource-id\)=\"$1\"[^>]*>" "$OUT/ui.xml" | head -1 || true)
  [ -n "$node" ] || node=$(grep -o "<node [^>]*\(text\|content-desc\|resource-id\)=\"[^\"]*$1[^\"]*\"[^>]*>" "$OUT/ui.xml" | head -1 || true)
  echo "$node" | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | grep -o '[0-9]*' | tr '\n' ' ' || true
}
tap() {
  local b; b=$(bounds "$1")
  [ -n "$b" ] || { echo "FAIL: nothing to tap with «$1»"; exit 1; }
  set -- $b
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}
hold() {
  local b; b=$(bounds "$1")
  [ -n "$b" ] || { echo "FAIL: nothing to hold with «$1»"; exit 1; }
  set -- $b
  local x=$(( ($1 + $3) / 2 )) y=$(( ($2 + $4) / 2 ))
  adb shell input swipe $x $y $x $y 3800
  sleep 2
}
lock_state() { adb shell dumpsys activity activities | grep -o "mLockTaskModeState=[A-Z_]*" | head -1 | cut -d= -f2 || true; }
top_activity() { adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | head -1 || true; }
open_admin() {
  hold "logo"
  must "Служебный вход" "PIN prompt"
  adb shell input text 1234
  sleep 1
  tap "pin-ok"
  must "Служебное меню" "service menu after the PIN"
}

# Let the freshly booted emulator settle (the launcher is slow to start on CI).
sleep 25
adb shell settings put global hide_error_dialogs 1 || true
adb logcat -c
adb install -r "$APK"
# Landscape, as the tablet stands in a showroom.
adb shell settings put system accelerometer_rotation 0
adb shell settings put system user_rotation 0
# A dedicated showroom tablet: the app becomes device owner (fresh emulator, no accounts).
adb shell dpm set-device-owner "$PKG/.kiosk.KioskAdminReceiver"

adb shell am start -W -n "$ACT"
sleep 6

# 1. Catalogue: home → section → subsection → item card with gallery.
shot 1-home
must "Гостиная" "home sections"
must "Кабинет" "home sections"
tap "Столовая"
shot 2-section
must "Обеденные столы" "section screen"
tap "Обеденные столы"
shot 3-subsection
must "Ладога" "subsection screen"
must "96 000" "price on a tile"
tap "Ладога"
shot 4-item
must "Характеристики" "item card"
must "1800 × 900 × 750" "specs"

# Swipe the gallery to the walnut photo, then open it full screen.
set -- $(bounds "gallery")
gx1=$1 gy1=$2 gx2=$3 gy2=$4
gy=$(( (gy1 + gy2) / 2 ))
adb shell input swipe $(( gx2 - 60 )) $gy $(( gx1 + 60 )) $gy 300
sleep 2
shot 5-item-photo-2
adb shell input tap $(( (gx1 + gx2) / 2 )) $gy
sleep 2
shot 6-fullscreen
must "2 / 4" "full-screen gallery on the second photo"
tap "close"
mustnt "2 / 4" "full-screen gallery closed"

must "Обеденные столы" "breadcrumbs on the item card"
# Next item: the buttons are at the end of the text column, scroll it first.
for _ in 1 2 3; do
  adb shell input swipe 1900 1300 1900 400 400
  sleep 1
done
tap "Круг"
must "1100 мм" "next item"
shot 7-item-next

# 2. Kiosk: hidden PIN entry on the logo, then full lock task as device owner.
open_admin
shot 8-service-menu
tap "30 с"
# Android explains full screen once per device ("Viewing full screen… Got it"); staff tap it on the
# first start. Here it is marked as seen, so the hint does not cover the screenshots.
adb shell settings put secure immersive_mode_confirmations confirmed
tap "kiosk-on"
sleep 3
state=$(lock_state)
echo "lock task state: $state"
[ "$state" = "LOCKED" ] || { echo "FAIL: lock task not active"; exit 1; }
shot 9-kiosk

adb shell input keyevent KEYCODE_HOME
sleep 2
top_activity
top_activity | grep -q "$PKG" || { echo "FAIL: Home left the kiosk"; exit 1; }

# Idle: a visitor leaves the catalogue on an item card; after 30 s it is back at home.
tap "logo"
must "Спальня" "home after a tap on the logo"
tap "Спальня"
tap "Кровати"
tap "Тишина"
must "Характеристики" "item before idle"
sleep 36
must "Гостиная" "home after idle"
mustnt "Характеристики" "item after idle"
shot 10-after-idle

# The tablet reboots (a power cut overnight): the catalogue comes up instead of the launcher
# and locks itself again. (am force-stop is no test here: a device owner in lock task survives it.)
adb reboot
adb wait-for-device
for _ in $(seq 1 90); do
  [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
sleep 25
top_activity
top_activity | grep -q "$PKG" || { echo "FAIL: after a reboot the catalogue is not on screen"; exit 1; }
state=$(lock_state)
echo "lock task state after reboot: $state"
[ "$state" = "LOCKED" ] || { echo "FAIL: kiosk did not re-lock after a reboot"; exit 1; }
shot 10b-after-reboot

# A wrong PIN is refused.
hold "logo"
adb shell input text 0000
sleep 1
tap "pin-ok"
must "Неверный PIN" "wrong PIN message"
shot 11-wrong-pin
tap "Отмена"

# Exit the kiosk with the PIN.
open_admin
tap "kiosk-off"
sleep 3
state=$(lock_state)
echo "lock task state after exit: $state"
[ "$state" = "NONE" ] || { echo "FAIL: kiosk did not unlock"; exit 1; }
# Switching the kiosk off gives the tablet its lock screen back; since the reboot nobody has
# unlocked it, so the swipe screen comes up now (staff swipe it away). The catalogue is under it.
sleep 2
adb shell wm dismiss-keyguard || adb shell input keyevent KEYCODE_MENU
sleep 3
must "Гостиная" "the catalogue stays on screen after the kiosk is off"
shot 11b-kiosk-off

# 3. Content from the tablet's folder, without a new build.
DIR=/sdcard/Android/data/$PKG/files/catalog
adb shell ls "$DIR" || true
cp -r app/src/main/assets/catalog "$OUT/device-catalog"
sed -i 's/Делаем в своей мастерской/Новая коллекция уже в салоне/' "$OUT/device-catalog/catalog.json"
adb shell mkdir -p "$DIR/images" || true
adb push "$OUT/device-catalog/catalog.json" "$DIR/catalog.json" >/dev/null
adb push "$OUT"/device-catalog/images/*.jpg "$DIR/images/" >/dev/null
adb shell ls -la "$DIR" || true
# Staff press «Перечитать контент» in the service menu (a device owner app can't be force-stopped).
reload_content() {
  open_admin
  tap "Перечитать контент"
  sleep 3
}
reload_content
tap "service-close"
dump
if ! has "Новая коллекция уже в салоне"; then
  adb logcat -d -s Catalog | tail -5
  open_admin
  shot 99-content-diagnostics
  echo "FAIL: content from the tablet folder not shown"
  exit 1
fi
shot 12-device-content
# A broken file there: the built-in content stays, the service menu says what is wrong.
echo '{ "company": ' > "$OUT/broken.json"
adb push "$OUT/broken.json" "$DIR/catalog.json" >/dev/null
reload_content
must "Файл на планшете не принят" "service menu lists the broken file"
shot 13-broken-device-file
tap "service-close"
must "Делаем в своей мастерской" "built-in content after a broken file"
adb shell rm -rf "$DIR" || true

# 4. Phone layout on the same build (the window resizes, the app follows without a restart).
adb shell wm size 1080x2400
adb shell wm density 420
sleep 4
tap "logo"
shot 14-phone-home
tap "Гостиная"
tap "Стеллажи"
tap "Ритм"
must "Характеристики" "phone item card"
shot 15-phone-item
adb shell wm size reset
adb shell wm density reset

adb logcat -d > "$OUT/logcat.txt"
if grep -E "FATAL EXCEPTION" -A20 "$OUT/logcat.txt"; then echo "FAIL: crash"; exit 1; fi
grep -E "Kiosk|AndroidRuntime" "$OUT/logcat.txt" | tail -20 || true
rm -f "$OUT/ui.xml"
echo "SMOKE OK"
