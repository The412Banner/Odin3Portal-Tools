#!/system/bin/sh
# Retroid Pocket Nova NPU off (TEST): stops the Hexagon NPU (CDSP) without a restart. Safe to run again.
# Run script as Root: pick Documents/run-npu-off.sh (it starts this file). Or in a root shell (pserver):
#   sh /data/local/tmp/npu-nova/npu-off.sh
#
# Stops cdsprpcd (nothing uses the NPU any more), then the CDSP processor (powered down, firmware
# unloaded), and puts /dev/adsprpc-smd back to its stock mode 0664. npu_enable.ko stays loaded but
# idle: the device tree points at its "okay" string, so unloading it could crash the kernel.
# npu-on.sh starts the NPU again; a restart restores full stock (module gone too).
# NPU_ROOT and NPU_SLEEP exist only for tests/test_npu_on.sh.

R=${NPU_ROOT:-}
SLEEP=${NPU_SLEEP:-sleep}
CDSP_NAME=32300000.remoteproc-cdsp
DIR=$(cd "$(dirname "$0")" && pwd)
LOG=${NPU_LOG:-$DIR/npu-off-result.txt}

# Run script as Root may stop reading stdout: ignore SIGPIPE and log first (see npu-on.sh).
trap '' PIPE
say() { echo "$(date '+%F %T') $*" >> "$LOG" 2>/dev/null; echo "$*" 2>/dev/null; }
cdsp_dir() { for r in "$R"/sys/class/remoteproc/remoteproc*; do [ "$(cat "$r/name" 2>/dev/null)" = "$CDSP_NAME" ] && { echo "$r"; return; }; done; }
cdsp_state() { r=$(cdsp_dir); [ -n "$r" ] && cat "$r/state" || echo absent; }

[ "$(id -u)" = "0" ] || { say "STOP: not root (use Run script as Root or a pserver root shell) -- nothing changed"; exit 1; }
st=$(cdsp_state)
if [ "$st" != "running" ]; then say "NPU already OFF (state: $st)"; exit 0; fi

stop vendor.cdsprpcd 2>/dev/null
r=$(cdsp_dir)
echo stop > "$r/state"
i=0; while [ $i -lt 15 ] && [ "$(cdsp_state)" != "offline" ]; do $SLEEP 1; i=$((i+1)); done
st=$(cdsp_state)
say "NPU state: $st"
if [ "$st" != "offline" ]; then say "NPU still $st after stop request; restart the device to turn it off"; exit 1; fi
chmod 0664 "$R/dev/adsprpc-smd" 2>/dev/null
# shellcheck disable=SC2012
say "NPU OFF (adsprpc-smd $(ls -l "$R"/dev/adsprpc-smd 2>/dev/null | cut -c1-10), cdsprpcd $(getprop init.svc.vendor.cdsprpcd), npu_enable stays loaded, idle)"
exit 0
