#!/system/bin/sh
# Odin NPU on: starts the Hexagon NPU (CDSP) until the next restart. Safe to run again.
# Used by the Settings launcher (Download/run-npu-on.sh) and by the Magisk module "odinnpu".
# Only for the AYN Odin 3 Portal: chip CQ8725S, kernel 6.6.87-android15-8-maybe-dirty-4k.
KO_SHA=@KO_SHA@
KO=${NPU_KO:-$(dirname "$0")/odin_npu.ko}
LOG=${NPU_LOG:-/storage/emulated/0/Download/OdinNPU/npu-on-result.txt}
say() { echo "$(date '+%F %T') $*" >> "$LOG"; }
cdsp_state() {
  for r in /sys/class/remoteproc/remoteproc*; do
    if [ "$(cat $r/name 2>/dev/null)" = "32300000.remoteproc-cdsp" ]; then cat $r/state; return; fi
  done
  echo absent
}
st=$(cdsp_state)
if [ "$st" = "running" ]; then
  say "NPU already ON"
else
  model=$(getprop ro.soc.model); kr=$(uname -r)
  if [ "$model" != "CQ8725S" ]; then say "STOP: not the Odin 3 chip ($model), nothing loaded"; exit 1; fi
  if [ "$kr" != "6.6.87-android15-8-maybe-dirty-4k" ]; then say "STOP: kernel $kr is not the tested one (firmware update?), module NOT loaded"; exit 1; fi
  if grep -q -E '^(odin_npu|enable_cdsp_kcfi) ' /proc/modules; then say "STOP: module already loaded but NPU is $st"; exit 1; fi
  if [ ! -f "$KO" ]; then say "STOP: $KO missing"; exit 1; fi
  if [ "$(sha256sum "$KO" | cut -d' ' -f1)" != "$KO_SHA" ]; then say "STOP: module file changed, not loaded"; exit 1; fi
  mkdir -p /data/local/tmp/npu
  cp "$KO" /data/local/tmp/npu/odin_npu.ko && chmod 644 /data/local/tmp/npu/odin_npu.ko
  /system/bin/insmod /data/local/tmp/npu/odin_npu.ko; rc=$?
  i=0
  while [ $i -lt 30 ] && [ "$(cdsp_state)" != "running" ]; do sleep 1; i=$((i+1)); done
  st=$(cdsp_state)
  say "insmod rc=$rc, NPU state: $st"
  if [ "$st" != "running" ]; then exit 1; fi
fi
# let apps open the NPU and start Qualcomm's CDSP helper service
chmod 0666 /dev/fastrpc-cdsp 2>/dev/null
start vendor.cdsprpcd 2>/dev/null
sleep 1
say "NPU ON (fastrpc-cdsp $(ls -l /dev/fastrpc-cdsp 2>/dev/null | cut -c1-10), cdsprpcd $(getprop init.svc.vendor.cdsprpcd))"
exit 0
