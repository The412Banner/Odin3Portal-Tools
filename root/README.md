The root kit roots the AYN Odin 3 Portal with Magisk without a PC, using AYN's built-in "Run script as Root" option (Handheld Settings > Advanced). It backs up the boot partitions, flashes a Magisk-patched init_boot to the active slot only after its checks pass, and can put the stock file back.

> **Disclaimer:** Use at your own risk. The authors are not liable for any damage, data loss or problems from using or misusing this. Rooting can void your AYN warranty. Not made, supported or endorsed by AYN; not affiliated with AYN.

Step-by-step directions: [README-FIRST.txt](README-FIRST.txt) (also inside the release zip).

| File | Does |
|---|---|
| `run-1-device-info.sh` | read-only report: model, firmware, active slot, boot partitions (`Download/RetroidRoot/device-info.txt`) |
| `run-2-backup-boot.sh` | copies boot, init_boot, vendor_boot, dtbo, vbmeta of both slots + SHA256SUMS; never overwrites an existing backup |
| `run-3-flash-init-boot.sh` | writes the newest `Download/magisk_patched-*.img` to init_boot of the active slot, after checks (stock backup matches, partition still stock, valid boot image, size); reads back and compares; writes stock back on a mismatch |
| `run-4-restore-init-boot.sh` | writes the stock init_boot backup back (undo, or before an AYN update) |
| `run-5-root-check.sh` | reports whether Magisk root is active |
| `run-6-allow-app.sh` | allows the O3P Tools app (`com.O3PTools`) in Magisk, then runs the root check. Magisk 31.1 has no root pop-up, so apps are otherwise allowed by hand in Magisk > Superuser |

AYN's runner sends each line of the picked file to its root service on its own and cuts lines at 256 characters, so each `run-*.sh` is one short line that starts the full script in `RetroidRoot/tools/`. The same scripts work on Retroid handhelds, which use the same service (the folder name comes from there).
