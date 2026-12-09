#!/system/bin/sh
# 1-device-info.sh v3 - READ-ONLY device report (Retroid and AYN Odin handhelds, works on any rooted Android).
# Retroid: put this file in Download/RetroidRoot/tools/ and pick run-1-device-info.sh in Run script as Root.
# Any rooted device: su -c sh 1-device-info.sh
# Retroid's runner (RPSettings -> pservice) runs every line on its own (popen) and cuts lines at 255 chars,
# hence the launcher. The lines below are still self-contained, so the script also works line by line.
# Output: Download/RetroidRoot/device-info.txt  (left out: serial numbers, IMEI, MAC addresses, accounts)
# Write tests first, one per path; each later line uses the first path that worked:
#   /storage/emulated/0 (what the RP5 root scripts use) -> /data/media/0 (the folder behind it) -> /sdcard

mkdir -p /storage/emulated/0/Download/RetroidRoot; echo write test via /storage/emulated/0 OK $(date) > /storage/emulated/0/Download/RetroidRoot/probe-storage.txt
mkdir -p /data/media/0/Download/RetroidRoot; echo write test via /data/media/0 OK $(date) > /data/media/0/Download/RetroidRoot/probe-datamedia.txt
mkdir -p /sdcard/Download/RetroidRoot; echo write test via /sdcard OK $(date) > /sdcard/Download/RetroidRoot/probe-sdcard.txt
echo $(date) 1-device-info v3 $(id) >> /data/local/tmp/retroid-tools.log

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo device-info v3 - $(date); echo output folder: $O; echo write tests that worked: $(ls $O/probe-*.txt 2>/dev/null | sed 's#.*/##'); echo; echo '===== WHO RUNS THIS'; id; echo selinux context: $(cat /proc/self/attr/current); echo selinux mode: $(getenforce); echo shell: $0 $KSH_VERSION; } > $O/device-info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo; echo '===== PROPERTIES (model, firmware, boot)'; getprop | grep -E '^\[(ro\.product\.|ro\.build\.|ro\.boot\.|ro\.soc\.|ro\.board\.|ro\.hardware|ro\.vendor\.build\.|ro\.bootimage\.|ro\.virtual_ab|ro\.oem|ro\.secure|ro\.debuggable|sys\.oem_unlock)' | grep -v -i -E 'serial|imei|mac|wifi|bluetooth|uuid|hwid'; } >> $O/device-info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo; echo '===== KERNEL'; uname -a; cat /proc/version; echo '-- androidboot.* (kernel cmdline + bootconfig, serial-like values left out):'; tr ' ' '\n' < /proc/cmdline | grep -i '^androidboot\.' | grep -v -i -E 'serial|imei|mac|wifi|bluetooth|uuid|hwid|cpuid' | sort; grep -v -i -E 'serial|imei|mac|wifi|bluetooth|uuid|hwid|cpuid' /proc/bootconfig 2>/dev/null; } >> $O/device-info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo; echo '===== BOOT-RELATED PARTITIONS (size, first bytes, boot header version, sha256 start)'; for n in boot init_boot vendor_boot vendor_kernel_boot recovery dtbo vbmeta vbmeta_system vbmeta_vendor; do for s in '' _a _b; do d=/dev/block/by-name/$n$s; [ -e $d ] || continue; sz=$(blockdev --getsize64 $d); magic=$(dd if=$d bs=8 count=1 2>/dev/null | tr -c 'A-Za-z0-9!' '.'); hv=-; case $magic in ANDROID*) hv=$(dd if=$d bs=1 skip=40 count=4 2>/dev/null | od -An -tu4 | tr -d ' ');; esac; h=$(dd if=$d bs=1048576 2>/dev/null | sha256sum | cut -c1-16); echo $n$s  $sz bytes  magic=$magic  hdr_ver=$hv  sha256=$h...; done; done; } >> $O/device-info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo; echo '===== ALL PARTITION NAMES'; ls /dev/block/by-name/ | tr '\n' ' '; echo; } >> $O/device-info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo; echo '===== ROOT / MAGISK'; for s in /debug_ramdisk/su /system/bin/su /system/xbin/su /sbin/su; do [ -e $s ] && echo present: $s; done; ls -d /data/adb /data/adb/magisk /data/adb/modules 2>&1; } >> $O/device-info.txt 2>&1

O=/storage/emulated/0/Download/RetroidRoot; [ -f $O/probe-storage.txt ] || { O=/data/media/0/Download/RetroidRoot; [ -f $O/probe-datamedia.txt ] || O=/sdcard/Download/RetroidRoot; }; { echo; echo '===== STORAGE AS THE RUNNER SEES IT'; ls -ld /sdcard /storage/self/primary /storage/emulated/0 /data/media/0 2>&1; df -h /data 2>&1 | tail -1; echo mount namespace: $(readlink /proc/self/ns/mnt); echo; echo ===== DONE $(date); } >> $O/device-info.txt 2>&1

[ -d /data/media/0/Download/RetroidRoot ] && chown -R $(stat -c %u:%g /data/media/0/Download) /data/media/0/Download/RetroidRoot && chmod -R ug+rwX,o+rX /data/media/0/Download/RetroidRoot
am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///storage/emulated/0/Download/RetroidRoot/device-info.txt > /dev/null 2>&1
echo $(date) 1-device-info v3 done >> /data/local/tmp/retroid-tools.log
