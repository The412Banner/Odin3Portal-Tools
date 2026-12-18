#!/usr/bin/env bash
# Assertions are single-quoted strings run later by check/eval, so SC2016/SC2034 do not apply.
# shellcheck disable=SC2016,SC2034
# End-to-end tests for tools/extract_nova_info.sh and tools/import_nova_dump.sh against a fake
# Nova: a docker container holding a chroot with the device's file layout (procfs/sysfs files,
# firmware, stock modules) and stub Android commands; a fake adb runs commands in that chroot.
# Needs docker (and network for the ACK tag lookup in the import test).
#   bash tests/test_extract_nova_info.sh
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
NOVA=$(cd "${HERE}/.." && pwd)
REPO=$(cd "${NOVA}/.." && pwd)
readonly HERE NOVA REPO
readonly CTR=nova-fake-device-$$
readonly KR=5.15.123-android13-8-gtest
pass=0; fail=0
work=$(mktemp -d)

cleanup() { docker rm -f "${CTR}" >/dev/null 2>&1 || true; rm -rf "${work}"; }
trap cleanup EXIT

dx() { docker exec -i "${CTR}" sh -c "$1"; }

start_device() {
  docker run -d --name "${CTR}" debian:bookworm-slim sleep infinity >/dev/null
  dx "apt-get update -qq >/dev/null && apt-get install -y -qq busybox-static mksh >/dev/null"
}

# Fresh fake device root at /fake: the Odin 2 style "NPU off" state.
make_root() {
  dx 'rm -rf /fake && mkdir -p /fake/bin /fake/system/bin /fake/dev /fake/tmp \
      /fake/proc /fake/sys/firmware/devicetree/base/soc/remoteproc-cdsp@32300000 \
      /fake/sys/firmware/devicetree/base/soc/remoteproc-adsp@30000000 \
      /fake/sys/class/remoteproc/remoteproc0 /fake/vendor/firmware_mnt/image /fake/vendor/lib/modules \
      && cp /bin/busybox /fake/bin/busybox && cp /bin/mksh-static /fake/bin/sh && for c in ls cat tr tar grep echo head sed mkdir sha256sum gzip find; do ln -s busybox /fake/bin/$c; done \
      && ln -s /sys/firmware/devicetree/base /fake/proc/device-tree \
      && printf "no\0" > /fake/sys/firmware/devicetree/base/soc/remoteproc-cdsp@32300000/status \
      && printf "qcom,kalama-cdsp-pas\0" > /fake/sys/firmware/devicetree/base/soc/remoteproc-cdsp@32300000/compatible \
      && printf "okay\0" > /fake/sys/firmware/devicetree/base/soc/remoteproc-adsp@30000000/status \
      && echo 30000000.remoteproc-adsp > /fake/sys/class/remoteproc/remoteproc0/name \
      && echo running > /fake/sys/class/remoteproc/remoteproc0/state \
      && echo fw > /fake/vendor/firmware_mnt/image/cdsp.mbn \
      && printf "CONFIG_MODULES=y\nCONFIG_MODVERSIONS=y\nCONFIG_CFI_CLANG=y\n" | gzip > /fake/proc/config.gz \
      && printf "ffffffc008000000 T _text\n0000000092997ed8 A __crc__printk\n" > /fake/proc/kallsyms \
      && echo "zram 1 0 - Live 0x0" > /fake/proc/modules \
      && mknod -m 666 /fake/dev/null c 1 3'
  docker cp "${REPO}/npu-odin2/prebuilt/npu_enable.ko" "${CTR}:/fake/vendor/lib/modules/stock.ko"
  # mksh is the Android shell; busybox gives the toybox-like tools (it never shadows the stubs)
  # stub Android commands; uid 0 only inside "su -c" / "sudo sh -c" (ROOTED=1)
  dx "cat > /fake/system/bin/getprop <<'EOF'
#!/bin/sh
case \"\$1\" in
  ro.soc.model) echo QCS8550;; ro.product.device) echo nova;; ro.product.model) echo 'Retroid Pocket Nova';;
  ro.build.display.id) echo NOVA-TEST-1;; '') echo '[ro.soc.model]: [QCS8550]';; *) echo;;
