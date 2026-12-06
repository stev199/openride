#!/usr/bin/env bash
# User-journey walk of the OpenRide app on the CI emulator (v5).
# v5 fixes: XML-unescape text matching ("Add car & start" was "Add car &amp; start"),
# go_home() presses BACK until home before tapping bottom-nav tabs,
# plus v3 fixes: BACK (keyevent 4) closes the soft keyboard — ESC did not;
# tap_text SCROLLS to bring off-screen elements into view (640px screen
# with a focused field pushes buttons below the fold);
# OTP is fetched from the DEV_MODE backend when not auto-filled.
set -uo pipefail

OUT=/tmp/walk
mkdir -p "$OUT"
STEPS=0
LOG="$OUT/walk-notes.txt"
: > "$LOG"

note() { echo "[$(date -u +%T)] $*" | tee -a "$LOG"; }

# ---------- helpers ----------

dump_ui() { adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml; }

ui_texts() { # echoes all visible texts, one per line
  python3 - <<'PY'
import re
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
seen = []
for t in re.findall(r'text="([^"]{1,80})"', xml):
    if t and t not in seen: seen.append(t)
print('\n'.join(seen))
PY
}

find_text_center() { # $1 = exact text; echoes "x y" (dumps first)
  dump_ui
  python3 - "$1" <<'PY'
import re, sys, html
want = html.unescape(sys.argv[1])
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
for m in re.finditer(r'<node[^>]*?/?>', xml):
    tag = m.group(0)
    tm = re.search(r'text="([^"]*)"', tag)
    dm = re.search(r'content-desc="([^"]*)"', tag)
    # uiautomator escapes & as &amp; — unescape before comparing
    txt = html.unescape((tm.group(1) if tm else '') or (dm.group(1) if dm else ''))
    if txt == want:
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if b:
            print((int(b.group(1)) + int(b.group(3))) // 2, (int(b.group(2)) + int(b.group(4))) // 2)
            break
PY
}

find_edittext_center() { # $1 = 0-based index
  dump_ui
  python3 - "${1:-0}" <<'PY'
import re, sys
idx = int(sys.argv[1])
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
n = 0
for m in re.finditer(r'<node[^>]*class="android.widget.EditText"[^>]*>', xml):
    if n == idx:
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', m.group(0))
        if b:
            print((int(b.group(1)) + int(b.group(3))) // 2, (int(b.group(2)) + int(b.group(4))) // 2)
        break
    n += 1
PY
}

is_clickable_compat() { # unused in v4 (kept for reference)
  dump_ui
  python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
for m in re.finditer(r'<node[^>]*?/?>', xml):
    tag = m.group(0)
    tm = re.search(r'text="([^"]*)"', tag)
    if tm and tm.group(1) == want:
        c = re.search(r'clickable="([^"]*)"', tag)
        print(c.group(1) if c else 'false')
        break
PY
}

find_switch_center() {
  dump_ui
  python3 - <<'PY'
import re
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
for m in re.finditer(r'<node[^>]*class="android.widget.Switch"[^>]*>', xml):
    b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', m.group(0))
    if b:
        print((int(b.group(1)) + int(b.group(3))) // 2, (int(b.group(2)) + int(b.group(4))) // 2)
        break
PY
}

# v4: is_clickable removed — Compose buttons put clickable on the parent node,
# never on the Text node, so it always returned false (false "BUG" alarms).
# OTP: use the AUTO-FILLED code if present; fetching a new one invalidates it.
# To type a fresh OTP, clear the field with DEL keyevents first.
tap_text() { # $1 = text, $2 = wait-after (default 2)
  local text="$1" wait="${2:-2}" x y scrolled=0
  for i in 1 2 3; do
    read -r x y <<< "$(find_text_center "$text")"
    if [ -n "${x:-}" ] && [ -n "${y:-}" ]; then
      adb shell input tap "$x" "$y"
      sleep "$wait"
      # scroll back to top for the next lookup
      adb shell input swipe 160 200 160 550 300
      sleep 1
      return 0
    fi
    # not visible: scroll down and retry
    adb shell input swipe 160 500 160 150 300
    sleep 1
    scrolled=1
  done
  [ "$scrolled" = "1" ] && { adb shell input swipe 160 500 160 550 300; sleep 1; } # scroll back up
  note "MISS: could not find text '$text' to tap"
  return 1
}

wait_text() { # $1 = text, $2 = timeout (default 15)
  local text="$1" t="${2:-15}" waited=0
  while [ "$waited" -lt "$t" ]; do
    if [ -n "$(find_text_center "$text")" ]; then return 0; fi
    sleep 2; waited=$((waited + 2))
  done
  note "TIMEOUT waiting for text '$text'"
  return 1
}

snap() {
  STEPS=$((STEPS + 1))
  adb exec-out screencap -p > "$(printf '%s/step-%02d-%s.png' "$OUT" "$STEPS" "$1")"
  dump_ui
  cp /tmp/ui.xml "$(printf '%s/step-%02d-%s.xml' "$OUT" "$STEPS" "$1")"
  note "SNAP $1"
}

page_text() {
  dump_ui
  ui_texts | paste -sd ' | ' -
}

type_into_field() { # $1=x $2=y $3=text: tap, wait IME, type, close IME with BACK
  adb shell input tap "$1" "$2"
  sleep 2
  adb shell input text "$3"
  sleep 1
  adb shell input keyevent 4    # BACK closes the soft keyboard
  sleep 1
}

# ---------- start ----------

note "=== OpenRide user walk v3 start ==="
adb shell am force-stop com.openride.app
adb shell am start -W -n com.openride.app/.MainActivity
sleep 8
snap "login"
note "LOGIN: $(page_text)"

if dump_ui && grep -q 'text="Continue"' /tmp/ui.xml; then
  note "OK: Continue present on screen (state check via presence, Compose buttons don't expose clickable on the Text node)"
fi

# type phone
read -r FX FY <<< "$(find_edittext_center 0)"
if [ -z "${FX:-}" ]; then note "FATAL: no EditText on login screen"; exit 1; fi
type_into_field "$FX" "$FY" "555010101"
snap "phone-typed"

tap_text "Continue" 4
snap "otp"
note "OTP: $(page_text)"

# OTP screen: code auto-fills in demo mode. ONLY type if the field is empty —
# fetching a fresh OTP from the backend invalidates the auto-filled one!
dump_ui
OTP_ON_SCREEN=$(python3 - <<'PY'
import re
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
m = re.search(r'text="(\d{6})"', xml)
print(m.group(1) if m else '')
PY
)
if [ -n "$OTP_ON_SCREEN" ]; then
  note "OK: OTP auto-filled on screen: $OTP_ON_SCREEN"
else
  note "OTP not auto-filled; fetching dev OTP from backend"
  OTP=$(curl -s -X POST http://localhost:3000/api/auth/request-otp -H 'Content-Type: application/json' -d '{"phone":"+213555010101"}' | python3 -c "import json,sys; print(json.load(sys.stdin).get('otp',''))" 2>/dev/null)
  if [ -n "${OTP:-}" ]; then
    note "dev otp: $OTP"
    read -r OX OY <<< "$(find_edittext_center 0)"
    [ -n "${OX:-}" ] && type_into_field "$OX" "$OY" "$OTP"
  fi
fi
tap_text "Verify" 6
snap "after-verify"
wait_text "Where are we going?" 25
snap "home"
note "HOME: $(page_text)"

# search
tap_text "Where to?" 3
snap "search"
note "SEARCH: $(page_text)"
wait_text "Airport Houari Boumediene" 20
snap "search-results"
note "SEARCH RESULTS: $(page_text)"

tap_text "Airport Houari Boumediene" 3
snap "choose-ride"
wait_text "Choose a ride" 15
note "CHOOSE RIDE: $(page_text)"

if ! tap_text "Request Economy" 5; then
  note "fallback: any Request* button"
  dump_ui
  COORD=$(python3 - <<'PY'
import re
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
for m in re.finditer(r'<node[^>]*?/?>', xml):
    t = re.search(r'text="(Request[^"]*)"', m.group(0))
    if t:
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', m.group(0))
        if b: print((int(b.group(1))+int(b.group(3)))//2, (int(b.group(2))+int(b.group(4)))//2); break
PY
)
  if [ -n "${COORD:-}" ]; then
    read -r RX RY <<< "$COORD"
    adb shell input tap "$RX" "$RY"
    sleep 5
  fi
fi
snap "ride-requested"
wait_text "Pickup PIN" 20
snap "ride-progress"
note "RIDE PROGRESS: $(page_text)"

wait_text "Trip completed" 120
snap "ride-completed"
note "RIDE COMPLETED: $(page_text)"

# after completion the app may auto-return home; Done only exists if still on the ride screen
tap_text "Done" 3
snap "back-home"

# bottom-nav tabs only exist on the home screen — press BACK until home is visible
go_home() {
  for i in 1 2 3 4 5 6; do
    if [ -n "$(find_text_center "Search destination")" ]; then return 0; fi
    adb shell input keyevent 4
    sleep 1
  done
  return 1
}

# activity
go_home
tap_text "Activity" 3
snap "activity"
wait_text "Rebook" 15
note "ACTIVITY: $(page_text)"
tap_text "Receipt" 2
snap "receipt"
note "AFTER RECEIPT: $(page_text)"

# wallet
go_home
tap_text "Wallet" 3
snap "wallet"
wait_text "Recent activity" 15
note "WALLET: $(page_text)"

tap_text "Top up" 2
snap "topup-dialog"
note "TOPUP DIALOG: $(page_text)"
read -r VX VY <<< "$(find_edittext_center 0)"
[ -n "${VX:-}" ] && type_into_field "$VX" "$VY" "DEMO1234"
snap "voucher-typed"
note "VOUCHER TYPED: $(page_text)"
tap_text "Redeem" 4
snap "after-redeem"
note "AFTER REDEEM: $(page_text)"

tap_text "Send" 2
snap "send-dialog"
note "SEND DIALOG: $(page_text)"
adb shell input keyevent 4   # close dialog via back
sleep 2

# account
go_home
tap_text "Account" 3
snap "account"
wait_text "Saved places" 15
note "ACCOUNT: $(page_text)"

tap_text "Edit" 2
snap "edit-profile"
note "EDIT PROFILE: $(page_text)"
tap_text "Save" 3
snap "after-save"
note "AFTER SAVE: $(page_text)"

# offline maps
tap_text "Offline maps" 3
snap "offline-maps"
wait_text "Download on Wi-Fi only" 10
note "OFFLINE MAPS: $(page_text)"
tap_text "‹ Back" 2

# offline network
tap_text "Offline network" 3
snap "offline-network"
note "OFFLINE NETWORK: $(page_text)"
tap_text "‹ Back" 2
snap "back-account"

# driver mode
tap_text "Become a driver" 3 || tap_text "Driver mode" 3
snap "driver-signup"
wait_text "Start earning with OpenRide" 10
note "DRIVER SIGNUP: $(page_text)"

read -r MX MY <<< "$(find_edittext_center 0)"
[ -n "${MX:-}" ] && type_into_field "$MX" "$MY" "KiaPicanto"
read -r CX CY <<< "$(find_edittext_center 1)"
[ -n "${CX:-}" ] && type_into_field "$CX" "$CY" "Red"
read -r PX PY <<< "$(find_edittext_center 2)"
[ -n "${PX:-}" ] && type_into_field "$PX" "$PY" "11122216"
snap "car-details"
note "CAR DETAILS: $(page_text)"
tap_text "Add car & start" 5
snap "driver-home"
note "DRIVER HOME: $(page_text)"

read -r SX SY <<< "$(find_switch_center)"
if [ -n "${SX:-}" ]; then
  adb shell input tap "$SX" "$SY"
  sleep 3
  note "tapped online switch"
else
  note "MISS: no Switch found on driver screen"
fi
snap "driver-online"
note "DRIVER ONLINE: $(page_text)"
tap_text "‹ Back" 2

# restart: session persistence
adb shell am force-stop com.openride.app
adb shell am start -W -n com.openride.app/.MainActivity
sleep 8
snap "restart-session"
note "AFTER RESTART: $(page_text)"

# logout
go_home
tap_text "Account" 3
tap_text "Log out" 4
snap "logged-out"
wait_text "Ride anywhere." 10
note "LOGGED OUT: $(page_text)"

note "=== walk v3 finished: $STEPS screenshots ==="
exit 0
