#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/build"
rm -f display.sock display.log
qemu-system-aarch64 -machine virt -accel tcg,thread=multi -cpu max -smp 2 -m 2304 \
  -nodefaults -no-reboot -display none -monitor none -serial stdio \
  -kernel Image -initrd initrd -append 'root=/dev/vda rw rootwait console=ttyAMA0 loglevel=4' \
  -drive file=root.ext4,snapshot=on,format=raw,if=none,id=disk -device virtio-blk-device,drive=disk \
  -device virtio-serial-device -chardev socket,id=rfb,path=display.sock,server=on,wait=off \
  -nic none -device virtserialport,chardev=rfb,name=desktop,nr=1 >boot.log 2>&1 &
pid=$!
trap 'kill "$pid" 2>/dev/null || true; tail -100 boot.log' EXIT
for i in $(seq 1 20); do test ! -S display.sock || break; sleep 1; done
python3 ../check-display.py >display.log 2>&1 &
client=$!
trap 'kill "$pid" "$client" 2>/dev/null || true; tail -90 boot.log; cat display.log' EXIT
for i in $(seq 1 180); do
    kill -0 "$client" || exit 1
    kill -0 "$pid" || exit 1
    if grep -q DESKTOP_RENDERER_READY boot.log && grep -q PASS display.log; then
        test -S display.sock
        echo "Guest desktop opened"
        exit 0
    fi
    if grep -Eq 'Kernel panic|DESKTOP_SESSION_FAILED|DESKTOP_RENDERER_TIMEOUT' boot.log; then exit 1; fi
    if (( i % 5 == 0 )); then tail -3 boot.log; fi
    sleep 5
done
exit 1
