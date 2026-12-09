#!/system/bin/sh
# Odin NPU on: starts the Hexagon NPU (CDSP) until the next restart. Safe to run again.
# Used by the Settings launcher (Download/run-npu-on.sh) and the Magisk module "odinnpu".
# Method: runtime CDSP enable from yantalibal-null/Nexagon-sm8750 (Odin 3 Ultra guide).
KO_SHA=a06279d165713227cb8ee0e36967ccb83309278d814de34979953e5253815c1c
KO=${NPU_KO:-$(dirname "$0")/enable_cdsp_own.ko}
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
  if [ "$kr" != "6.6.87-android15-8-maybe-dirty-4k" ]; then say "STOP: kernel $kr is new (firmware update?), module NOT loaded"; exit 1; fi
  if grep -q '^enable_cdsp_kcfi ' /proc/modules; then say "STOP: module already loaded but NPU is $st"; exit 1; fi
  if [ ! -f "$KO" ]; then say "STOP: $KO missing"; exit 1; fi
  if [ "$(sha256sum "$KO" | cut -d' ' -f1)" != "$KO_SHA" ]; then say "STOP: module file changed, not loaded"; exit 1; fi
  mkdir -p /data/local/tmp/npu
  cp "$KO" /data/local/tmp/npu/enable_cdsp_own.ko && chmod 644 /data/local/tmp/npu/enable_cdsp_own.ko
  /system/bin/insmod /data/local/tmp/npu/enable_cdsp_own.ko; rc=$?
  i=0
  while [ $i -lt 30 ] && [ "$(cdsp_state)" != "running" ]; do sleep 1; i=$((i+1)); done
  st=$(cdsp_state)
  say "insmod rc=$rc, NPU state: $st"
  if [ "$st" != "running" ]; then exit 1; fi
fi
chmod 0666 /dev/fastrpc-cdsp 2>/dev/null
start vendor.cdsprpcd 2>/dev/null
sleep 1
say "NPU ON (fastrpc-cdsp $(ls -l /dev/fastrpc-cdsp 2>/dev/null | cut -c1-10), cdsprpcd $(getprop init.svc.vendor.cdsprpcd))"
exit 0
