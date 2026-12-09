#!/system/bin/sh
# 5-root-check.sh - read-only check after flashing Magisk: is the patched init_boot still there, did Magisk start?
# Retroid: put this file in Download/RetroidRoot/tools/ and pick run-5-root-check.sh in Run script as Root.
# Any rooted device: su -c sh 5-root-check.sh
# Changes nothing on the device. Result: Download/RetroidRoot/root-check.txt (serial-like values left out)

for d in /storage/emulated/0 /data/media/0 /sdcard; do [ -d $d/Download/RetroidRoot ] && { B=$d; break; }; done
[ -n "$B" ] || exit 1
R=$B/Download/RetroidRoot
OUT=$R/root-check.txt
exec > $OUT 2>&1
sec() { echo; echo "== $*"; }

echo "===== root check v1 - $(date)"
echo "model: $(getprop ro.product.model)  firmware: $(getprop ro.build.display.id)"
echo "uptime (s): $(cut -d' ' -f1 /proc/uptime)"
echo "runner: $(id)  context: $(cat /proc/self/attr/current)"
echo "slot: $(getprop ro.boot.slot_suffix)  bootreason: $(getprop ro.boot.bootreason) / $(getprop sys.boot.reason)"
echo "SELinux: $(getenforce)  verifiedbootstate: $(getprop ro.boot.verifiedbootstate)"

sec "init_boot partitions now (sha256 of the first 8388608 bytes)"
echo "stock (backup SHA256SUMS): $(grep ' init_boot_a.img$' $R/boot-backup/SHA256SUMS | cut -d' ' -f1)"
P=$(ls -t $B/Download/magisk_patched-*.img 2>/dev/null | head -1)
[ -n "$P" ] && echo "patched ($P): $(sha256sum $P | cut -d' ' -f1)"
for s in _a _b; do echo "init_boot$s: $(head -c 8388608 /dev/block/by-name/init_boot$s | sha256sum | cut -d' ' -f1)"; done

sec "Magisk files"
ls -la /debug_ramdisk 2>&1 | head -40
ls -la /sbin 2>&1 | head -20
ls -la /system/bin/su /system/bin/magisk /system/xbin/su 2>&1
ls -la /data/adb 2>&1
ls -la /data/adb/magisk 2>&1 | head -30
for m in /debug_ramdisk/magisk /sbin/magisk /system/bin/magisk; do [ -x $m ] && echo "$m: -v $($m -v 2>&1) / -V $($m -V 2>&1) / --path $($m --path 2>&1)"; done

sec "Magisk processes"
ps -A -o PID,PPID,USER,LABEL,NAME 2>&1 | grep -i -E 'magisk|zygisk|PPID'
echo "init (pid 1): $(cat /proc/1/attr/current)"

sec "mounts mentioning magisk / debug_ramdisk / su"
grep -i -E 'magisk|debug_ramdisk|/su ' /proc/1/mountinfo | head -30

sec "kernel log: magisk + first-stage init"
dmesg 2>&1 | grep -i -E 'magisk|first.stage|init: (init|Switch|Loading|Using)|avb|ramdisk' | grep -v -i serial | head -80

sec "logcat: magisk"
logcat -d -b all 2>&1 | grep -i magisk | grep -v -i serial | head -80

sec "Magisk app"
pm list packages -U 2>&1 | grep -i magisk
dumpsys package com.topjohnwu.magisk 2>/dev/null | grep -E 'versionName|versionCode|lastUpdateTime' | head -5
echo
echo "===== END $(date)"

[ -d /data/media/0/Download/RetroidRoot ] && chown $(stat -c %u:%g /data/media/0/Download) /data/media/0/Download/RetroidRoot/root-check.txt && chmod 664 /data/media/0/Download/RetroidRoot/root-check.txt
am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///storage/emulated/0/Download/RetroidRoot/root-check.txt > /dev/null 2>&1
