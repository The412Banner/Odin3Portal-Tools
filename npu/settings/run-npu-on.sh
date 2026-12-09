# Odin NPU launcher: pick THIS file in Handheld Settings > Advanced > Run script as Root.
# Finds OdinNPU/npu-on.sh in Download, also inside one or two extra folders (e.g. Download/OdinNPU-settings-v1.0.1/), and runs it.
# Result: npu-on-result.txt next to npu-on.sh. Files not found: Download/OdinNPU-launcher-error.txt
cd /storage/emulated/0/Download && rm -f OdinNPU-launcher-error.txt
cd /storage/emulated/0/Download || exit; for f in OdinNPU */OdinNPU */*/OdinNPU; do [ -f "$f/npu-on.sh" ] && { NPU_LOG="$PWD/$f/npu-on-result.txt" /system/bin/sh "$PWD/$f/npu-on.sh"; exit; }; done; date '+%F %T' > OdinNPU-launcher-error.txt
cd /storage/emulated/0/Download && [ -f OdinNPU-launcher-error.txt ] && echo "OdinNPU/npu-on.sh not found. Unzip so the OdinNPU folder is in Download (or one folder below), then run run-npu-on.sh again." >> OdinNPU-launcher-error.txt
