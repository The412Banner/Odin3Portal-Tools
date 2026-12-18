#!/system/bin/sh
# Retroid Pocket Nova NPU on (TEST): starts the Hexagon NPU (CDSP) until the next restart.
# Manual only. Nothing here is installed and nothing runs at boot: the module lives in RAM, the
# NPU state, /dev permissions and properties are lost at restart. Off again = restart the device.
# The only file written outside this folder is a copy of the module in /data/local/tmp/npu-nova
# (insmod from the sdcard is refused); it does nothing by itself.
#
# Run script as Root: pick Documents/run-npu-on.sh (it starts this file). Or with adb:
#   adb push npu_enable.ko npu-on.sh npu-check.sh /data/local/tmp/npu-nova/
#   then in a root shell (pserver):
#   sh /data/local/tmp/npu-nova/npu-on.sh --check    pre-flight only, loads nothing
#   sh /data/local/tmp/npu-nova/npu-on.sh            pre-flight, then load and start
#
# Every check must pass before insmod: root, chip, exact kernel, device-tree node, CDSP firmware
# (cdsp.mbn, or cdsp.mdt with its segments), module checksum. Safe to run again.
# NPU_ROOT, NPU_SLEEP and NPU_INSMOD exist only for tests/test_npu_on.sh.

# The Nova kernel (device-info/uname.txt, firmware RPN_V1.0.0.436) and the build in prebuilt/.
# While either is UNSET the script stops before loading anything.
KERNEL=5.15.123-android13-8-g697b78910a71-dirty
KO_SHA=8e201d74a4959e816de28971fd866c05f38ea6cfcdbbb79a5bce5664feb25dfd

R=${NPU_ROOT:-}
SLEEP=${NPU_SLEEP:-sleep}
INSMOD=${NPU_INSMOD:-/system/bin/insmod}
NODE=$R/proc/device-tree/soc/remoteproc-cdsp@32300000
CDSP_NAME=32300000.remoteproc-cdsp
FW_DIRS="/vendor/firmware_mnt/image /vendor/firmware /odm/firmware /vendor/firmware/image"
DIR=$(cd "$(dirname "$0")" && pwd)
KO=${NPU_KO:-$DIR/npu_enable.ko}
LOG=${NPU_LOG:-$DIR/npu-on-result.txt}
STAGE=$R/data/local/tmp/npu-nova
CHECK_ONLY=0
[ "$1" = "--check" ] && CHECK_ONLY=1

# Run script as Root may stop reading stdout; a later echo would then kill the shell (SIGPIPE)
# before it logs. Ignore SIGPIPE and log first, so every line reaches the log.
trap '' PIPE
say() { echo "$(date '+%F %T') $*" >> "$LOG" 2>/dev/null; echo "$*" 2>/dev/null; }
stop() { say "STOP: $* -- nothing loaded"; exit 1; }
cdsp_dir() { for r in "$R"/sys/class/remoteproc/remoteproc*; do [ "$(cat "$r/name" 2>/dev/null)" = "$CDSP_NAME" ] && { echo "$r"; return; }; done; }
cdsp_state() { r=$(cdsp_dir); [ -n "$r" ] && cat "$r/state" || echo absent; }

# cdsp.mbn, or a split image cdsp.mdt + cdsp.b00 (non-empty). Prints the directory found.
find_fw() {
  for d in $FW_DIRS; do
    d=$R$d
    [ -s "$d/cdsp.mbn" ] && { echo "$d/cdsp.mbn"; return 0; }
    [ -s "$d/cdsp.mdt" ] && [ -s "$d/cdsp.b00" ] && { echo "$d/cdsp.mdt"; return 0; }
  done
  return 1
}

