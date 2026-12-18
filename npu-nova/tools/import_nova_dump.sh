#!/usr/bin/env bash
# Turn the folder written by extract_nova_info.sh into the build inputs in npu-nova/:
#   device.config, device_crcs.json, ack-tag.txt (Android common kernel tag to build against),
#   and the tested kernel release in scripts/npu-on.sh.
#
#   tools/import_nova_dump.sh <dump folder>
#
# ACK_TAG=<tag> skips the online tag lookup.
# Also reports whether the already-tested Odin 2 Portal module would load unchanged (same CRCs).
set -euo pipefail

HERE=$(cd "$(dirname "$0")" && pwd)
NOVA=$(cd "${HERE}/.." && pwd)
readonly HERE NOVA
readonly ODIN2_KO="${NOVA}/../npu-odin2/prebuilt/npu_enable.ko"

main() {
  [[ $# -eq 1 ]] || { printf 'usage: %s <dump folder>\n' "$0" >&2; exit 2; }
  local dump=$1 kr
  local f
  for f in device.config kernel-release.txt SUMMARY.txt; do
    [[ -s "${dump}/${f}" ]] || { printf 'missing %s/%s (run extract_nova_info.sh again)\n' "${dump}" "${f}" >&2; exit 1; }
  done
  kr=$(tr -d '\r\n' < "${dump}/kernel-release.txt")
  [[ "${kr}" =~ ^[0-9]+\.[0-9]+\.[0-9]+-[A-Za-z0-9._-]+$ ]] || { printf 'unexpected kernel release: %s\n' "${kr}" >&2; exit 1; }
  printf '== device pre-check\n'; cat "${dump}/SUMMARY.txt"
  if grep -q '^FAIL' "${dump}/SUMMARY.txt"; then
    printf '\nThe dump has FAIL lines: fix those first (see above).\n' >&2; exit 1
  fi

  printf '\n== kernel %s\n' "${kr}"
  cp "${dump}/device.config" "${NOVA}/device.config"
  local -a ks=()
  [[ -s "${dump}/kallsyms.txt" ]] && ks=(--kallsyms "${dump}/kallsyms.txt")
  python3 "${HERE}/make_device_crcs.py" "${NOVA}/device_crcs.json" "${dump}/modules" "${ks[@]}"

  local tag
  # ACK_TAG overrides the lookup (offline, or to pin a tag by hand)
  tag=${ACK_TAG:-$(python3 "${HERE}/find_ack_tag.py" "${kr}" | tail -1)}
  [[ -n "${tag}" ]] || { printf 'no Android common kernel tag found for %s\n' "${kr}" >&2; exit 1; }
  printf '%s\n' "${tag}" > "${NOVA}/ack-tag.txt"
  printf 'Android common kernel tag: %s (written to ack-tag.txt)\n' "${tag}"

  # tested kernel for the run script (the module checksum is filled in after the device test)
  sed -i.bak "s/^KERNEL=.*/KERNEL=${kr}/" "${NOVA}/scripts/npu-on.sh" && rm -f "${NOVA}/scripts/npu-on.sh.bak"
  printf 'scripts/npu-on.sh: KERNEL=%s\n' "${kr}"

  printf '\n== does the tested Odin 2 Portal module match this kernel?\n'
  if python3 "${HERE}/check_imports.py" "${ODIN2_KO}" "${NOVA}/device_crcs.json"; then
    printf 'Same CRCs: the Odin 2 Portal build is ABI-compatible with this kernel.\n'
  else
    printf 'Different CRCs: build npu-nova/ with the workflow (expected for a different kernel).\n'
  fi
}

main "$@"
