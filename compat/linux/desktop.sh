#!/bin/bash
# Check the vendor download against the lab's reviewed ARM64 version.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p build
cd build
file=chatgpt_arm64.deb
if ! test -f "$file"; then
  curl --fail --location --proto '=https' --proto-redir '=https' --retry 2 \
    https://persistent.oaistatic.com/codex-app-prod/linux/deb/latest/chatgpt_arm64.deb -o "$file"
fi
echo "d09757e5e166c3a6fb0ad9aca280519d6c27aed18a3189f6af303f499abf3067  $file" | sha256sum -c -
test "$(dpkg-deb -f "$file" Architecture)" = arm64
test "$(dpkg-deb -f "$file" Package)" = chatgpt
dpkg-deb -f "$file" Version
dpkg-deb -x "$file" vendor
app=vendor/usr/lib/chatgpt
for bin in ChatGPT resources/codex resources/node; do
  readelf -h "$app/$bin" | grep -E 'Machine:.*AArch64'
done
test -s "$app/resources/app.asar"
test -s "$app/resources/webview.asar"
readelf -l "$app/ChatGPT" | grep 'Requesting program interpreter'
readelf -d "$app/ChatGPT" | grep NEEDED
sha256sum "$app/ChatGPT" "$app/resources/codex"
