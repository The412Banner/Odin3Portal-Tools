#!/system/bin/sh
# 2-backup-boot.sh v3 - saves copies of the original boot partitions (Retroid handhelds, works on any rooted Android).
# Retroid: put this file in Download/RetroidRoot/tools/ and pick run-2-backup-boot.sh in Run script as Root.
# Any rooted device: su -c sh 2-backup-boot.sh
# It only READS the partitions; nothing on the device is changed.
# Retroid's runner (RPSettings -> pservice) runs every line on its own (popen) and cuts lines at 255 chars,
# hence the launcher. The lines below are still self-contained, so the script also works line by line.
# Output: Download/RetroidRoot/boot-backup/  <partition>.img (both slots), SHA256SUMS, info.txt
# A copy that already exists is never overwritten (the first backup is the stock one); it is checked instead.
# Keep these files: they are how you go back to stock (and get firmware updates) later.
# Storage path: first that works of /storage/emulated/0 -> /data/media/0 -> /sdcard (write tests below).

mkdir -p /storage/emulated/0/Download/RetroidRoot; echo write test via /storage/emulated/0 OK $(date) > /storage/emulated/0/Download/RetroidRoot/probe-storage.txt
mkdir -p /data/media/0/Download/RetroidRoot; echo write test via /data/media/0 OK $(date) > /data/media/0/Download/RetroidRoot/probe-datamedia.txt
mkdir -p /sdcard/Download/RetroidRoot; echo write test via /sdcard OK $(date) > /sdcard/Download/RetroidRoot/probe-sdcard.txt
echo $(date) 2-backup-boot v3 $(id) >> /data/local/tmp/retroid-tools.log

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; mkdir -p $O/boot-backup; { echo; echo boot backup v3 - $(date); echo output folder: $O/boot-backup; echo model: $(getprop ro.product.model) / $(getprop ro.product.device); echo firmware: $(getprop ro.build.display.id); echo build: $(getprop ro.build.fingerprint); echo active slot: $(getprop ro.boot.slot_suffix); echo bootloader: verifiedbootstate=$(getprop ro.boot.verifiedbootstate) vbmeta=$(getprop ro.boot.vbmeta.device_state); echo free space: $(df -h /data | tail -1); echo; } >> $O/boot-backup/info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; for P in boot_a boot_b init_boot_a init_boot_b; do S=/dev/block/by-name/$P; F=$O/boot-backup/$P.img; [ -e $S ] || continue; if [ -e $F ]; then cmp -s $S $F && echo $P: existing copy kept, matches the partition || echo $P: existing copy kept, the partition is DIFFERENT now; else dd if=$S of=$F bs=1048576 2>/dev/null; cmp -s $S $F && echo $P: saved + checked || echo $P: PROBLEM, the copy does not match the partition; fi; done >> $O/boot-backup/info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; for P in vendor_boot_a vendor_boot_b vendor_kernel_boot_a vendor_kernel_boot_b; do S=/dev/block/by-name/$P; F=$O/boot-backup/$P.img; [ -e $S ] || continue; if [ -e $F ]; then cmp -s $S $F && echo $P: existing copy kept, matches the partition || echo $P: existing copy kept, the partition is DIFFERENT now; else dd if=$S of=$F bs=1048576 2>/dev/null; cmp -s $S $F && echo $P: saved + checked || echo $P: PROBLEM, the copy does not match the partition; fi; done >> $O/boot-backup/info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; for P in dtbo_a dtbo_b vbmeta_a vbmeta_b; do S=/dev/block/by-name/$P; F=$O/boot-backup/$P.img; [ -e $S ] || continue; if [ -e $F ]; then cmp -s $S $F && echo $P: existing copy kept, matches the partition || echo $P: existing copy kept, the partition is DIFFERENT now; else dd if=$S of=$F bs=1048576 2>/dev/null; cmp -s $S $F && echo $P: saved + checked || echo $P: PROBLEM, the copy does not match the partition; fi; done >> $O/boot-backup/info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; cd $O/boot-backup && sha256sum *.img > SHA256SUMS 2>&1 && echo SHA256SUMS written >> info.txt

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo; echo 'same in both slots?'; for n in boot init_boot vendor_boot vendor_kernel_boot dtbo vbmeta; do A=$O/boot-backup/${n}_a.img; B=$O/boot-backup/${n}_b.img; [ -f $A ] && [ -f $B ] && { cmp -s $A $B && echo '  '$n: a == b || echo '  '$n: a != b, the slots differ; }; done; echo; echo saved in: $O/boot-backup; echo DONE $(date); } >> $O/boot-backup/info.txt 2>&1

[ -d /data/media/0/Download/RetroidRoot ] && chown -R $(stat -c %u:%g /data/media/0/Download) /data/media/0/Download/RetroidRoot && chmod -R ug+rwX,o+rX /data/media/0/Download/RetroidRoot
am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///storage/emulated/0/Download/RetroidRoot/boot-backup/info.txt > /dev/null 2>&1
echo $(date) 2-backup-boot v3 done >> /data/local/tmp/retroid-tools.log
