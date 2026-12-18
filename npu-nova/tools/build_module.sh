#!/bin/sh
# Build npu_enable.ko against an Android common kernel tree with a device's own config and CRCs.
# Used by .github/workflows/build-npu-nova.yml (and locally, see README).
#   build_module.sh <kernel source dir> <device dir with device.config + device_crcs.json> <module src dir>
# Needs clang/lld/llvm 14 on PATH (the QCS8550 5.15 GKI kernels are built with Android clang 14.0.7).
set -eu
KSRC=$(cd "$1" && pwd); DEV=$(cd "$2" && pwd); SRC=$(cd "$3" && pwd)
HERE=$(cd "$(dirname "$0")" && pwd)
for f in device.config device_crcs.json; do
  [ -s "$DEV/$f" ] || { echo "missing $DEV/$f: import the device dump first (tools/import_nova_dump.sh)"; exit 1; }
done
M="make -C $KSRC ARCH=arm64 LLVM=1 LLVM_IAS=1"
clang --version | head -1
grep -m1 '^SUBLEVEL' "$KSRC/Makefile"
cp "$DEV/device.config" "$KSRC/.config"
$M olddefconfig
"$KSRC/scripts/config" --file "$KSRC/.config" --disable TRIM_UNUSED_KSYMS
$M olddefconfig
for o in CFI_CLANG LTO_CLANG_THIN SHADOW_CALL_STACK KASAN_HW_TAGS MODVERSIONS STACKPROTECTOR_STRONG; do
  if grep -q "^CONFIG_$o=y" "$DEV/device.config" && ! grep -q "^CONFIG_$o=y" "$KSRC/.config"; then
    echo "CONFIG_$o is set on the device but was lost by olddefconfig (wrong kernel tag?)"; exit 1
  fi
done
$M modules_prepare -j"$(nproc)"
python3 - "$DEV/device_crcs.json" "$KSRC/Module.symvers" <<'PY'
import json, sys
crcs = json.load(open(sys.argv[1]))
with open(sys.argv[2], "w") as f:
    for sym, crc in sorted(crcs.items()):
        f.write(f"0x{int(crc, 16):08x}\t{sym}\tvmlinux\tEXPORT_SYMBOL\t\n")
PY
$M M="$SRC" clean
$M M="$SRC" modules
python3 "$HERE/check_imports.py" "$SRC/npu_enable.ko" "$DEV/device_crcs.json"
sha256sum "$SRC/npu_enable.ko"