esac
EOF
printf '#!/bin/sh\n[ \"\$1\" = -r ] && echo ${KR} || echo Linux localhost ${KR} aarch64\n' > /fake/system/bin/uname
printf '#!/bin/sh\n[ \"\$ROOTED\" = 1 ] && echo 0 || echo 2000\n' > /fake/system/bin/id
printf '#!/bin/sh\necho Enforcing\n' > /fake/system/bin/getenforce
printf '#!/bin/sh\necho \"[    1.0] remoteproc remoteproc0: 30000000.remoteproc-adsp is available\"\n' > /fake/system/bin/dmesg
printf '#!/bin/sh\n[ \"\$1\" = -c ] && ROOTED=1 exec sh -c \"\$2\"\nexit 1\n' > /fake/system/bin/su
printf '#!/bin/sh\n[ \"\$1\" = sh ] && [ \"\$2\" = -c ] && ROOTED=1 exec sh -c \"\$3\"\nexit 1\n' > /fake/system/bin/sudo
chmod 755 /fake/system/bin/*"
}

# fake adb: the host side of "adb get-state / exec-out / pull" against the chroot
make_adb() {
  cat > "${work}/adb" <<EOF
#!/usr/bin/env bash
case "\$1" in
  get-state) echo device;;
  exec-out) docker exec -i -e PATH=/system/bin:/bin "${CTR}" /usr/sbin/chroot /fake /bin/sh -c "\$2";;
  pull) docker cp "${CTR}:/fake\$2" "\$3" >/dev/null;;
  *) exit 1;;
esac
EOF
  chmod +x "${work}/adb"
}

snapshot() { dx 'cd /fake && find . -path ./tmp -prune -o -print0 | sort -z | xargs -0 ls -ld --time-style=+%s.%N 2>/dev/null'; }

run_extract() { # run_extract <name> [ENV=VAL ...] -> out (dir), rc, log
  local name=$1; shift
  out="${work}/${name}"
  set +e
  log=$(cd "${work}" && env ADB="${work}/adb" "$@" bash "${NOVA}/tools/extract_nova_info.sh" "${out}" 2>&1); rc=$?
  set -e
}

check() {
  local name=$1; shift
  if "$@"; then pass=$((pass+1)); printf 'ok   %s\n' "${name}"
  else fail=$((fail+1)); printf 'FAIL %s\n%s\n' "${name}" "${log:-}" | head -40; fi
}
summary_has() { grep -qF -- "$1" "${out}/SUMMARY.txt"; }

start_device; make_adb

# --- happy path: everything collected, every check PASS, device left untouched
make_root; before=$(snapshot)
run_extract ok
after=$(snapshot); diff <(printf "%s\n" "${before}") <(printf "%s\n" "${after}") || true
check "TestExtract_NpuOffDevice_AllChecksPass" eval '[[ ${rc} -eq 0 ]] && ! grep -q "^FAIL\|^WARN" "${out}/SUMMARY.txt"'
check "TestExtract_NpuOffDevice_DumpsRequiredFiles" eval 'grep -q "^CONFIG_MODVERSIONS=y" "${out}/device.config" && [[ -s "${out}/kallsyms.txt" ]] && [[ -f "${out}/modules/vendor/lib/modules/stock.ko" ]] && grep -qx "${KR}" "${out}/kernel-release.txt" && grep -q "ro.product.device: nova" "${out}/info.txt" && grep -q "ro.build.display.id: NOVA-TEST-1" "${out}/info.txt"'
check "TestExtract_NpuOffDevice_RecordsDeviceTreeNode" eval 'grep -q "status: no" "${out}/devicetree-remoteproc.txt" && grep -q "compatible: qcom,kalama-cdsp-pas" "${out}/devicetree-remoteproc.txt" && summary_has "status '\''no'\''"'
check "TestExtract_RootViaSu_UsesSu" eval 'grep -q "root: su -c" "${out}/extract.log"'
check "TestExtract_AnyRun_WritesNothingOnDevice" eval '[[ "${before}" == "${after}" ]]'

# --- firmware missing
make_root; dx 'rm /fake/vendor/firmware_mnt/image/cdsp.mbn'
run_extract nofw
check "TestExtract_FirmwareMissing_ReportsFail" eval '[[ ${rc} -ne 0 ]] && summary_has "FAIL  no cdsp.mbn / cdsp.mdt"'

# --- split firmware in /vendor/firmware counts
make_root; dx 'rm /fake/vendor/firmware_mnt/image/cdsp.mbn; mkdir -p /fake/vendor/firmware; echo h > /fake/vendor/firmware/cdsp.mdt'
run_extract mdt
check "TestExtract_MdtInVendorFirmware_ReportsPass" eval 'summary_has "PASS  CDSP firmware found: /vendor/firmware/cdsp.mdt"'

# --- NPU already enabled
make_root; dx 'mknod /fake/dev/fastrpc-cdsp c 10 99'
run_extract already
check "TestExtract_FastrpcNodeExists_Warns" eval 'summary_has "WARN  /dev/fastrpc-cdsp already exists"'

# --- device-tree node missing
make_root; dx 'rm -r "/fake/sys/firmware/devicetree/base/soc/remoteproc-cdsp@32300000"'
run_extract nonode
check "TestExtract_NodeMissing_ReportsFail" eval '[[ ${rc} -ne 0 ]] && summary_has "FAIL  device-tree node"'

# --- no su: sudo found through ROOT_CMD
make_root; dx 'rm /fake/system/bin/su'
run_extract sudo ROOT_CMD="sudo sh -c"
check "TestExtract_RootCmdSudo_UsesSudo" eval '[[ ${rc} -eq 0 ]] && grep -q "root: sudo sh -c" "${out}/extract.log" && [[ -s "${out}/kallsyms.txt" ]]'

# --- no root at all: reported, not silently ignored
make_root; dx 'rm /fake/system/bin/su /fake/system/bin/sudo'
run_extract noroot
check "TestExtract_NoRoot_Warns" eval 'summary_has "WARN  no root found"'

# --- import: dump -> device.config, device_crcs.json, ack-tag.txt, KERNEL in npu-on.sh (on a copy)
cp -r "${NOVA}" "${work}/npu-nova"; mkdir -p "${work}/npu-odin2/prebuilt"
cp "${REPO}/npu-odin2/prebuilt/npu_enable.ko" "${work}/npu-odin2/prebuilt/"
set +e; log=$(ACK_TAG=android13-5.15-2023-11_r1 bash "${work}/npu-nova/tools/import_nova_dump.sh" "${work}/ok" 2>&1); rc=$?; set -e
check "TestImport_GoodDump_WritesBuildInputs" eval '[[ ${rc} -eq 0 ]] && [[ -s "${work}/npu-nova/device.config" ]] && grep -q "\"_printk\": \"0x92997ed8\"" "${work}/npu-nova/device_crcs.json" && grep -q "^android13-5.15-" "${work}/npu-nova/ack-tag.txt" && grep -qx "KERNEL=${KR}" "${work}/npu-nova/scripts/npu-on.sh"'
check "TestImport_SameCrcsAsOdin2_ReportsCompatible" eval 'grep -q "ABI-compatible" <<< "${log}"'
set +e; log=$(bash "${work}/npu-nova/tools/import_nova_dump.sh" "${work}/nofw" 2>&1); rc=$?; set -e
check "TestImport_DumpWithFail_Refuses" eval '[[ ${rc} -ne 0 ]] && grep -q "FAIL lines" <<< "${log}"'

printf 'passed %d, failed %d\n' "${pass}" "${fail}"
[[ ${fail} -eq 0 ]]
