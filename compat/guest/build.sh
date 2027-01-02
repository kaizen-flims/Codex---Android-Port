#!/bin/bash
# Personal test image. Never publish or upload a guest containing vendor files.
set -euo pipefail
cd "$(dirname "$0")"
docker run --platform linux/arm64 --rm debian:13-slim uname -m | grep -Fx aarch64
mkdir -p build
cp ../linux/build/chatgpt_arm64.deb build/
cd build
echo 'd09757e5e166c3a6fb0ad9aca280519d6c27aed18a3189f6af303f499abf3067  chatgpt_arm64.deb' | sha256sum -c -
cp ../{Dockerfile,desktop.service,start-session} .
printf '*\n!Dockerfile\n!desktop.service\n!start-session\n!chatgpt_arm64.deb\n' >.dockerignore
docker build --platform linux/arm64 --progress=plain -t local/desktop-guest .
ctr=$(docker create --platform linux/arm64 local/desktop-guest)
root=$(mktemp -d)
trap 'docker rm "$ctr"; sudo rm -rf -- "$root"' EXIT
docker export "$ctr" | sudo tar --numeric-owner -xf - -C "$root"
sudo rm -f "$root/etc/resolv.conf"
sudo ln -s /run/systemd/resolve/stub-resolv.conf "$root/etc/resolv.conf"
sudo cp "$root"/boot/vmlinuz-* Image
sudo cp "$root"/boot/initrd.img-* initrd
sudo chown "$(id -u):$(id -g)" Image initrd
chmod 644 Image initrd
if file Image | grep -q 'gzip compressed'; then gunzip -c Image >rawImage; mv rawImage Image; fi
file Image initrd
truncate -s 6G root.ext4
sudo mkfs.ext4 -q -F -m 0 -d "$root" root.ext4
sudo chown "$(id -u):$(id -g)" root.ext4
du -h Image initrd root.ext4
