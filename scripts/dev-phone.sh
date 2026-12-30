#!/usr/bin/env bash
# Live development on a phone over Wi-Fi (Android 11+, Wireless debugging).
#   scripts/dev-phone.sh pair   once: pair this computer with the phone
#   scripts/dev-phone.sh        rebuild, install and open the app on every change
#   scripts/dev-phone.sh watch IP:port   same, if the phone is not found by itself
#                               (address from the main Wireless debugging screen)
set -uo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

SDK=${ANDROID_HOME:-$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null)}
ADB=${ADB:-$SDK/platform-tools/adb}
if [[ -z ${JAVA_HOME:-} && -d $HOME/dev/jdk17 ]]; then export JAVA_HOME=$HOME/dev/jdk17; fi
APP=io.github.camitr.mynews
PHONE=${2:-}   # optional IP:port of the phone
APK=app/build/outputs/apk/release/app-release.apk

[[ -x $ADB ]] || { echo "adb not found at $ADB; set ANDROID_HOME" >&2; exit 1; }
say() { printf '\n[phone %(%H:%M:%S)T] %s\n' -1 "$*"; }

pair() {
  echo "On the phone: Developer options > Wireless debugging > Pair device with pairing code"
  echo "Keep that dialog open. Its port differs from the one on the main screen."
  read -rp "IP address & port shown in the pairing dialog: " addr
  # Accept "IP port" as well as "IP:port".
  if [[ $addr =~ ^[[:space:]]*([0-9.]+)[[:space:]:]+([0-9]+)[[:space:]]*$ ]]; then
    addr=${BASH_REMATCH[1]}:${BASH_REMATCH[2]}
  else
    echo "Expected an address like 192.168.1.6:38451" >&2; return 1
  fi
  read -rp "Wi-Fi pairing code: " code
  code=${code//[[:space:]]/}
  "$ADB" pair "$addr" "$code" && return
  echo "Pairing failed. Use the port and code from the open pairing dialog, not the main screen." >&2
  return 1
}

# Prints the serial of the first ready wireless device.
# The connection port changes, so rediscover it through mDNS when needed.
wireless_device() {
  "$ADB" devices | awk -F'\t' '$2 == "device" && $1 ~ /_adb-tls-connect|:[0-9]+$/ { print $1; exit }'
}
find_phone() {
  local serial addr
  serial=$(wireless_device)
  if [[ -z $serial ]]; then
    while read -r addr; do
      timeout 5 "$ADB" connect "$addr" >/dev/null 2>&1
    done < <([[ -z $PHONE ]] || echo "$PHONE"
             "$ADB" mdns services 2>/dev/null | awk '/_adb-tls-connect/ { print $NF }')
    serial=$(wireless_device)
  fi
  printf '%s' "$serial"
}

watch() {
  # Gradle stops watching when stdin closes, so give it one that stays open.
  ./gradlew --continuous --console=plain assembleRelease < <(exec tail --pid=$$ -f /dev/null) &
  local gradle=$! serial hash previous="" installed="" waiting=""
  trap 'kill "$gradle" 2>/dev/null' EXIT
  trap 'exit 0' INT TERM

  while kill -0 "$gradle" 2>/dev/null; do
    sleep 2
    hash=$(sha256sum "$APK" 2>/dev/null | cut -d' ' -f1)
    # Require two equal readings, so a half-written APK is never installed.
    if [[ -z $hash || $hash != "$previous" ]]; then previous=$hash; continue; fi
    [[ $hash == "$installed" ]] && continue

    serial=$(find_phone)
    if [[ -z $serial ]]; then
      [[ -n $waiting ]] || say "Waiting for the phone: same Wi-Fi, Wireless debugging on, paired once."
      waiting=1
      continue
    fi
    waiting=""
    say "Installing on $serial"
    if timeout 180 "$ADB" -s "$serial" install -r "$APK"; then
      installed=$hash
      "$ADB" -s "$serial" shell am start -n "$APP/.MainActivity" >/dev/null
      say "Updated. Watching for changes (Ctrl+C to stop)."
    elif [[ $(wireless_device) == "$serial" ]]; then
      installed=$hash   # The phone rejected this APK; wait for the next build.
      say "Install failed (see the message above)."
    fi
  done
  say "Gradle stopped."
  return 1
}

case ${1:-watch} in
  pair)  pair ;;
  watch) watch ;;
  *)     echo "Usage: $0 [pair | watch [IP:port]]" >&2; exit 2 ;;
esac
