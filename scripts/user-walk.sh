#!/usr/bin/env bash
# User-journey walk of the OpenRide app on the CI emulator.
# Taps elements BY VISIBLE TEXT (uiautomator dump) instead of blind coordinates,
# screenshots every step, and records what it found. Runs inside the
# emulator-runner `script:` block (single-line commands are executed by sh -c,
# so this file is pulled into the repo and executed via bash).
set -uo pipefail

OUT=/tmp/walk
mkdir -p "$OUT"
STEPS=0
LOG="$OUT/walk-notes.txt"
: > "$LOG"

note() { echo "[$(date -u +%T)] $*" | tee -a "$LOG"; }

# ---------- helpers ----------

# dump the UI hierarchy and extract the center of the first node whose text/content-desc matches
find_text_center() { # $1 = text to find (exact), echoes "x y" or nothing
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
  python3 - "$1" <<'PY'
import re, sys
want = sys.argv[1]
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
# match text= or content-desc= attributes on node elements
for m in re.finditer(r'<node[^>]*?/?>', xml):
    tag = m.group(0)
    tm = re.search(r'text="([^"]*)"', tag)
    dm = re.search(r'content-desc="([^"]*)"', tag)
    txt = (tm.group(1) if tm else '') or (dm.group(1) if dm else '')
    if txt == want:
        b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
        if b:
            x = (int(b.group(1)) + int(b.group(3))) // 2
            y = (int(b.group(2)) + int(b.group(4))) // 2
            print(x, y)
            break
PY
}

# tap the node with the given exact visible text; retry briefly; return 0 on success
tap_text() { # $1 = text, $2 = wait-after-seconds (default 2)
  local text="$1" wait="${2:-2}" x y
  for i in 1 2 3 4 5; do
    read -r x y <<< "$(find_text_center "$text")"
    if [ -n "${x:-}" ] && [ -n "${y:-}" ]; then
      adb shell input tap "$x" "$y"
      sleep "$wait"
      return 0
    fi
    sleep 1
  done
  note "MISS: could not find text '$text' to tap"
  return 1
}

# wait until text appears anywhere on screen
wait_text() { # $1 = text, $2 = timeout-seconds (default 15)
  local text="$1" t="${2:-15}" waited=0
  while [ "$waited" -lt "$t" ]; do
    if [ -n "$(find_text_center "$text")" ]; then return 0; fi
    sleep 2; waited=$((waited + 2))
  done
  note "TIMEOUT waiting for text '$text'"
  return 1
}

snap() { # $1 = step name
  STEPS=$((STEPS + 1))
  local f
  f=$(printf '%s/step-%02d-%s.png' "$OUT" "$STEPS" "$1")
  adb exec-out screencap -p > "$f"
  # also keep the matching ui dump for cross-checking
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > "$(printf '%s/step-%02d-%s.xml' "$OUT" "$STEPS" "$1")"
  note "SNAP $1"
}

page_text() { # dump all visible texts (for the log)
  adb exec-out uiautomator dump /dev/tty 2>/dev/null > /tmp/ui.xml
  python3 - <<'PY'
import re
xml = open('/tmp/ui.xml', encoding='utf-8', errors='replace').read()
texts = re.findall(r'text="([^"]{1,60})"', xml)
seen = []
for t in texts:
    if t and t not in seen: seen.append(t)
print(' | '.join(seen[:40]))
PY
}

# ---------- start ----------

note "=== OpenRide user walk start ==="
adb shell am force-stop com.openride.app
adb shell am start -W -n com.openride.app/.MainActivity
sleep 8
snap "01-login"

# --- login screen checks ---
note "LOGIN SCREEN: $(page_text)"

# 02: tap Continue with empty phone (disabled button behaviour)
if tap_text "Continue" 2; then
  note "Continue WAS tappable with empty phone number"
  snap "02-continue-empty-phone"
else
  note "Continue disabled with empty phone (expected)"
fi

# 03: type phone number and Continue
adb shell input tap 160 470   # phone field (fallback if tag lookup fails)
sleep 1
adb shell input text "555010101"
sleep 1
snap "03-phone-typed"
tap_text "Continue" 3
snap "04-otp-screen"
note "OTP SCREEN: $(page_text)"

