#!/usr/bin/env bash
# Retroid Pocket Nova: collect everything needed to build and test npu_enable.ko for this device.
# Run on a computer with adb, the Nova connected (USB debugging on):
#
#   ./extract_nova_info.sh [output folder]
#
# READ-ONLY: it only reads from the device (getprop, uname, ls, cat, tar to stdout, dmesg).
# Nothing is written, installed, loaded or started on the device.
#
# Root: needed for /proc/kallsyms, dmesg and some module folders. Tried in order:
# adb shell already root, "su -c", "su 0 sh -c", "sudo sh -c". Set ROOT_CMD to the Nova's own
# form if none of these works, e.g.  ROOT_CMD="sudo sh -c" ./extract_nova_info.sh
# (the device command is appended in single quotes). Several devices: set ANDROID_SERIAL.
#
# Send the whole output folder (zip it) back; tools/import_nova_dump.sh reads it.
set -euo pipefail

readonly NODE_PATH="/proc/device-tree/soc/remoteproc-cdsp@32300000"
readonly DT_SOC="/sys/firmware/devicetree/base/soc"
readonly FW_DIRS="/vendor/firmware_mnt/image /vendor/firmware /odm/firmware /vendor/firmware/image"
readonly MODULE_DIRS="vendor/lib/modules vendor_dlkm/lib/modules system_dlkm/lib/modules lib/modules"
readonly ADB=${ADB:-adb}
readonly ADB_TIMEOUT=${ADB_TIMEOUT:-60}

out=${1:-nova-dump-$(date +%Y%m%d-%H%M%S)}
root_prefix=""
results=()

log() { printf '%s\n' "$*" | tee -a "${out}/extract.log"; }
result() { results+=("$1  $2"); log "$1  $2"; }

# adb with a time limit where the host has one (a sudo password prompt would otherwise hang)
adb_run() {
  if command -v timeout >/dev/null 2>&1; then
    timeout "${ADB_TIMEOUT}" "${ADB}" "$@" </dev/null
  else
    "${ADB}" "$@" </dev/null
  fi
}

# Device commands are wrapped in single quotes, so they must not contain any.
# Device reads never abort the run (pipefail): every result is judged by its content.
as_user() { adb_run exec-out "$1" || true; }
as_root() {
  case "$1" in *"'"*) printf 'internal error: single quote in device command\n' >&2; exit 2;; esac
  if [[ -z "${root_prefix}" ]]; then adb_run exec-out "$1" || true; else adb_run exec-out "${root_prefix} '$1'" || true; fi
}

find_root() {
  local uid cand
  uid=$(as_user "id -u" 2>/dev/null | tr -d '\r\n' || true)
  if [[ "${uid}" == "0" ]]; then root_prefix=""; return 0; fi
  local -a cands=("su -c" "su 0 sh -c" "sudo sh -c")
  [[ -n "${ROOT_CMD:-}" ]] && cands=("${ROOT_CMD}")
  for cand in "${cands[@]}"; do
    uid=$(adb_run exec-out "${cand} 'id -u'" 2>/dev/null | tr -d '\r\n' || true)
    if [[ "${uid}" == "0" ]]; then root_prefix="${cand}"; return 0; fi
  done
  return 1
}

