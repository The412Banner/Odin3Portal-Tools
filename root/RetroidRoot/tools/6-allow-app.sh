#!/system/bin/sh
# 6-allow-app.sh - allows the O3P Tools app in Magisk, then runs the root check.
# Magisk 31.1 has no root pop-up any more: apps are allowed in Magisk > Superuser. This does that for this one app.
# Retroid: after the restart, pick run-6-allow-app.sh in Run script as Root. Any rooted device: su -c sh 6-allow-app.sh
# Changes one row in Magisk's list of allowed apps. Result: Download/RetroidRoot/allow-app.txt

PKG=com.O3PTools
for d in /storage/emulated/0 /data/media/0 /sdcard; do [ -d $d/Download/RetroidRoot ] && { B=$d; break; }; done
[ -n "$B" ] || exit 1
R=$B/Download/RetroidRoot
OUT=$R/allow-app.txt
exec > $OUT 2>&1

echo "===== allow app v1 - $(date)"
echo "runner: $(id)  context: $(cat /proc/self/attr/current)"
U=$(awk -v p=$PKG '$1==p {print $2}' /data/system/packages.list 2>/dev/null)
[ -n "$U" ] || U=$(stat -c %u /data/data/$PKG 2>/dev/null)
M=""
for m in /product/bin/magisk /system/bin/magisk /debug_ramdisk/magisk /sbin/magisk; do [ -x $m ] && { M=$m; break; }; done
[ -n "$M" ] || M=$(command -v magisk)
V=""
[ -n "$M" ] && V=$($M -v 2>/dev/null)
echo "app: $PKG uid=${U:-not found}"
echo "magisk: ${M:-not found} ${V:-not running}"
if [ -z "$U" ]; then
  echo "RESULT: FAIL the app is not installed"
elif [ -z "$V" ]; then
  echo "RESULT: FAIL Magisk is not running (restart after flashing; let Magisk finish its additional setup)"
else
  $M --sqlite "INSERT OR REPLACE INTO policies (uid,policy,until,logging,notification) VALUES($U,2,0,1,1)"
  P=$($M --sqlite "SELECT policy FROM policies WHERE uid=$U")
  echo "policy row: $P"
  case "$P" in
    *policy=2*) echo "RESULT: OK app allowed in Magisk" ;;
    *) echo "RESULT: FAIL Magisk did not keep the row" ;;
  esac
fi

echo
echo "== root check"
T=$R/tools/5-root-check.sh
if [ -f $T ]; then
  /system/bin/sh $T
  grep -q "^===== END" $R/root-check.txt 2>/dev/null && echo "done: Download/RetroidRoot/root-check.txt" || echo "root check did not finish"
else
  echo "5-root-check.sh not found in Download/RetroidRoot/tools"
fi
echo
echo "===== END $(date)"

[ -d /data/media/0/Download/RetroidRoot ] && chown $(stat -c %u:%g /data/media/0/Download) /data/media/0/Download/RetroidRoot/allow-app.txt && chmod 664 /data/media/0/Download/RetroidRoot/allow-app.txt
am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///storage/emulated/0/Download/RetroidRoot/allow-app.txt > /dev/null 2>&1
