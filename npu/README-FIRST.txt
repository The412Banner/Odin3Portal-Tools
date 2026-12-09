Odin NPU @VERSION@ - turn on the Hexagon NPU of the AYN Odin 3 Portal
=====================================================================
@DISCLAIMER@

ONLY FOR: AYN Odin 3 Portal (model "Odin3 Portal"), chip Qualcomm CQ8725S (Dragonwing Q8),
kernel 6.6.87-android15-8-maybe-dirty-4k (firmware Odin3Portal_V1.0.0.259_20261202). The script and
the module check the chip and the exact kernel and do nothing on anything else.

A) AUTOMATIC AT EVERY START (needs Magisk root)
   Magisk app > Modules > Install from storage > odinnpu-magisk-v1.0.0.zip > restart.
   About 10 seconds after each start the NPU turns on. Log: /data/adb/modules/odinnpu/npu.log
   (copy in Download/OdinNPU/npu-boot.log if that folder exists).
   Off again: Magisk > Modules > switch "Odin NPU" off > restart.

B) MANUAL, UNTIL THE NEXT RESTART (this zip; uses AYN's built-in Run script as Root)
   1. Extract this zip into Download. Best: Download/run-npu-on.sh and Download/OdinNPU/.
      If your file manager puts it in its own folder (e.g. Download/OdinNPU-settings-@VERSION@/),
      that works too, up to two folders below Download.
   2. Settings > Handheld Settings > Advanced > Run script as Root > pick run-npu-on.sh
      (not OdinNPU/npu-on.sh: that one only works when run-npu-on.sh starts it).
   3. Read npu-on-result.txt in the OdinNPU folder: "NPU ON" (or "NPU already ON"), or a STOP line
      that says why nothing was loaded. No result file? Read Download/OdinNPU-launcher-error.txt.
   Off again: restart the device.

C) CHECK WITHOUT TERMUX (changes nothing)
   Run script as Root > pick run-npu-check.sh, then read Download/OdinNPU-check.txt:
   "NPU: ON" or "NPU: OFF", plus device, firmware, kernel and where the files are.
   Send that file when asking for help.
   Not tested: whether AI benchmark apps use the NPU on this chip. A low score alone does not
   show that the NPU is off; use this check.

CHECK WITH ROOT (Termux as root, or adb shell + su):
   for r in /sys/class/remoteproc/*; do echo $(cat $r/name) $(cat $r/state); done
     -> 32300000.remoteproc-cdsp running
   ls -l /dev/fastrpc-cdsp
   OdinNPU/npu_ping (as root, with ADSP_LIBRARY_PATH="/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp;/vendor/dsp")
     -> remote_handle64_open(...) = 0  means the NPU loaded and ran a code module.

Module: enable_cdsp_own.ko, built from the source by yantalibal-null
(https://github.com/yantalibal-null/Nexagon-sm8750).
More: https://github.com/The412Banner/Odin3Portal-Tools
