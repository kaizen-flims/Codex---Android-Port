#!/bin/bash
# Run only in a fresh, disposable ARM64 desktop session. No login or project.
set -euo pipefail
export HOME="$(mktemp -d)"
export XDG_RUNTIME_DIR="$HOME/runtime"
mkdir -m 700 "$XDG_RUNTIME_DIR"
app=/usr/lib/chatgpt/ChatGPT
"$app" --version
"$app" >"$HOME/desktop.log" 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; tail -20 "$HOME/desktop.log"' EXIT
for attempt in $(seq 1 75); do
  kill -0 "$pid" || exit 1
  windows="$(xdotool search --onlyvisible --pid "$pid" 2>/dev/null || true)"
  for wid in $windows; do
    geometry="$(xdotool getwindowgeometry --shell "$wid" || true)"
    width="$(awk -F= '$1=="WIDTH"{print $2}' <<< "$geometry")"
    height="$(awk -F= '$1=="HEIGHT"{print $2}' <<< "$geometry")"
    if (( ${width:-0} >= 320 && ${height:-0} >= 240 )); then
      sleep 5
      kill -0 "$pid"
      xwininfo -id "$wid" | grep -E 'Width|Height|IsViewable'
      pgrep -a -u "$(id -u)" -f '/usr/lib/chatgpt/ChatGPT .*--type=renderer' > /dev/null
      echo "PASS: ARM64 Linux desktop window with renderer on $DISPLAY"
      exit 0
    fi
  done
  sleep 1
done
xwininfo -root -tree
exit 1
