# Retroid Pocket Nova NPU pre-flight (TEST): pick THIS file in Settings > Handheld Settings > Advanced > Run script as Root.
# Runs every check of npu-on.sh and loads NOTHING. Result: NovaNPU/npu-on-result.txt ("pre-flight OK" or a STOP line)
cd /storage/emulated/0/Documents && rm -f NovaNPU-launcher-error.txt
cd /storage/emulated/0/Documents || exit; for f in NovaNPU */NovaNPU */*/NovaNPU; do [ -f "$f/npu-on.sh" ] && { /system/bin/sh "$PWD/$f/npu-on.sh" --check > /dev/null 2>&1; exit; }; done; date '+%F %T' > NovaNPU-launcher-error.txt
cd /storage/emulated/0/Documents && [ -f NovaNPU-launcher-error.txt ] && echo "NovaNPU/npu-on.sh not found. Put the NovaNPU folder in Documents, then run again." >> NovaNPU-launcher-error.txt
