#!/system/bin/sh
# 3-flash-init-boot.sh - writes a Magisk-patched init_boot to the ACTIVE slot only (Retroid handhelds with init_boot, e.g. Pocket Duo).
# Retroid: put this file in Download/RetroidRoot/tools/ and pick run-3-flash-init-boot.sh in Run script as Root.
# Any rooted device: su -c sh 3-flash-init-boot.sh
# Needs: Download/RetroidRoot/boot-backup/init_boot_<slot>.img (from 2-backup-boot.sh) and Download/magisk_patched-*.img
# (Magisk app: Install > Select and Patch a File > that init_boot backup). The newest magisk_patched-*.img is used.
# It stops without writing anything if a check fails. The other slot is never touched.
# It does NOT reboot. Result: Download/RetroidRoot/flash-result.txt

for d in /storage/emulated/0 /data/media/0 /sdcard; do [ -d $d/Download/RetroidRoot/boot-backup ] && { B=$d; break; }; done
[ -n "$B" ] || exit 1
R=$B/Download/RetroidRoot
LOG=$R/flash-result.txt
log() { echo "$*" >> $LOG; }
stop() { log "STOPPED: $*"; log "Nothing was written."; log "===== END $(date)"; exit 1; }

log ""
log "===== flash init_boot v3 - $(date)"
log "model: $(getprop ro.product.model)  firmware: $(getprop ro.build.display.id)"

SLOT=$(getprop ro.boot.slot_suffix)
case "$SLOT" in _a|_b) ;; *) stop "active slot unknown ('$SLOT')" ;; esac
DEV=/dev/block/by-name/init_boot$SLOT
STOCK=$R/boot-backup/init_boot$SLOT.img
log "active slot: $SLOT -> target $DEV (only this one is written)"
[ -e "$DEV" ] || stop "$DEV does not exist (this device may not use init_boot)"
[ -b "$DEV" ] || stop "$DEV is not a block device"
[ -f "$STOCK" ] || stop "no stock backup $STOCK (run 2-backup-boot first)"

# the stock backup must be intact (SHA256SUMS from the backup run)
want=$(grep " init_boot$SLOT.img\$" $R/boot-backup/SHA256SUMS 2>/dev/null | cut -d' ' -f1)
have=$(sha256sum "$STOCK" | cut -d' ' -f1)
[ -n "$want" ] && [ "$want" = "$have" ] || stop "stock backup check failed (SHA256SUMS: '$want', file: '$have')"
log "stock backup OK: $STOCK (sha256 $have)"

P=$(ls -t $B/Download/magisk_patched-*.img 2>/dev/null | head -1)
[ -n "$P" ] || stop "no Download/magisk_patched-*.img (patch the init_boot backup in the Magisk app first)"
log "patched image: $P"

hdr() { dd if="$1" bs=1 skip=40 count=4 2>/dev/null | od -An -tu4 | tr -d ' '; }
[ "$(dd if="$P" bs=8 count=1 2>/dev/null)" = "ANDROID!" ] || stop "patched image is not an Android boot image"
[ "$(hdr "$P")" = "$(hdr "$STOCK")" ] || stop "header version differs: patched $(hdr "$P"), stock $(hdr "$STOCK")"
psize=$(stat -c %s "$P")
dsize=$(blockdev --getsize64 "$DEV" 2>/dev/null); [ -n "$dsize" ] || dsize=$(stat -c %s "$DEV")
log "sizes: patched $psize, partition $dsize"
[ "$psize" -gt 4096 ] && [ "$psize" -le "$dsize" ] || stop "patched image size does not fit the partition"
[ $((psize % 4096)) -eq 0 ] && [ $((dsize % 4096)) -eq 0 ] || stop "sizes are not multiples of 4096"
cmp -s "$P" "$STOCK" && stop "patched image is identical to stock (not patched)"
[ "$P" -nt "$STOCK" ] || stop "patched image is older than the stock backup"

# the partition must still be stock, so the backup really is the way back
if ! cmp -s "$DEV" "$STOCK"; then
  [ "$(head -c $psize "$DEV" | sha256sum | cut -d' ' -f1)" = "$(sha256sum "$P" | cut -d' ' -f1)" ] \
    && stop "the partition already holds this patched image (flashed before) - just reboot" \
    || stop "the partition is no longer the stock backup - not touching it"
fi
log "partition is stock: OK"

# write like Magisk's flash_image (image, then zeros to the end of the partition), but with a fixed length
[ "$(blockdev --getro "$DEV" 2>/dev/null)" = 1 ] && blockdev --setrw "$DEV"
log "writing..."
dd if="$P" of="$DEV" bs=4096 conv=notrunc 2>/dev/null
[ "$psize" -lt "$dsize" ] && dd if=/dev/zero of="$DEV" bs=4096 seek=$((psize / 4096)) count=$(((dsize - psize) / 4096)) conv=notrunc 2>/dev/null
sync

# read back
psha=$(sha256sum "$P" | cut -d' ' -f1)
dsha=$(head -c $psize "$DEV" | sha256sum | cut -d' ' -f1)
if [ "$psha" = "$dsha" ]; then
  log "read back: MATCHES the patched image ($psha)"
  log "RESULT: OK - init_boot$SLOT now holds the Magisk-patched image. Slot ${SLOT} only; the other slot is unchanged."
  log "NEXT: restart the device, then open the Magisk app."
else
  log "read back: DOES NOT MATCH (patched $psha, partition $dsha)"
  log "RESULT: PROBLEM - writing the stock backup back now"
  dd if="$STOCK" of="$DEV" bs=1048576 conv=notrunc 2>/dev/null; sync
  cmp -s "$DEV" "$STOCK" && log "stock restored and checked: OK" || log "STOCK RESTORE FAILED - do NOT restart; get help before restarting (keep the boot-backup folder)"
fi
log "===== END $(date)"