# 04: OTP — dev mode auto-fills; tap Verify
tap_text "Verify" 4
snap "05-after-verify"
wait_text "Where are we going?" 20
snap "06-home"
note "HOME: $(page_text)"

# --- home checks ---
note "HOME drivers-nearby line: $(page_text | grep -o 'drivers nearby' || echo 'MISSING')"

# 07: open search (Where to? row)
tap_text "Where to?" 3
snap "07-search"
note "SEARCH: $(page_text)"
wait_text "Airport Houari Boumediene" 15
snap "08-search-results"
note "SEARCH RESULTS: $(page_text)"

# 08: tap the Airport result
tap_text "Airport Houari Boumediene" 3
snap "09-choose-ride"
wait_text "Choose a ride" 10
note "CHOOSE RIDE: $(page_text)"

# 09: request the ride (Economy)
tap_text "Request Economy" 5
snap "10-ride-requested"
wait_text "Pickup PIN" 15
snap "11-ride-progress"
note "RIDE PROGRESS: $(page_text)"

# 10: wait for the bot driver simulation to complete the ride (RIDE_SPEED_MS=3000)
wait_text "Trip completed" 90
snap "12-ride-completed"
note "RIDE COMPLETED: $(page_text)"

# 11: back home
tap_text "Done" 3
snap "13-back-home"

# --- activity ---
tap_text "Activity" 3
snap "14-activity"
wait_text "Rebook" 15
note "ACTIVITY: $(page_text)"

# 12: receipt toast
tap_text "Receipt" 2
snap "15-receipt-toast"
note "AFTER RECEIPT: $(page_text)"

# --- wallet ---
tap_text "Wallet" 3
snap "16-wallet"
wait_text "Recent activity" 15
note "WALLET: $(page_text)"

# 13: top-up dialog
tap_text "Top up" 2
snap "17-topup-dialog"
note "TOPUP DIALOG: $(page_text)"

# 14: type voucher and redeem
tap_text "e.g. WELCOME" 1 || true
adb shell input text "DEMO1234"
sleep 1
snap "18-voucher-typed"
tap_text "Redeem" 3
snap "19-after-redeem"
note "AFTER REDEEM: $(page_text)"

# 15: send points dialog (uses wallet PIN 4821)
tap_text "Send" 2
snap "20-send-dialog"
note "SEND DIALOG: $(page_text)"

# --- account ---
tap_text "Account" 3
snap "21-account"
wait_text "Saved places" 15
note "ACCOUNT: $(page_text)"

# 16: edit profile name
tap_text "Edit" 2
snap "22-edit-profile"
note "EDIT PROFILE: $(page_text)"
tap_text "Save" 2
snap "23-after-save"

# 17: offline maps
tap_text "Offline maps" 3
snap "24-offline-maps"
wait_text "Download on Wi-Fi only" 10
note "OFFLINE MAPS: $(page_text)"
tap_text "‹ Back" 2

# 18: offline network
tap_text "Offline network" 3
snap "25-offline-network"
note "OFFLINE NETWORK: $(page_text)"
tap_text "‹ Back" 2
snap "26-back-account"

# 19: become a driver flow
tap_text "Become a driver" 2 || tap_text "Driver mode" 2
snap "27-driver-signup"
wait_text "Start earning with OpenRide" 10
note "DRIVER SIGNUP: $(page_text)"

# fill car details
tap_text "Car model (Toyota Corolla)" 1 || true
adb shell input text "KiaPicanto"
tap_text "Color (White)" 1 || true
adb shell input text "Red"
tap_text "Plate (123 456 16)" 1 || true
adb shell input text "11122216"
snap "28-car-details"
tap_text "Add car & start" 4
snap "29-driver-home"
note "DRIVER HOME: $(page_text)"

# 20: go online
tap_text "Go online to receive requests" 2 || true
snap "30-driver-online"
note "DRIVER ONLINE: $(page_text)"

# 21: log out and log back in (session persistence check)
adb shell am force-stop com.openride.app
adb shell am start -W -n com.openride.app/.MainActivity
sleep 8
snap "31-restart-session"
note "AFTER RESTART: $(page_text)"

tap_text "Account" 3
tap_text "Log out" 3
snap "32-logged-out"
wait_text "Ride anywhere." 10
note "LOGGED OUT OK: $(page_text)"

note "=== walk finished: $STEPS screenshots ==="
exit 0
