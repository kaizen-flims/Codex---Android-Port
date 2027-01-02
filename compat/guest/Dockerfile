FROM debian:13-slim
ARG DEBIAN_FRONTEND=noninteractive
COPY desktop.service /etc/systemd/system/desktop.service
COPY start-session /usr/local/bin/start-session
COPY xorg.conf /etc/X11/xorg.conf
RUN --mount=type=bind,source=chatgpt_arm64.deb,target=/tmp/chatgpt.deb \
    set -eux; apt-get update; \
    apt-get install -y --no-install-recommends systemd-sysv systemd-resolved dbus-x11 \
      initramfs-tools linux-image-arm64 kmod udev xserver-xorg-core xserver-xorg-input-libinput \
      x11-utils x11-xserver-utils xdotool openbox fonts-dejavu-core fonts-noto-color-emoji \
      ca-certificates git xauth xkb-data xdg-utils libgl1-mesa-dri libglx-mesa0 /tmp/chatgpt.deb; \
    chmod 755 /usr/local/bin/start-session; useradd -m -s /bin/bash -G input,video,render desktop; \
    systemctl enable desktop.service systemd-networkd.service systemd-resolved.service; \
    printf '[Match]\nName=en* eth*\n[Network]\nDHCP=yes\n' >/etc/systemd/network/20-virtio.network; \
    printf 'virtio_mmio\nvirtio_blk\nvirtio_net\nvirtio_input\nvirtio_gpu\n' >>/etc/initramfs-tools/modules; \
    update-initramfs -u -k all; \
    truncate -s 0 /etc/machine-id; rm -f /var/lib/dbus/machine-id; \
    ln -s /etc/machine-id /var/lib/dbus/machine-id; \
    rm -rf /var/lib/apt/lists/* /var/cache/apt/archives/*; \
    printf '/dev/vda / ext4 defaults 0 1\n' >/etc/fstab
