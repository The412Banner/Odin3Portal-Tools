# Read-only check for Handheld Settings > Advanced > Run script as Root.
cd /storage/emulated/0/Download && date '+%F %T Odin 2 Portal NPU check' > Odin2NPU473-check.txt
cd /storage/emulated/0/Download && echo "device: $(getprop ro.product.model) / $(getprop ro.soc.model) / $(getprop ro.build.display.id)" >> Odin2NPU473-check.txt
cd /storage/emulated/0/Download && echo "kernel: $(uname -r), cdsprpcd: $(getprop init.svc.vendor.cdsprpcd)" >> Odin2NPU473-check.txt
cd /storage/emulated/0/Download || exit; s=absent; for r in /sys/class/remoteproc/*; do [ "$(cat "$r/name")" = 32300000.remoteproc-cdsp ] && s=$(cat "$r/state"); done; echo "CDSP: $s" >> Odin2NPU473-check.txt
cd /storage/emulated/0/Download && echo "kernel log (cdsp):" >> Odin2NPU473-check.txt
cd /storage/emulated/0/Download && dmesg | grep -Ei 'remoteproc-cdsp|odin473' | grep -v 'avc:' | tail -n 8 >> Odin2NPU473-check.txt
