#!/system/bin/sh
set -u
umask 077
ko=${NPU_KO:-npu_enable.ko}
if [ "${NPU_LOG:-}" != /dev/stdout ]; then
    exec > "${NPU_LOG:-npu-on-result.txt}" 2>&1 || exit 1
fi
die(){ echo "STOP: $*"; exit 1; }
[ "$(id -u)" = 0 ] || die uid
[ "$(uname -r)" = "5.15.123-android13-8-ge2422800e10a-dirty" ] || die kernel
[ "$(getprop ro.build.display.id)" = "Odin2Portal_EV1.0.0.473_20261022_115810_user" ] || die firmware
[ "$(getprop ro.product.model)" = "Odin2 Portal" ] && [ "$(getprop ro.soc.model)" = QCS8550 ] || die model
[ "$(cat /proc/sys/kernel/modules_disabled)" = 0 ] || die modules
[ -s /vendor/firmware_mnt/image/cdsp.mdt ] && [ -s /vendor/firmware_mnt/image/cdsp_dtb.mdt ] || die cdspfw
[ -x /vendor/bin/cdsprpcd ] && [ -c /dev/adsprpc-smd ] || die vendor
find_cdsp(){
    for d in /sys/class/remoteproc/remoteproc*; do
        if [ "$(cat "$d/name" 2>/dev/null)" = 32300000.remoteproc-cdsp ]; then echo "$d"; return; fi
    done
}

r=$(find_cdsp)
if [ -n "$r" ] && [ "$(cat "$r/state")" = running ] && [ "$(getprop init.svc.vendor.cdsprpcd)" = running ]; then
    echo "NPU already ON"
    exit 0
fi
if [ ! -e /sys/module/npu_enable ]; then
    node=/proc/device-tree/soc/remoteproc-cdsp@32300000
    [ "$(tr -d '\000' < "$node/status")" = no ] || die status
    [ "$(tr -d '\000' < "$node/compatible")" = qcom,kalama-cdsp-pas ] || die compatible
    [ -d /sys/bus/platform/drivers/qcom_q6v5_pas ] || die driver
    [ ! -e /sys/bus/platform/devices/32300000.remoteproc-cdsp ] || die existing
    [ "$(getprop init.svc.vendor.cdsprpcd)" = stopped ] || die daemon
    tmp=$(mktemp -d /data/local/tmp/odin473.XXXXXX) || die temp
    trap 'rm -f "$tmp/npu_enable.ko"; rmdir "$tmp"' EXIT
    cp "$ko" "$tmp/npu_enable.ko" || die copy
    expected=3aebc2458bab9d1212b288fd152f7e3ece433cb2e066c36c76b0bdbc3772e1cf
    [ "$(sha256sum "$tmp/npu_enable.ko" | cut -d' ' -f1)" = "$expected" ] || die hash
    /system/bin/insmod "$tmp/npu_enable.ko" || die insmod
fi

i=0
while [ $i -lt 12 ]; do
    r=$(find_cdsp)
    [ -n "$r" ] && break
    sleep 1
    i=$((i+1))
done
[ -n "$r" ] || die remoteproc
state=$(cat "$r/state")
echo "CDSP $r before=$state"
case "$state" in
    running) ;;
    offline)
        if [ -e /sys/kernel/boot_cdsp/boot ]; then echo 1 > /sys/kernel/boot_cdsp/boot || die loader
        else echo start > "$r/state" || die start; fi ;;
    *) die "$state";;
esac
i=0
while [ $i -lt 30 ]; do
    state=$(cat "$r/state")
    [ "$state" = running ] && break
    sleep 1
    i=$((i+1))
done
echo "CDSP after=$state"
[ "$state" = running ] || die processor
if [ "$(getprop init.svc.vendor.cdsprpcd)" != running ]; then
    setprop vendor.fastrpc.disable.cdsprpcd.daemon 0 || die prop
    start vendor.cdsprpcd
    sleep 2
fi
[ "$(getprop init.svc.vendor.cdsprpcd)" = running ] || die daemon
[ "$(cat "$r/state")" = running ] || die processor
echo "NPU ON (CDSP and cdsprpcd running until restart)"
