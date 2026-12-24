# Choose this file in Handheld Settings > Advanced > Run script as Root.
cd /storage/emulated/0/Download || exit; rm -f Odin2NPU473-launcher-error.txt; [ -s Odin2NPU473/npu-on.sh ] || echo "STOP: missing Odin2NPU473/npu-on.sh" > Odin2NPU473-launcher-error.txt
cd /storage/emulated/0/Download/Odin2NPU473||exit; s=$(cat npu-on.sh); p(){ printf '%s\n' "$s"; }; [ "$(p|sha256sum|cut -c1-64)" = 6bd293e6be27c568da1080f84ff1c010515e3f6530a75ba5e1e8a877fbba8aa3 ] && { p|sh; exit; }; echo STOP: hash >npu-on-result.txt
