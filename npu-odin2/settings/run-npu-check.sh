# Odin 2 Portal NPU check: pick THIS file in Handheld Settings > Advanced > Run script as Root. Changes nothing.
# Writes Download/Odin2NPU-check.txt: NPU on or off, plus the details needed when asking for help.
cd /storage/emulated/0/Download && date '+%F %T Odin 2 Portal NPU check' > Odin2NPU-check.txt
cd /storage/emulated/0/Download && s=absent; for r in /sys/class/remoteproc/*; do [ "$(cat $r/name)" = 32300000.remoteproc-cdsp ] && s=$(cat $r/state); done; [ "$s" = running ] && m="NPU: ON" || m="NPU: OFF ($s)"; echo "$m" >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && echo "adsprpc-smd: $(ls -l /dev/adsprpc-smd 2>&1)" >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && echo "module loaded: $(grep -c '^npu_enable ' /proc/modules), cdsprpcd: $(getprop init.svc.vendor.cdsprpcd)" >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && echo "device: $(getprop ro.product.model) / $(getprop ro.soc.model) / $(getprop ro.build.display.id)" >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && k=$(uname -r); [ "$k" = 5.15.123-android13-8-g94ea6c79c823 ] && m="kernel: $k (supported)" || m="kernel: $k (NOT supported, needs 5.15.123-android13-8-g94ea6c79c823)"; echo "$m" >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && m=none; [ -d /data/adb/modules/o2pnpu ] && m=installed; [ -f /data/adb/modules/o2pnpu/disable ] && m="$m, switched off"; echo "selinux: $(getenforce), magisk module: $m" >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && echo "files:" >> Odin2NPU-check.txt; for x in run-npu-on.sh Odin2NPU */run-npu-on.sh */Odin2NPU */*/run-npu-on.sh */*/Odin2NPU; do [ -e "$x" ] && echo "  Download/$x" >> Odin2NPU-check.txt; done
cd /storage/emulated/0/Download && for x in Odin2NPU */Odin2NPU */*/Odin2NPU; do [ -f "$x/npu-on-result.txt" ] && { echo "last result (Download/$x):"; tail -n 3 "$x/npu-on-result.txt"; }; done >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && [ -f Odin2NPU-launcher-error.txt ] && { echo "launcher error:"; tail -n 3 Odin2NPU-launcher-error.txt; } >> Odin2NPU-check.txt
cd /storage/emulated/0/Download && echo "kernel log (cdsp):" >> Odin2NPU-check.txt; dmesg 2>&1 | grep -i -E 'remoteproc-cdsp|npu_enable' | grep -v 'avc:' | tail -n 8 >> Odin2NPU-check.txt
