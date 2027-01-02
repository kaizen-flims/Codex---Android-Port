#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/build"
rm -f display.sock
qemu-system-aarch64 -machine virt -accel tcg,thread=multi -cpu max -smp 2 -m 2304 \
  -nodefaults -no-reboot -display none -monitor none -serial stdio \
  -kernel Image -initrd initrd -append 'root=/dev/vda rw rootwait console=ttyAMA0 loglevel=4' \
  -drive file=root.ext4,format=raw,if=none,id=disk -device virtio-blk-device,drive=disk \
  -device virtio-gpu-device,xres=1280,yres=800 -device virtio-tablet-device -device virtio-keyboard-device \
  -nic none -vnc unix:display.sock >boot.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; tail -100 boot.log' EXIT
for i in $(seq 1 180); do
    kill -0 "$pid" || exit 1
    if grep -q DESKTOP_RENDERER_READY boot.log; then
        test -S display.sock
        echo "Guest desktop opened"
        exit 0
    fi
    if grep -q 'Kernel panic' boot.log; then exit 1; fi
    if (( i % 10 == 0 )); then tail -3 boot.log; fi
    sleep 5
done
exit 1