main() {
  command -v "${ADB}" >/dev/null 2>&1 || { printf 'adb not found (install Android platform-tools)\n' >&2; exit 1; }
  mkdir -p "${out}"
  : > "${out}/extract.log"
  local state
  state=$(adb_run get-state 2>&1 | tr -d '\r' || true)
  [[ "${state}" == "device" ]] || { log "FAIL  no device ready (adb get-state: ${state}); one device only, or set ANDROID_SERIAL"; exit 1; }

  local have_root=1
  if find_root; then
    log "root: ${root_prefix:-adb shell is root}"
  else
    have_root=0
    result "WARN" "no root found (tried adb shell, su -c, su 0 sh -c, sudo sh -c; set ROOT_CMD): kallsyms/dmesg will be incomplete"
  fi

  # 1. identity
  {
    printf 'uname -r: %s\n' "$(as_user 'uname -r' | tr -d '\r')"
    printf 'uname -a: %s\n' "$(as_user 'uname -a' | tr -d '\r')"
    local p
    for p in ro.product.device ro.product.model ro.product.manufacturer ro.build.display.id \
             ro.build.fingerprint ro.build.version.release ro.soc.model ro.soc.manufacturer \
             ro.board.platform ro.boot.hardware ro.build.type; do
      printf '%s: %s\n' "${p}" "$(as_user "getprop ${p}" | tr -d '\r')"
    done
    printf 'selinux: %s\n' "$(as_user 'getenforce' 2>&1 | tr -d '\r')"
    printf 'root via: %s\n' "${root_prefix:-adb shell (uid 0)}"
  } > "${out}/info.txt"
  as_user "getprop" | tr -d '\r' > "${out}/getprop.txt"
  local kr soc
  kr=$(as_user 'uname -r' | tr -d '\r\n')
  soc=$(as_user 'getprop ro.soc.model' | tr -d '\r\n')
  printf '%s\n' "${kr}" > "${out}/kernel-release.txt"
  log "kernel: ${kr}   device: $(as_user 'getprop ro.product.device' | tr -d '\r\n')   build: $(as_user 'getprop ro.build.display.id' | tr -d '\r\n')"
  if [[ "${soc}" == "QCS8550" ]]; then result "PASS" "chip ${soc}"; else result "FAIL" "chip is '${soc}', expected QCS8550"; fi
  case "${kr}" in
    5.15.*-android1[34]-*) result "PASS" "kernel ${kr} is an Android 5.15 GKI kernel";;
    *) result "WARN" "kernel ${kr} is not android13/14-5.15 like the Odin 2 Portal (build workflow needs another ACK tag)";;
  esac

  # 2. NPU already on?
  as_root "ls -l /dev/fastrpc-* /dev/adsprpc-* 2>&1; echo; for r in /sys/class/remoteproc/remoteproc*; do echo \$r \$(cat \$r/name 2>/dev/null) \$(cat \$r/state 2>/dev/null) \$(cat \$r/firmware 2>/dev/null); done; echo; ls -l /sys/kernel/boot_cdsp 2>&1; echo; cat /sys/module/firmware_class/parameters/path 2>&1" \
    | tr -d '\r' > "${out}/npu-state.txt"
  if grep -q '^c.* /dev/fastrpc-cdsp$' "${out}/npu-state.txt"; then
    result "WARN" "/dev/fastrpc-cdsp already exists: the NPU may already be enabled (no module needed?)"
  else
    result "PASS" "/dev/fastrpc-cdsp does not exist (NPU not enabled yet)"
  fi
  if grep -q 'remoteproc-cdsp running' "${out}/npu-state.txt"; then
    result "WARN" "CDSP remoteproc is already running"
  fi

  # 3. CDSP firmware
  as_root "for d in ${FW_DIRS}; do echo \"== \$d\"; ls -l \$d/cdsp* 2>&1; done" | tr -d '\r' > "${out}/firmware.txt"
  # ls -l prints the full path: match the file name after the last "/"
  if grep -qE '^-.*/cdsp\.(mbn|mdt)$' "${out}/firmware.txt"; then
    result "PASS" "CDSP firmware found: $(grep -E '^-.*/cdsp\.(mbn|mdt)$' "${out}/firmware.txt" | awk '{print $NF}' | tr '\n' ' ')"
  else
    result "FAIL" "no cdsp.mbn / cdsp.mdt in ${FW_DIRS}: the NPU cannot start without its firmware"
  fi

  # 4. kernel config
  if as_root "cat /proc/config.gz" > "${out}/config.gz" && [[ -s "${out}/config.gz" ]] && gzip -dc "${out}/config.gz" > "${out}/device.config" 2>/dev/null; then
    result "PASS" "device.config ($(grep -c '^CONFIG_' "${out}/device.config") options)"
    local o
    for o in MODVERSIONS MODULES CFI_CLANG QCOM_Q6V5_PAS; do
      log "      CONFIG_${o}: $(grep -E "^(# )?CONFIG_${o}[= ]" "${out}/device.config" | head -1 || printf 'not set')"
    done
  else
    rm -f "${out}/device.config"
    result "FAIL" "/proc/config.gz not readable"
  fi

  # 5. symbols and stock modules (for the modversions CRCs)
  as_root "cat /proc/kallsyms" | tr -d '\r' > "${out}/kallsyms.txt" || true
  if [[ -s "${out}/kallsyms.txt" ]]; then
    local zero
    zero=$(head -1 "${out}/kallsyms.txt" | grep -c '^0\{16\} ' || true)
    result "PASS" "kallsyms: $(wc -l < "${out}/kallsyms.txt" | tr -d ' ') symbols, $(grep -c ' __crc_' "${out}/kallsyms.txt" || true) __crc_ entries$( [[ "${zero}" == "1" ]] && printf ' (addresses hidden by kptr_restrict)')"
  else
    result "FAIL" "/proc/kallsyms not readable"
  fi
  local present
  present=$(as_root "for d in ${MODULE_DIRS}; do [ -d /\$d ] && echo \$d; done; true" | tr -d '\r' | tr '\n' ' ')
  mkdir -p "${out}/modules"
  if [[ -n "${present// /}" ]]; then
    # one tar stream as root (some folders are root-only); -h follows the vendor/lib/modules symlink
    as_root "tar -chf - -C / ${present}" | tar -xf - -C "${out}/modules" 2>/dev/null || true
    if [[ -z "$(find "${out}/modules" -name '*.ko' -print -quit)" ]]; then
      local d
      for d in ${present}; do adb_run pull "/${d}" "${out}/modules/${d}" >/dev/null 2>&1 || true; done
    fi
  fi
  local nko
  nko=$(find "${out}/modules" -name '*.ko' | wc -l | tr -d ' ')
  if [[ "${nko}" -gt 0 ]]; then result "PASS" "${nko} stock .ko modules pulled from: ${present}"; else result "FAIL" "no stock .ko modules pulled (looked in: ${MODULE_DIRS})"; fi
  as_user "cat /proc/modules" | tr -d '\r' > "${out}/proc-modules.txt" || true

  # 6. device tree: CDSP node and all remoteproc nodes under /soc
  as_root "for n in ${DT_SOC}/*; do case \$n in *remoteproc*|*cdsp*|*nsp*) ;; *) continue;; esac; [ -d \$n ] || continue; echo \"== \$n\"; for f in status compatible firmware-name qcom,firmware-name; do [ -f \$n/\$f ] && echo \"  \$f: \$(tr \"\\000\" \" \" < \$n/\$f)\"; done; done" \
    | tr -d '\r' > "${out}/devicetree-remoteproc.txt" || true
  as_root "tar -cf - -C ${DT_SOC} remoteproc-cdsp@32300000 2>/dev/null" > "${out}/devicetree-cdsp-node.tar" || true
  local status
  status=$(as_root "if [ ! -d ${NODE_PATH} ]; then echo MISSING; elif [ -f ${NODE_PATH}/status ]; then tr -d \"\\000\" < ${NODE_PATH}/status; else echo NO-STATUS; fi" | tr -d '\r\n')
  case "${status}" in
    NO-STATUS) result "FAIL" "device-tree node ${NODE_PATH} has no status property (npu_enable.ko would refuse: nothing to change)";;
    MISSING) result "FAIL" "device-tree node ${NODE_PATH} missing: npu_enable.c needs another node path (see devicetree-remoteproc.txt)";;
    okay|ok) result "WARN" "device-tree node ${NODE_PATH} is already '${status}' (NPU not disabled the Odin 2 way?)";;
    *) result "PASS" "device-tree node ${NODE_PATH} present, status '${status}' (module will set 'okay')";;
  esac

  # 7. kernel log
  if [[ "${have_root}" == "1" ]]; then
    as_root "dmesg" | tr -d '\r' | grep -iE 'cdsp|remoteproc|fastrpc|adsprpc|q6v5|npu' > "${out}/dmesg-cdsp.txt" || true
  fi

  (cd "${out}" && find . -type f ! -name 'SHA256SUMS*' ! -path './modules/*' -exec sha256sum {} + > ../.nova-sums.tmp 2>/dev/null; mv ../.nova-sums.tmp SHA256SUMS) || true
  {
    printf 'Retroid Pocket Nova NPU pre-check  %s\n' "$(date '+%F %T')"
    printf '%s\n' "${results[@]}"
  } > "${out}/SUMMARY.txt"
  printf '\n'; cat "${out}/SUMMARY.txt"
  printf '\nDone. Zip and send the folder: %s\n' "${out}"
  if grep -q '^FAIL' "${out}/SUMMARY.txt"; then return 1; fi
  return 0
}

main "$@"
