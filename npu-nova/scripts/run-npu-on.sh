# Retroid Pocket Nova NPU launcher (TEST): pick THIS file in Settings > Handheld Settings > Advanced > Run script as Root. Until the next restart only.
# Finds NovaNPU/npu-on.sh in Documents (or one/two folders below) and runs it. Result: NovaNPU/npu-on-result.txt
cd /storage/emulated/0/Documents && rm -f NovaNPU-launcher-error.txt
cd /storage/emulated/0/Documents || exit; for f in NovaNPU */NovaNPU */*/NovaNPU; do [ -f "$f/npu-on.sh" ] && { /system/bin/sh "$PWD/$f/npu-on.sh" > /dev/null 2>&1; exit; }; done; date '+%F %T' > NovaNPU-launcher-error.txt
cd /storage/emulated/0/Documents && [ -f NovaNPU-launcher-error.txt ] && echo "NovaNPU/npu-on.sh not found. Put the NovaNPU folder in Documents, then run run-npu-on.sh again." >> NovaNPU-launcher-error.txt
