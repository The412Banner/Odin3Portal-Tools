#!/bin/sh
# Assertions are single-quoted strings run later by check/eval, so SC2016 does not apply.
# shellcheck disable=SC2016
# Tests for scripts/npu-on.sh and scripts/npu-off.sh against a fake device: a fake root (NPU_ROOT) holding the
# device-tree node, firmware, /proc/modules and remoteproc, plus stub Android commands on PATH.
# No real waiting: NPU_SLEEP is a stub that plays the remoteproc moving from "start" to "running".
#   sh tests/test_npu_on.sh          (also run under mksh, the Android shell)
set -u
HERE=$(cd "$(dirname "$0")" && pwd)
SCRIPT=$HERE/../scripts/npu-on.sh
SH=${TEST_SH:-sh}
KR=5.15.123-android13-8-gtest
pass=0; fail=0

setup() {
  T=$(mktemp -d); F=$T/root; B=$T/bin
  mkdir -p "$F/proc/device-tree/soc/remoteproc-cdsp@32300000" "$F/vendor/firmware_mnt/image" \
           "$F/sys/class/remoteproc" "$F/dev" "$B" "$T/npu"
  printf 'no\0' > "$F/proc/device-tree/soc/remoteproc-cdsp@32300000/status"
  echo fw > "$F/vendor/firmware_mnt/image/cdsp.mbn"
  : > "$F/proc/modules"
  : > "$F/dev/adsprpc-smd"; chmod 664 "$F/dev/adsprpc-smd"
  cp "$HERE/../scripts/npu-off.sh" "$T/npu/npu-off.sh" 2>/dev/null
  echo "fake module" > "$T/npu/npu_enable.ko"
  ko_sha=$(sha256sum "$T/npu/npu_enable.ko" | cut -d' ' -f1)
  sed -e "s/^KERNEL=.*/KERNEL=$KR/" -e "s/^KO_SHA=.*/KO_SHA=$ko_sha/" "$SCRIPT" > "$T/npu/npu-on.sh"
  printf 'QCS8550' > "$T/soc"; printf '%s' "$KR" > "$T/kr"; printf 0 > "$T/uid"
  cat > "$B/getprop" <<EOF
#!/bin/sh
case "\$1" in ro.soc.model) cat "$T/soc";; init.svc.vendor.cdsprpcd) echo running;; esac
EOF
  cat > "$B/uname" <<EOF
#!/bin/sh
cat "$T/kr"
EOF
  cat > "$B/id" <<EOF
#!/bin/sh
cat "$T/uid"
EOF
  cat > "$B/setprop" <<EOF
#!/bin/sh
echo "setprop \$*" >> "$T/calls"
EOF
  cat > "$B/start" <<EOF
#!/bin/sh
echo "start \$*" >> "$T/calls"
EOF
  cat > "$B/stop" <<EOF
#!/bin/sh
echo "stop \$* (cdsp \$(cat "$F/sys/class/remoteproc/remoteproc3/state" 2>/dev/null))" >> "$T/calls"
EOF
  # insmod: the module creates the CDSP remoteproc (offline) and shows up in /proc/modules
  cat > "$B/insmod" <<EOF
#!/bin/sh
echo "insmod \$*" >> "$T/calls"
mkdir -p "$F/sys/class/remoteproc/remoteproc3"
echo 32300000.remoteproc-cdsp > "$F/sys/class/remoteproc/remoteproc3/name"
echo offline > "$F/sys/class/remoteproc/remoteproc3/state"
echo "npu_enable 16384 0 - Live 0x0" >> "$F/proc/modules"
EOF
  # sleep: time passes; a requested start or stop completes
  cat > "$B/fakesleep" <<EOF
