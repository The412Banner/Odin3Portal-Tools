#!/system/bin/sh
# Odin NPU on: starts the Hexagon NPU (CDSP) until the next restart. Safe to run again.
# Started by the Settings launcher run-npu-on.sh. Do not pick this file itself in Run script as Root:
# that runner sends every line on its own, so the next line stops it and writes Download/OdinNPU-launcher-error.txt.
# Method: runtime CDSP enable from yantalibal-null/Nexagon-sm8750 (Odin 3 Ultra guide).
case "$0" in *npu-on.sh) ;; *) echo "$(date '+%F %T') wrong file picked: pick run-npu-on.sh, not OdinNPU/npu-on.sh" >> /storage/emulated/0/Download/OdinNPU-launcher-error.txt; exit 1;; esac
KO_SHA=a06279d165713227cb8ee0e36967ccb83309278d814de34979953e5253815c1c
KO=${NPU_KO:-$(dirname "$0")/enable_cdsp_own.ko}
LOG=${NPU_LOG:-$(dirname "$0")/npu-on-result.txt}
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
  TMPKO=/data/local/tmp/npu/enable_cdsp_own.ko
  mkdir -p /data/local/tmp/npu
  cp "$KO" "$TMPKO" && chmod 644 "$TMPKO"
  /system/bin/insmod "$TMPKO"; rc=$?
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
