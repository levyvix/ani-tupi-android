#!/usr/bin/env bash
# Starts the local redroid (Android 16 / API 36) container and waits for boot.
# Requer a imagem local anitupi-redroid-local:16 (ver seção "Redroid local" no AGENTS.md).
set -euo pipefail

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export PATH="$ANDROID_HOME/platform-tools:$PATH"

# Loads required kernel modules after host reboot (no sudo needed via Docker helper).
if [ ! -e /dev/loop63 ] || ! grep -q iptable_mangle /proc/modules; then
  for m in loop iptable_mangle ip6table_mangle iptable_nat iptable_filter ip6_tables nf_nat; do
    docker run --rm --privileged --pid=host alpine:3.20 nsenter -t 1 -m /usr/sbin/modprobe "$m" max_loop=64 >/dev/null 2>&1 || \
    docker run --rm --privileged --pid=host alpine:3.20 nsenter -t 1 -m /usr/sbin/modprobe "$m" >/dev/null 2>&1 || true
  done
fi

if ! docker ps --format '{{.Names}}' | grep -qx 'anitupi-redroid-test'; then
  if docker ps -a --format '{{.Names}}' | grep -qx 'anitupi-redroid-test'; then
    docker start anitupi-redroid-test >/dev/null
  else
    args=(docker run -d --name anitupi-redroid-test --privileged
      -p 127.0.0.1:15555:5555
      -v /var/tmp/redroid-anitupi-data:/data
      --device=/dev/loop-control:/dev/loop-control
      --device=/dev/mapper/control:/dev/mapper/control)
    for i in $(seq 0 63); do args+=(--device="/dev/loop$i:/dev/loop$i"); done
    args+=(anitupi-redroid-local:16
      androidboot.use_memfd=true
      androidboot.redroid_gpu_mode=host
      androidboot.redroid_width=720
      androidboot.redroid_height=1280
      androidboot.redroid_dpi=320
      androidboot.redroid_fps=30)
    "${args[@]}" >/dev/null
  fi
fi

echo "Aguardando boot do redroid..."
for _ in $(seq 1 75); do
  b="$(docker exec anitupi-redroid-test sh -c 'getprop sys.boot_completed' 2>/dev/null | tr -d '\r' || true)"
  [ "$b" = "1" ] && break
  sleep 1
done

adb connect localhost:15555 >/dev/null
echo "Redroid pronto em localhost:15555. Use: ANDROID_SERIAL=localhost:15555 ./scripts/build-install.sh"