preflight() {
  [ "$(id -u)" = "0" ] || stop "not root (use Run script as Root or a pserver root shell)"
  soc=$(getprop ro.soc.model)
  [ "$soc" = "QCS8550" ] || stop "chip is '$soc', not QCS8550"
  kr=$(uname -r)
  [ "$KERNEL" != "UNSET" ] || stop "no tested kernel set in this script yet (device dump not imported)"
  [ "$kr" = "$KERNEL" ] || stop "kernel $kr is not the tested $KERNEL (firmware update?)"
  [ -d "$NODE" ] || stop "device-tree node ${NODE#"$R"} not found (different device tree)"
  say "device-tree status now: $(tr -d '\0' < "$NODE/status" 2>/dev/null || echo none)"
  fw=$(find_fw) || stop "CDSP firmware (cdsp.mbn or cdsp.mdt+cdsp.b00) not found in: $FW_DIRS"
  say "firmware: ${fw#"$R"}"
  if ! grep -q '^npu_enable ' "$R/proc/modules"; then
    [ -f "$KO" ] || stop "$KO missing"
    [ "$KO_SHA" != "UNSET" ] || stop "no tested module checksum set in this script yet"
    [ "$(sha256sum "$KO" | cut -d' ' -f1)" = "$KO_SHA" ] || stop "module file checksum differs from the tested build"
  fi
}

st=$(cdsp_state)
if [ "$st" = "running" ]; then
  say "NPU already ON"
  [ $CHECK_ONLY = 1 ] && exit 0
else
  preflight
  if [ $CHECK_ONLY = 1 ]; then say "pre-flight OK (NPU state: $st), nothing loaded (--check)"; exit 0; fi
  if ! grep -q '^npu_enable ' "$R/proc/modules"; then
    LOAD=$KO
    if [ "$(cd "$(dirname "$KO")" && pwd)" != "$STAGE" ]; then
      LOAD=$STAGE/npu_enable.ko
      { mkdir -p "$STAGE" && cp "$KO" "$LOAD" && chmod 644 "$LOAD"; } || stop "cannot copy the module to $STAGE"
      [ "$(sha256sum "$LOAD" | cut -d' ' -f1)" = "$KO_SHA" ] || stop "copied module checksum differs"
    fi
    $INSMOD "$LOAD"; rc=$?
    say "insmod rc=$rc"
    [ $rc -eq 0 ] || { say "STOP: insmod failed, see: dmesg | grep npu_enable"; exit 1; }
  fi
  i=0; while [ $i -lt 10 ] && [ -z "$(cdsp_dir)" ]; do $SLEEP 1; i=$((i+1)); done
  r=$(cdsp_dir)
  [ -n "$r" ] || { say "STOP: no NPU processor entry after loading the module"; exit 1; }
  if [ "$(cat "$r/state")" != "running" ]; then
    # Not /sys/kernel/boot_cdsp/boot: on the Nova cdsp_loader only appears after the first start and
    # then ignores further boot requests, so a start after npu-off.sh would never happen.
    echo start > "$r/state"
  fi
  i=0; while [ $i -lt 30 ] && [ "$(cdsp_state)" != "running" ]; do $SLEEP 1; i=$((i+1)); done
  st=$(cdsp_state)
  say "NPU state: $st"
  [ "$st" = "running" ] || exit 1
fi
# Volatile only: /dev is tmpfs and vendor.* (not persist.*) properties are lost at restart.
for d in /dev/adsprpc-smd /dev/fastrpc-cdsp; do chmod 0666 "$R$d" 2>/dev/null; done
setprop vendor.fastrpc.disable.cdsprpcd.daemon 0
start vendor.cdsprpcd 2>/dev/null
$SLEEP 1
# shellcheck disable=SC2012
say "NPU ON (adsprpc-smd $(ls -l "$R"/dev/adsprpc-smd 2>/dev/null | cut -c1-10), fastrpc-cdsp $(ls -l "$R"/dev/fastrpc-cdsp 2>/dev/null | cut -c1-10), cdsprpcd $(getprop init.svc.vendor.cdsprpcd))"
exit 0