#!/bin/sh
s="$F/sys/class/remoteproc/remoteproc3/state"
[ -f "\$s" ] && [ "\$(cat "\$s")" = start ] && echo running > "\$s"
[ -f "\$s" ] && [ "\$(cat "\$s")" = stop ] && echo offline > "\$s"
exit 0
EOF
  chmod +x "$B"/*
  : > "$T/calls"
}

run() { # run [args] -> sets out, rc
  out=$(PATH="$B:$PATH" NPU_ROOT="$F" NPU_SLEEP="$B/fakesleep" NPU_INSMOD="$B/insmod" \
        NPU_LOG="$T/log" "$SH" "$T/npu/npu-on.sh" "$@" 2>&1); rc=$?
}

run_off() { # run_off -> sets out, rc
  out=$(PATH="$B:$PATH" NPU_ROOT="$F" NPU_SLEEP="$B/fakesleep" NPU_LOG="$T/offlog" "$SH" "$T/npu/npu-off.sh" 2>&1); rc=$?
}
cdsp_state() { cat "$F/sys/class/remoteproc/remoteproc3/state" 2>/dev/null || echo absent; }
dev_mode() { stat -c %a "$F/dev/adsprpc-smd"; }

check() { # check NAME CONDITION...
  name=$1; shift
  if "$@"; then pass=$((pass+1)); echo "ok   $name"; else fail=$((fail+1)); echo "FAIL $name"; echo "     output: $out (rc=$rc)"; fi
}
no_insmod() { ! grep -q '^insmod' "$T/calls"; }
has() { case "$out" in *"$1"*) return 0;; esac; return 1; }
stopped() { [ "$rc" -ne 0 ] && has "STOP" && no_insmod; }

# Each test: Arrange (setup + change one thing), Act (run), Assert (check)
setup; rm "$F/vendor/firmware_mnt/image/cdsp.mbn"; run
check "TestNpuOn_FirmwareMissing_StopsBeforeInsmod" eval 'stopped && has "CDSP firmware"'

setup; rm "$F/vendor/firmware_mnt/image/cdsp.mbn"; echo hdr > "$F/vendor/firmware_mnt/image/cdsp.mdt"; run
check "TestNpuOn_MdtWithoutSegments_StopsBeforeInsmod" eval 'stopped && has "CDSP firmware"'

setup; rm "$F/vendor/firmware_mnt/image/cdsp.mbn"; : > "$F/vendor/firmware_mnt/image/cdsp.mbn"; run
check "TestNpuOn_EmptyFirmwareFile_StopsBeforeInsmod" eval 'stopped && has "CDSP firmware"'

setup; rm "$F/vendor/firmware_mnt/image/cdsp.mbn"; mkdir -p "$F/vendor/firmware"; echo h > "$F/vendor/firmware/cdsp.mdt"; echo s > "$F/vendor/firmware/cdsp.b00"; run
check "TestNpuOn_SplitFirmwareInVendorFirmware_Loads" eval '[ $rc -eq 0 ] && has "firmware: /vendor/firmware/cdsp.mdt" && grep -q "^insmod" "$T/calls"'

setup; sed -i "s/^KERNEL=.*/KERNEL=UNSET/" "$T/npu/npu-on.sh"; run
check "TestNpuOn_KernelUnset_StopsBeforeInsmod" eval 'stopped && has "no tested kernel"'

setup; sed -i "s/^KO_SHA=.*/KO_SHA=UNSET/" "$T/npu/npu-on.sh"; run
check "TestNpuOn_ChecksumUnset_StopsBeforeInsmod" eval 'stopped && has "no tested module checksum"'

setup; printf '5.15.149-android13-8-gother' > "$T/kr"; run
check "TestNpuOn_OtherKernel_StopsBeforeInsmod" eval 'stopped && has "is not the tested"'

setup; printf 'SM8650' > "$T/soc"; run
check "TestNpuOn_OtherChip_StopsBeforeInsmod" eval 'stopped && has "not QCS8550"'

setup; printf 2000 > "$T/uid"; run
check "TestNpuOn_NotRoot_StopsBeforeInsmod" eval 'stopped && has "not root"'

setup; rm -r "$F/proc/device-tree/soc/remoteproc-cdsp@32300000"; run
check "TestNpuOn_NodeMissing_StopsBeforeInsmod" eval 'stopped && has "device-tree node"'

