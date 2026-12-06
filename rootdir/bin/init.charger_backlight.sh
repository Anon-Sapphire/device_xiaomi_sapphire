#!/vendor/bin/sh
# vendor.charger (the health HAL in off-mode charging) draws the battery
# screen but never sets the panel brightness, and the panel comes up from
# the modeset with the backlight at 0, so only the bootloader splash stays
# visible. Keep the brightness up while the charger runs.
BL=/sys/class/backlight/panel0-backlight/brightness
while true; do
    echo 1000 > $BL
    sleep 1
done
