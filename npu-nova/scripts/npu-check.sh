#!/system/bin/sh
# Retroid Pocket Nova NPU check (TEST): prints NPU on/off and the details needed when asking for help.
# Changes nothing. Run as root:  sh /data/local/tmp/npu-nova/npu-check.sh
NODE=/proc/device-tree/soc/remoteproc-cdsp@32300000
s=absent
for r in /sys/class/remoteproc/remoteproc*; do [ "$(cat "$r/name" 2>/dev/null)" = 32300000.remoteproc-cdsp ] && s=$(cat "$r/state"); done
if [ "$s" = running ]; then echo "NPU: ON"; else echo "NPU: OFF ($s)"; fi
echo "device: $(getprop ro.product.model) / $(getprop ro.product.device) / $(getprop ro.soc.model) / $(getprop ro.build.display.id)"
echo "kernel: $(uname -r)"
echo "device-tree status: $(tr -d '\0' < "$NODE/status" 2>/dev/null || echo 'node or status missing')"
for d in /vendor/firmware_mnt/image /vendor/firmware /odm/firmware; do ls "$d"/cdsp.mbn "$d"/cdsp.mdt 2>/dev/null; done | sed 's/^/firmware: /'
for d in /dev/fastrpc-cdsp /dev/adsprpc-smd; do echo "$d: $(ls -l "$d" 2>&1)"; done
echo "module loaded: $(grep -c '^npu_enable ' /proc/modules), cdsprpcd: $(getprop init.svc.vendor.cdsprpcd), selinux: $(getenforce)"
echo "kernel log (cdsp):"; dmesg 2>&1 | grep -i -E 'remoteproc-cdsp|npu_enable' | grep -v 'avc:' | tail -n 8
