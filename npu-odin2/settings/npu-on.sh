#!/system/bin/sh
# Odin 2 Portal NPU on: starts the Hexagon NPU (CDSP) until the next restart. Safe to run again.
# Started by the Settings launcher run-npu-on.sh (do not pick this file itself in Run script as Root).
# Also used by the Magisk module "o2pnpu" and the app. The module npu_enable.ko marks the CDSP node "okay"
# and creates the device; this script then starts the processor (same method as on the Odin 3 Portal).
case "$0" in *npu-on.sh) ;; *) echo "$(date '+%F %T') wrong file picked: pick run-npu-on.sh, not Odin2NPU/npu-on.sh" >> /storage/emulated/0/Download/Odin2NPU-launcher-error.txt; exit 1;; esac
KO_SHA=8b7525e3c3e489db8057a58c3e152e560e540d110ebf8b0e07ce7886532d3b61
KERNEL=5.15.123-android13-8-g94ea6c79c823
KO=${NPU_KO:-$(dirname "$0")/npu_enable.ko}
LOG=${NPU_LOG:-$(dirname "$0")/npu-on-result.txt}
say() { echo "$(date '+%F %T') $*" >> "$LOG"; }
cdsp_dir() { for r in /sys/class/remoteproc/remoteproc*; do [ "$(cat $r/name 2>/dev/null)" = "32300000.remoteproc-cdsp" ] && { echo $r; return; }; done; }
cdsp_state() { r=$(cdsp_dir); [ -n "$r" ] && cat $r/state || echo absent; }
st=$(cdsp_state)
if [ "$st" = "running" ]; then
  say "NPU already ON"
else
  soc=$(getprop ro.soc.model); kr=$(uname -r)
  if [ "$soc" != "QCS8550" ]; then say "STOP: not the Odin 2 Portal chip ($soc), nothing loaded"; exit 1; fi
  if [ "$kr" != "$KERNEL" ]; then say "STOP: kernel $kr is not the tested $KERNEL (firmware update?), module NOT loaded"; exit 1; fi
  if ! grep -q '^npu_enable ' /proc/modules; then
    if [ ! -f "$KO" ]; then say "STOP: $KO missing"; exit 1; fi
    if [ "$(sha256sum "$KO" | cut -d' ' -f1)" != "$KO_SHA" ]; then say "STOP: module file changed, not loaded"; exit 1; fi
    TMPKO=/data/local/tmp/npu/npu_enable.ko
    mkdir -p /data/local/tmp/npu
    cp "$KO" "$TMPKO" && chmod 644 "$TMPKO"
    /system/bin/insmod "$TMPKO"; rc=$?
    say "insmod rc=$rc"
    [ $rc -eq 0 ] || exit 1
  fi
  i=0; while [ $i -lt 10 ] && [ -z "$(cdsp_dir)" ]; do sleep 1; i=$((i+1)); done
  r=$(cdsp_dir)
  if [ -z "$r" ]; then say "STOP: no NPU processor entry after loading the module"; exit 1; fi
  if [ "$(cat $r/state)" != "running" ]; then
    if [ -e /sys/kernel/boot_cdsp/boot ]; then echo 1 > /sys/kernel/boot_cdsp/boot; else echo start > $r/state; fi
  fi
  i=0; while [ $i -lt 30 ] && [ "$(cdsp_state)" != "running" ]; do sleep 1; i=$((i+1)); done
  st=$(cdsp_state)
  say "NPU state: $st"
  if [ "$st" != "running" ]; then exit 1; fi
fi
chmod 0666 /dev/adsprpc-smd 2>/dev/null
setprop vendor.fastrpc.disable.cdsprpcd.daemon 0
start vendor.cdsprpcd 2>/dev/null
sleep 1
say "NPU ON (adsprpc-smd $(ls -l /dev/adsprpc-smd 2>/dev/null | cut -c1-10), cdsprpcd $(getprop init.svc.vendor.cdsprpcd))"
exit 0
