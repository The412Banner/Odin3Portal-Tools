#!/bin/sh
# Rebuild enable_cdsp_own.ko from the original source (src/, from yantalibal-null/Nexagon-sm8750)
# with the guide's commands, and compare it with the shipped, device-tested prebuilt/enable_cdsp_own.ko.
# The release always ships the prebuilt file. Needs clang, ld.lld, llvm-objcopy (version 21.1.8 = byte-identical).
set -eu
OUT=${OUT:-out}
CLANG=${CLANG:-clang}; LLD=${LLD:-ld.lld}; OBJCOPY=${OBJCOPY:-llvm-objcopy}
mkdir -p "$OUT"
$CLANG --target=aarch64-linux-gnu -ffreestanding -fno-builtin -fno-stack-protector -O2 -c src/mod.c -o "$OUT/mod.o"
$CLANG --target=aarch64-linux-gnu -c src/mod_meta.S -o "$OUT/mod_meta.o"
$LLD -r "$OUT/mod_meta.o" "$OUT/mod.o" -o "$OUT/enable_cdsp_kcfi.ko"
$OBJCOPY --remove-section=.llvm_addrsig --remove-section=.comment --remove-section=.note.GNU-stack \
  "$OUT/enable_cdsp_kcfi.ko" "$OUT/enable_cdsp_rebuilt.ko"
rm -f "$OUT/mod.o" "$OUT/mod_meta.o" "$OUT/enable_cdsp_kcfi.ko"
A=$(sha256sum "$OUT/enable_cdsp_rebuilt.ko" | cut -d' ' -f1)
B=$(sha256sum prebuilt/enable_cdsp_own.ko | cut -d' ' -f1)
echo "rebuilt  $A ($($CLANG --version | head -1))"
echo "prebuilt $B"
if [ "$A" = "$B" ]; then echo "REPRODUCED: the source builds the exact shipped module"; else echo "NOT byte-identical (compiler differs); the release ships the device-tested prebuilt"; fi
