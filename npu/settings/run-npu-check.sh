# Odin NPU check: pick THIS file in Handheld Settings > Advanced > Run script as Root. Changes nothing.
# Writes Download/OdinNPU-check.txt: NPU on or off, plus the details needed when asking for help.
cd /storage/emulated/0/Download && date '+%F %T Odin NPU check' > OdinNPU-check.txt
cd /storage/emulated/0/Download && s=absent; for r in /sys/class/remoteproc/*; do [ "$(cat $r/name)" = 32300000.remoteproc-cdsp ] && s=$(cat $r/state); done; [ "$s" = running ] && m="NPU: ON" || m="NPU: OFF ($s)"; echo "$m" >> OdinNPU-check.txt
cd /storage/emulated/0/Download && echo "fastrpc-cdsp: $(ls -l /dev/fastrpc-cdsp 2>&1)" >> OdinNPU-check.txt
cd /storage/emulated/0/Download && echo "module loaded: $(grep -c '^enable_cdsp_kcfi ' /proc/modules), cdsprpcd: $(getprop init.svc.vendor.cdsprpcd)" >> OdinNPU-check.txt
cd /storage/emulated/0/Download && echo "device: $(getprop ro.product.model) / $(getprop ro.soc.model) / $(getprop ro.build.display.id)" >> OdinNPU-check.txt
cd /storage/emulated/0/Download && k=$(uname -r); [ "$k" = 6.6.87-android15-8-maybe-dirty-4k ] && m="kernel: $k (supported)" || m="kernel: $k (NOT supported, needs 6.6.87-android15-8-maybe-dirty-4k)"; echo "$m" >> OdinNPU-check.txt
cd /storage/emulated/0/Download && m=none; [ -d /data/adb/modules/odinnpu ] && m=installed; [ -f /data/adb/modules/odinnpu/disable ] && m="$m, switched off"; echo "selinux: $(getenforce), magisk module: $m" >> OdinNPU-check.txt
cd /storage/emulated/0/Download && echo "files:" >> OdinNPU-check.txt; for x in run-npu-on.sh OdinNPU */run-npu-on.sh */OdinNPU */*/run-npu-on.sh */*/OdinNPU; do [ -e "$x" ] && echo "  Download/$x" >> OdinNPU-check.txt; done
cd /storage/emulated/0/Download && for x in OdinNPU */OdinNPU */*/OdinNPU; do [ -f "$x/npu-on-result.txt" ] && { echo "last result (Download/$x):"; tail -n 3 "$x/npu-on-result.txt"; }; done >> OdinNPU-check.txt
cd /storage/emulated/0/Download && [ -f OdinNPU-launcher-error.txt ] && { echo "launcher error:"; tail -n 3 OdinNPU-launcher-error.txt; } >> OdinNPU-check.txt
cd /storage/emulated/0/Download && echo "kernel log (cdsp):" >> OdinNPU-check.txt; dmesg 2>&1 | grep -i -E 'remoteproc-cdsp|enable_cdsp' | grep -v 'avc:' | tail -n 8 >> OdinNPU-check.txt
