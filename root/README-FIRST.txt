Odin 3 Portal root kit @VERSION@ - root without a PC (Magisk)
=============================================================
@DISCLAIMER@

ONLY TESTED ON: AYN Odin 3 Portal, chip CQ8725S, firmware Odin3Portal_V1.0.0.259_20261202 (Android 15),
kernel 6.6.87-android15-8-maybe-dirty-4k. The Odin 3 Portal's bootloader already reports "unlocked"
(orange) from the factory, which is why a Magisk-patched init_boot starts. The kit writes ONLY the
init_boot partition of the active slot, and only after its checks pass.

BEFORE YOU START: battery above 50 %, important data backed up.

1. Extract this zip into Download, so you have Download/run-1-device-info.sh ... run-5-root-check.sh
   and Download/RetroidRoot/tools/.
2. Settings > Handheld Settings > Advanced > Run script as Root > pick Download/run-1-device-info.sh
   Read Download/RetroidRoot/device-info.txt and note the ACTIVE SLOT (_a or _b).
3. Run script as Root > Download/run-2-backup-boot.sh
   -> Download/RetroidRoot/boot-backup/ (boot, init_boot, vendor_boot, dtbo, vbmeta, both slots + SHA256SUMS).
   COPY THIS FOLDER OFF THE DEVICE (PC, NAS or cloud). It is your way back to stock.
4. Install the official Magisk app (v31.1 tested): https://github.com/topjohnwu/Magisk/releases/tag/v31.1
   Magisk > Install > Select and Patch a File > Download/RetroidRoot/boot-backup/init_boot_<ACTIVE SLOT>.img
   (b on our device). Magisk writes Download/magisk_patched-....img
   If the file picker does not show the folder, first copy that init_boot file to the top of Download.
5. Run script as Root > Download/run-3-flash-init-boot.sh
   Read Download/RetroidRoot/flash-result.txt : it must say RESULT: OK. If not, do NOT restart.
6. Restart. Open Magisk (it may ask for "additional setup" and one more restart).
7. Optional check: Run script as Root > Download/run-5-root-check.sh -> Download/RetroidRoot/root-check.txt
8. Using the O3P Tools app: Run script as Root > Download/run-6-allow-app.sh allows the app in Magisk
   (Magisk 31.1 has no root pop-up) and runs the same check -> Download/RetroidRoot/allow-app.txt

UNDO / BEFORE AN AYN SYSTEM UPDATE: Run script as Root > Download/run-4-restore-init-boot.sh, restart.
After an update: move Download/RetroidRoot/boot-backup and the old Download/magisk_patched-*.img to
another folder (step 2 never replaces an existing backup), then start again from step 1.
Never flash an old patched file.

IF IT DOES NOT START: hold power to force a restart. With a PC, flash the stock file from your backup:
   fastboot flash init_boot_b init_boot_b.img   (use your active slot), then fastboot reboot.
   NOT tested on the Odin 3 Portal: the button combo for fastboot and whether its bootloader accepts it.

More: https://github.com/The412Banner/Odin3Portal-Tools
