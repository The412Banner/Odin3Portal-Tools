# Odin NPU launcher: pick THIS file in Handheld Settings > Advanced > Run script as Root.
# Runs Download/OdinNPU/npu-on.sh (switches the NPU on until the next restart).
# Result: Download/OdinNPU/npu-on-result.txt
for d in /storage/emulated/0 /data/media/0 /sdcard; do f=$d/Download/OdinNPU/npu-on.sh; [ -f $f ] && { /system/bin/sh $f; break; }; done
