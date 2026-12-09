# Retroid tools v3 launcher: pick THIS file in Run script as Root.
# The runner cuts every line at 255 chars and runs each line alone,
# so this one short line runs the full script with Android's shell.
# The full script must be in Download/RetroidRoot/tools/4-restore-init-boot.sh
for d in /storage/emulated/0 /data/media/0 /sdcard; do f=$d/Download/RetroidRoot/tools/4-restore-init-boot.sh; [ -f $f ] && { /system/bin/sh $f; break; }; done
[ -f /storage/emulated/0/Download/RetroidRoot/tools/4-restore-init-boot.sh ] || echo 4-restore-init-boot.sh not found in Download/RetroidRoot/tools > /storage/emulated/0/Download/RetroidRoot-launcher-error.txt
