#!/vendor/bin/sh
# Waits (up to 10 s) for the panel connector to come up, then lets it settle
# for 1 s. Always exits 0 so vendor.charger gets restarted after it.
for i in $(seq 1 50); do
  for s in /sys/class/drm/card0-*/status; do
    if grep -q '^connected' $s 2>/dev/null; then
      sleep 1
      exit 0
    fi
  done
  sleep 0.2
done
exit 0
