# Odin 2 Portal NPU launcher: pick THIS file in Handheld Settings > Advanced > Run script as Root.
# Finds Odin2NPU/npu-on.sh in Download, also inside one or two extra folders (e.g. Download/Odin2NPU-settings-v1.0.1/), and runs it.
# Result: npu-on-result.txt next to npu-on.sh. Files not found: Download/Odin2NPU-launcher-error.txt
cd /storage/emulated/0/Download && rm -f Odin2NPU-launcher-error.txt
cd /storage/emulated/0/Download || exit; for f in Odin2NPU */Odin2NPU */*/Odin2NPU; do [ -f "$f/npu-on.sh" ] && { NPU_LOG="$PWD/$f/npu-on-result.txt" /system/bin/sh "$PWD/$f/npu-on.sh"; exit; }; done; date '+%F %T' > Odin2NPU-launcher-error.txt
cd /storage/emulated/0/Download && [ -f Odin2NPU-launcher-error.txt ] && echo "Odin2NPU/npu-on.sh not found. Unzip so the Odin2NPU folder is in Download (or one folder below), then run run-npu-on.sh again." >> Odin2NPU-launcher-error.txt
