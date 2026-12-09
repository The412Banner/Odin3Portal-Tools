#!/bin/sh
# Build odin_npu.ko (cross, no kernel tree) and check the result. Needs clang, ld.lld, llvm-objcopy, llvm-objdump.
set -eu
OUT=${OUT:-out}
mkdir -p "$OUT"
CFLAGS="--target=aarch64-linux-gnu -O2 -ffreestanding -fno-builtin -fno-stack-protector \
 -mgeneral-regs-only -ffixed-x18 -fno-asynchronous-unwind-tables -fno-unwind-tables -fno-PIC"
clang $CFLAGS -c src/odin_npu.c -o "$OUT/odin_npu.o"
clang --target=aarch64-linux-gnu -c src/kmi_odin3portal.S -o "$OUT/kmi.o"
ld.lld -r "$OUT/kmi.o" "$OUT/odin_npu.o" -o "$OUT/odin_npu.full.ko"
llvm-objcopy --remove-section=.llvm_addrsig --remove-section=.comment --remove-section=.note.GNU-stack \
  "$OUT/odin_npu.full.ko" "$OUT/odin_npu.ko"
rm -f "$OUT/odin_npu.o" "$OUT/kmi.o" "$OUT/odin_npu.full.ko"

# checks
D=$(llvm-objdump -d --no-show-raw-insn --no-leading-addr "$OUT/odin_npu.ko" | grep -v -E "^\s*$|>:$|^Disassembly|file format")
echo "$D" | grep -q "36b1c5a6" || { echo "FAIL: kCFI hash missing"; exit 1; }
BAD=$(echo "$D" | grep -E "[[:space:],\[]([xw]18)([[:space:],\]]|$)" || true)
[ -z "$BAD" ] || { echo "FAIL: x18 used (shadow call stack register):"; echo "$BAD"; exit 1; }
BAD=$(echo "$D" | grep -v -E "^[[:space:]]*\.word" | grep -E "[[:space:],\[{]([qdshv][0-9]{1,2})(\.[0-9a-z]+)?([[:space:],\]}]|$)" || true)
[ -z "$BAD" ] || { echo "FAIL: FP/SIMD register used:"; echo "$BAD"; exit 1; }
U=$(llvm-objdump -t "$OUT/odin_npu.ko" | awk '$0 ~ /\*UND\*/ {print $NF}' | sort | tr '\n' ' ')
[ "$U" = "_printk of_find_node_opts_by_path of_find_property of_platform_device_create " ] || { echo "FAIL: unexpected imports: $U"; exit 1; }
R=$(llvm-objdump -r "$OUT/odin_npu.ko" | awk '/RELOCATION RECORDS FOR \[\.gnu\.linkonce\.this_module\]/{f=1;next} /RELOCATION RECORDS/{f=0} f && $3=="init_module"{print $1}')
[ "$R" = "0000000000000188" ] || { echo "FAIL: init_module not at 0x188 ($R)"; exit 1; }
echo "OK: $OUT/odin_npu.ko $(sha256sum "$OUT/odin_npu.ko" | cut -d' ' -f1)"