setup; echo "changed" >> "$T/npu/npu_enable.ko"; run
check "TestNpuOn_ModuleChanged_StopsBeforeInsmod" eval 'stopped && has "checksum differs"'

setup; run --check
check "TestNpuOn_CheckMode_PreflightOkAndNothingLoaded" eval '[ $rc -eq 0 ] && has "pre-flight OK" && no_insmod && [ ! -s "$T/calls" ]'

setup; run
check "TestNpuOn_AllChecksPass_LoadsAndStartsNpu" eval '[ $rc -eq 0 ] && has "NPU state: running" && has "NPU ON" && grep -q "^insmod " "$T/calls" && grep -q "^start vendor.cdsprpcd" "$T/calls"'

# Run script as Root starts it from Documents (sdcard): the module is loaded from a copy in /data/local/tmp
setup; run
check "TestNpuOn_ModuleOutsideTmp_LoadsVerifiedCopyFromDataLocalTmp" eval '[ $rc -eq 0 ] && grep -qx "insmod $F/data/local/tmp/npu-nova/npu_enable.ko" "$T/calls" && cmp -s "$T/npu/npu_enable.ko" "$F/data/local/tmp/npu-nova/npu_enable.ko"'

setup; run; : > "$T/calls"; run
check "TestNpuOn_AlreadyRunning_DoesNotLoadAgain" eval '[ $rc -eq 0 ] && has "NPU already ON" && no_insmod'

setup; cat > "$B/fakesleep" <<'EOF'
#!/bin/sh
exit 0
EOF
run
check "TestNpuOn_ProcessorNeverStarts_ExitsWithError" eval '[ $rc -ne 0 ] && has "NPU state: start" && ! has "NPU ON"'

# Run script as Root may stop reading stdout: the log must still get every line (log first, then stdout)
setup; out=$(PATH="$B:$PATH" NPU_ROOT="$F" NPU_SLEEP="$B/fakesleep" NPU_INSMOD="$B/insmod" NPU_LOG="$T/log" "$SH" "$T/npu/npu-on.sh" --check 2>&1 | (read -r first; echo "$first")); rc=0
check "TestNpuOn_ReaderStopsAfterFirstLine_LogStillComplete" eval 'grep -q "pre-flight OK" "$T/log"'

# The launchers must not depend on anyone reading the script's stdout
check "TestLaunchers_RunNpuOnSh_DiscardStdout" eval '[ "$(grep -c "npu-on.sh\"* *[-a-z]* *> */dev/null" "$HERE/../scripts/run-npu-on.sh" "$HERE/../scripts/run-npu-preflight.sh" | grep -c ":1$")" = 2 ]'

# Run script as Root runs each launcher line as its own command (hence the "cd" on every line):
# simulate that, with the NovaNPU folder in Documents, and check the result file is the real one.
launcher_lines() { # launcher_lines FILE DOWNLOAD -> runs every non-comment line in its own sh
  sed -e "s#/storage/emulated/0/Documents#$2#g" -e "s#/system/bin/sh#sh#g" "$1" | grep -v '^#' | while IFS= read -r line; do sh -c "$line"; done
}
L=$(mktemp -d); mkdir -p "$L/dl/NovaNPU"; printf 'echo "NPU: ON"\n' > "$L/dl/NovaNPU/npu-check.sh"
launcher_lines "$HERE/../scripts/run-npu-check.sh" "$L/dl"; out=$(cat "$L/dl/NovaNPU-check.txt"); rc=0
check "TestLaunchers_RunNpuCheckLineByLine_KeepsReport" eval 'has "NPU: ON" && ! has "not found"'
rm -r "$L/dl/NovaNPU"; launcher_lines "$HERE/../scripts/run-npu-check.sh" "$L/dl"; out=$(cat "$L/dl/NovaNPU-check.txt"); rc=0
check "TestLaunchers_RunNpuCheckNoFolder_SaysNotFound" eval 'has "not found"'
for l in run-npu-on run-npu-preflight; do
  rm -rf "$L/dl"; mkdir -p "$L/dl/NovaNPU"; printf 'echo "ran $*" > "$(dirname "$0")/ran.txt"\n' > "$L/dl/NovaNPU/npu-on.sh"
  launcher_lines "$HERE/../scripts/$l.sh" "$L/dl"; out="$(cat "$L/dl/NovaNPU/ran.txt" 2>&1) $(ls "$L/dl")"; rc=0
  check "TestLaunchers_${l}LineByLine_RunsOnceWithoutError" eval '[ -f "$L/dl/NovaNPU/ran.txt" ] && ! has "launcher-error"'
