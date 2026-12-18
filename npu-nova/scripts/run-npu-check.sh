# Retroid Pocket Nova NPU check (TEST): pick THIS file in Settings > Handheld Settings > Advanced > Run script as Root. Changes nothing.
# The runner runs each line on its own, so every line finds its way independently.
# Writes Documents/NovaNPU-check.txt: NPU on or off, plus the details needed when asking for help.
cd /storage/emulated/0/Documents || exit; for f in NovaNPU */NovaNPU */*/NovaNPU; do [ -f "$f/npu-check.sh" ] && { /system/bin/sh "$PWD/$f/npu-check.sh" > NovaNPU-check.txt 2>&1; exit; }; done
cd /storage/emulated/0/Documents || exit; for f in NovaNPU */NovaNPU */*/NovaNPU; do [ -f "$f/npu-check.sh" ] && exit; done; echo "NovaNPU/npu-check.sh not found in Documents" > NovaNPU-check.txt
