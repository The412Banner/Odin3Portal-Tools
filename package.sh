#!/bin/sh
# Build and package both releases into out/npu and out/root. Used by .github/workflows/build.yml.
set -eu
NPU_VERSION=${NPU_VERSION:-v1.0.0}
ROOTKIT_VERSION=${ROOTKIT_VERSION:-v1.0.0}
rm -rf out; mkdir -p out/npu out/root out/stage

zipdir() { python3 - "$1" "$2" <<'PY'
import os, sys, zipfile
src, dst = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(dst, "w", zipfile.ZIP_DEFLATED) as z:
    for root, dirs, files in sorted(os.walk(src)):
        dirs.sort()
        for f in sorted(files):
            p = os.path.join(root, f)
            i = zipfile.ZipInfo(os.path.relpath(p, src), date_time=(2026, 1, 1, 0, 0, 0))
            i.external_attr = (0o755 if os.access(p, os.X_OK) else 0o644) << 16
            i.compress_type = zipfile.ZIP_DEFLATED
            z.writestr(i, open(p, "rb").read())
PY
}
fill() { # fill FILE VERSION > out : replace @VERSION@ and @DISCLAIMER@
  python3 -c "import sys; t=open(sys.argv[1]).read().replace('@VERSION@',sys.argv[2]).replace('@DISCLAIMER@',open('DISCLAIMER.txt').read().strip()); sys.stdout.write(t)" "$1" "$2"
}

# checks: shell syntax, launcher lines short enough for AYN's runner (it cuts at 256 chars)
for f in npu/settings/*.sh npu/magisk/*.sh root/*.sh root/RetroidRoot/tools/*.sh; do sh -n "$f"; done
for f in root/run-*.sh npu/settings/run-*.sh; do
  awk -v f="$f" 'length($0) > 250 { print "line too long in " f; bad = 1 } END { exit bad }' "$f"
done

# NPU: ship the exact device-tested files (checked against npu/TESTED.sha256)
(cd npu && sha256sum -c TESTED.sha256)
(cd npu && OUT=../out/stage sh build.sh) || echo "rebuild check could not run"
KO=npu/prebuilt/enable_cdsp_own.ko
M=out/stage/magisk; cp -r npu/magisk "$M"; cp "$KO" "$M/"
chmod 755 "$M/service.sh" "$M/npu-on.sh"
zipdir "$M" "out/npu/odinnpu-magisk-v1.0.0.zip"

S=out/stage/settings; mkdir -p "$S/OdinNPU"
cp npu/settings/run-npu-on.sh npu/settings/run-npu-check.sh "$S/"
cp npu/settings/npu-on.sh "$KO" npu/prebuilt/npu_ping "$S/OdinNPU/"
fill npu/README-FIRST.txt "$NPU_VERSION" > "$S/README-FIRST.txt"
zipdir "$S" "out/npu/OdinNPU-settings-$NPU_VERSION.zip"
cp "$KO" npu/prebuilt/npu_ping out/npu/
fill npu/README-FIRST.txt "$NPU_VERSION" > out/npu/README-FIRST.txt
(cd out/npu && sha256sum * > SHA256SUMS)

# root kit
K=out/stage/rootkit; mkdir -p "$K/RetroidRoot/tools"
cp root/run-*.sh "$K/"; cp root/RetroidRoot/tools/*.sh "$K/RetroidRoot/tools/"
fill root/README-FIRST.txt "$ROOTKIT_VERSION" > "$K/README-FIRST.txt"
zipdir "$K" "out/root/Odin3Portal-RootKit-$ROOTKIT_VERSION.zip"
fill root/README-FIRST.txt "$ROOTKIT_VERSION" > out/root/README-FIRST.txt
(cd out/root && sha256sum * > SHA256SUMS)

ls -la out/npu out/root