done
rm -rf "$L"

# On the Nova, cdsp_loader creates /sys/kernel/boot_cdsp/boot once our module adds the CDSP device,
# and then ignores further boot requests: a start after npu-off must go through the remoteproc state.
setup; run; run_off; mkdir -p "$F/sys/kernel/boot_cdsp"; : > "$F/sys/kernel/boot_cdsp/boot"; run
check "TestNpuOn_AfterOffWithBootCdspPresent_StartsThroughRemoteprocState" eval '[ $rc -eq 0 ] && has "NPU state: running" && [ "$(cdsp_state)" = running ] && [ ! -s "$F/sys/kernel/boot_cdsp/boot" ]'

# --- npu-off.sh
setup; run; : > "$T/calls"; run_off
check "TestNpuOff_Running_StopsHelperThenProcessorAndRestoresDevMode" eval '[ $rc -eq 0 ] && has "NPU OFF" && [ "$(cdsp_state)" = offline ] && grep -qx "stop vendor.cdsprpcd (cdsp running)" "$T/calls" && [ "$(dev_mode)" = 664 ]'

setup; run_off
check "TestNpuOff_NeverStarted_SaysAlreadyOffAndChangesNothing" eval '[ $rc -eq 0 ] && has "already OFF" && [ ! -s "$T/calls" ] && [ "$(dev_mode)" = 664 ]'

setup; run; : > "$T/calls"; printf 2000 > "$T/uid"; run_off
check "TestNpuOff_NotRoot_ChangesNothing" eval '[ $rc -ne 0 ] && has "not root" && [ ! -s "$T/calls" ] && [ "$(cdsp_state)" = running ]'

setup; run; printf '#!/bin/sh\nexit 0\n' > "$B/fakesleep"; run_off
check "TestNpuOff_ProcessorDoesNotStop_ReportsFailure" eval '[ $rc -ne 0 ] && ! has "NPU OFF" && has "still"'

setup; run; run_off; : > "$T/calls"; run
check "TestNpuOnOffOn_SecondStart_RunsAgainWithoutSecondInsmod" eval '[ $rc -eq 0 ] && has "NPU state: running" && has "NPU ON" && [ "$(cdsp_state)" = running ] && no_insmod && [ "$(dev_mode)" = 666 ]'

setup; run; out=$(PATH="$B:$PATH" NPU_ROOT="$F" NPU_SLEEP="$B/fakesleep" NPU_LOG="$T/offlog" "$SH" "$T/npu/npu-off.sh" 2>&1 | (read -r first; echo "$first")); rc=0
check "TestNpuOff_ReaderStopsAfterFirstLine_LogStillComplete" eval 'grep -q "NPU OFF" "$T/offlog"'

L=$(mktemp -d); mkdir -p "$L/dl/NovaNPU"; printf 'echo "ran $*" > "$(dirname "$0")/ran.txt"\n' > "$L/dl/NovaNPU/npu-off.sh"
launcher_lines "$HERE/../scripts/run-npu-off.sh" "$L/dl"; out="$(cat "$L/dl/NovaNPU/ran.txt" 2>&1) $(ls "$L/dl")"; rc=0
check "TestLaunchers_run-npu-offLineByLine_RunsOnceWithoutError" eval '[ -f "$L/dl/NovaNPU/ran.txt" ] && ! has "launcher-error"'
rm -rf "$L"

echo "passed $pass, failed $fail"
[ "$fail" -eq 0 ]
