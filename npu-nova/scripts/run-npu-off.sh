# Retroid Pocket Nova NPU off (TEST): pick THIS file in Settings > Handheld Settings > Advanced > Run script as Root.
# Finds NovaNPU/npu-off.sh in Documents and runs it. Result: NovaNPU/npu-off-result.txt
cd /storage/emulated/0/Documents && rm -f NovaNPU-launcher-error.txt
cd /storage/emulated/0/Documents || exit; for f in NovaNPU */NovaNPU */*/NovaNPU; do [ -f "$f/npu-off.sh" ] && { /system/bin/sh "$PWD/$f/npu-off.sh" > /dev/null 2>&1; exit; }; done; date '+%F %T' > NovaNPU-launcher-error.txt
cd /storage/emulated/0/Documents && [ -f NovaNPU-launcher-error.txt ] && echo "NovaNPU/npu-off.sh not found. Put the NovaNPU folder in Documents, then run again." >> NovaNPU-launcher-error.txt
