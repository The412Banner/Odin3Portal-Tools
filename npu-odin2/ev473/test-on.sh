#!/bin/sh
# Exercise the activation script against a disposable device tree on the host.
set -eu
cd "$(dirname "$0")"
fixture=$(mktemp -d "${TMPDIR:-/tmp}/ev473.XXXXXX")
trap 'rm -rf "$fixture"' EXIT
node="$fixture/proc/device-tree/soc/remoteproc-cdsp@32300000"
rp="$fixture/sys/class/remoteproc/remoteproc3"
mkdir -p "$node" "$fixture/proc/sys/kernel" "$fixture/data/local/tmp" \
    "$fixture/sys/bus/platform/drivers/qcom_q6v5_pas" "$fixture/sys/module" \
    "$fixture/vendor/bin" "$fixture/vendor/firmware_mnt/image"
echo 0 > "$fixture/proc/sys/kernel/modules_disabled"
printf 'no\000' > "$node/status"
printf 'qcom,kalama-cdsp-pas\000' > "$node/compatible"
echo fw > "$fixture/vendor/firmware_mnt/image/cdsp.mdt"
echo dt > "$fixture/vendor/firmware_mnt/image/cdsp_dtb.mdt"
echo '#!/bin/sh' > "$fixture/vendor/bin/cdsprpcd"
chmod +x "$fixture/vendor/bin/cdsprpcd"
sed -E -e 's|/system/bin/insmod|fake_insmod|g' -e 's|/dev/adsprpc-smd|/dev/null|g' \
    -e 's@/(sys|proc|vendor|data)/@$fixture/\1/@g' \
    settings/npu-on.sh > "$fixture/on.sh"

id(){ echo 0; }
uname(){ echo "${kernel:-5.15.123-android13-8-ge2422800e10a-dirty}"; }
getprop(){
    case "$1" in
        ro.product.model) echo "${model:-Odin2 Portal}" ;;
        ro.soc.model) echo QCS8550 ;;
        ro.build.display.id) echo "${build:-Odin2Portal_EV1.0.0.473_20261022_115810_user}" ;;
        init.svc.vendor.cdsprpcd) cat "$fixture/service" ;;
    esac
}
fake_insmod(){
    echo load >> "$fixture/loads"
    mkdir -p "$fixture/sys/module/npu_enable" "$rp"
    echo 32300000.remoteproc-cdsp > "$rp/name"
    echo offline > "$rp/state"
}
sleep(){
    if [ "$(cat "$rp/state")" = start ]; then echo running > "$rp/state"; fi
}
setprop(){ :; }
start(){ echo running > "$fixture/service"; }

NPU_LOG=/dev/stdout
NPU_KO=prebuilt/npu_enable.ko
echo stopped > "$fixture/service"
run(){ (set +e; . "$fixture/on.sh"); }
reject(){
    if run > "$fixture/log" 2>&1; then exit 1; fi
    grep -Fx "STOP: $1" "$fixture/log" || { cat "$fixture/log"; exit 1; }
    test ! -e "$fixture/loads"
}
kernel=other reject kernel
build=other reject firmware
model=other reject model
NPU_KO=src/Kbuild reject hash
run > "$fixture/log"
grep '^NPU ON' "$fixture/log"
run > "$fixture/log"
grep '^NPU already ON' "$fixture/log"
test "$(wc -l < "$fixture/loads")" -eq 1
test -z "$(ls -A "$fixture/data/local/tmp")"
