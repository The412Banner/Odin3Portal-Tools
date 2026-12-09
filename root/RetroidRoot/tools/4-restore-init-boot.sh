#!/system/bin/sh
# 4-restore-init-boot.sh - puts the stock init_boot back on the ACTIVE slot (undo Magisk, or before a firmware update).
# Retroid: put this file in Download/RetroidRoot/tools/ and pick run-4-restore-init-boot.sh in Run script as Root.
# Any rooted device: su -c sh 4-restore-init-boot.sh
# Uses Download/RetroidRoot/boot-backup/init_boot_<slot>.img, checked against SHA256SUMS first. It does NOT reboot.
# Result: Download/RetroidRoot/restore-result.txt

for d in /storage/emulated/0 /data/media/0 /sdcard; do [ -d $d/Download/RetroidRoot/boot-backup ] && { B=$d; break; }; done
[ -n "$B" ] || exit 1
R=$B/Download/RetroidRoot
LOG=$R/restore-result.txt
log() { echo "$*" >> $LOG; }
stop() { log "STOPPED: $*"; log "Nothing was written."; log "===== END $(date)"; exit 1; }

log ""
log "===== restore stock init_boot v3 - $(date)"
SLOT=$(getprop ro.boot.slot_suffix)
case "$SLOT" in _a|_b) ;; *) stop "active slot unknown ('$SLOT')" ;; esac
DEV=/dev/block/by-name/init_boot$SLOT
STOCK=$R/boot-backup/init_boot$SLOT.img
log "active slot: $SLOT -> target $DEV"
[ -e "$DEV" ] || stop "$DEV does not exist"
[ -b "$DEV" ] || stop "$DEV is not a block device"
[ -f "$STOCK" ] || stop "no stock backup $STOCK"
want=$(grep " init_boot$SLOT.img\$" $R/boot-backup/SHA256SUMS 2>/dev/null | cut -d' ' -f1)
have=$(sha256sum "$STOCK" | cut -d' ' -f1)
[ -n "$want" ] && [ "$want" = "$have" ] || stop "stock backup check failed (SHA256SUMS: '$want', file: '$have')"
dsize=$(blockdev --getsize64 "$DEV" 2>/dev/null); [ -n "$dsize" ] || dsize=$(stat -c %s "$DEV")
[ "$(stat -c %s "$STOCK")" = "$dsize" ] || stop "backup size $(stat -c %s "$STOCK") != partition size $dsize"
cmp -s "$DEV" "$STOCK" && stop "the partition already is stock - nothing to do"

[ "$(blockdev --getro "$DEV" 2>/dev/null)" = 1 ] && blockdev --setrw "$DEV"
log "writing stock backup..."
dd if="$STOCK" of="$DEV" bs=1048576 conv=notrunc 2>/dev/null; sync
if cmp -s "$DEV" "$STOCK"; then log "RESULT: OK - init_boot$SLOT is stock again (checked). NEXT: restart the device."
else log "RESULT: PROBLEM - the partition does not match the backup after writing. Do NOT restart; get help before restarting (keep the boot-backup folder)."; fi
log "===== END $(date)"
