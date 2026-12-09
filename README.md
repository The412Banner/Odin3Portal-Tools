Tools for the AYN Odin 3 Portal: turn on the Hexagon NPU that ships switched off, and root the device without a PC using AYN's built-in "Run script as Root" option. Both were tested on one Odin 3 Portal with the firmware listed below.

> **Disclaimer:** Use these tools at your own risk. They change how your device starts and runs; a mistake can stop it from booting or cause data loss. The authors are not liable for any damage, data loss or other problems caused by using or misusing these methods. Rooting and changing system behaviour can void your AYN warranty. This project is not made, supported or endorsed by AYN and is not affiliated with AYN in any way.

## Tested device

| | |
|---|---|
| Device | AYN Odin 3 Portal (`ro.product.model` = `Odin3 Portal`) |
| Chip | Qualcomm Dragonwing Q8, part **CQ8725S** (soc_id 706), Oryon CPU, Adreno 830, Hexagon V79 NPU |
| Kernel | **6.6.87-android15-8-maybe-dirty-4k** (GKI) |
| Firmware | Odin3Portal_V1.0.0.259_20261202 (Android 15) |
| Bootloader | reports unlocked (orange) from the factory |

Other devices and firmware versions are not tested. The NPU tool checks the chip and the exact kernel and does nothing anywhere else.

## Tools

| Tool | Release | What it does |
|---|---|---|
| [NPU](npu/) | `npu-v1.0.0-pre1` | Turns on the Hexagon NPU (CDSP) after boot: Magisk module (every start) or a Run-script-as-Root script (until restart). |
| [Root kit](root/) | `rootkit-v1.0.0-pre1` | Backs up the boot partitions, flashes a Magisk-patched init_boot to the active slot with checks, restores stock. |

Instructions are in each release and in `README-FIRST.txt` inside the zips.

### Why the NPU is off
At boot, Qualcomm's bootloader applies a "partial goods" mask (`0x9040` on CQ8725S) and writes `status = "no"` into the CDSP node `/soc/remoteproc-cdsp@32300000`. The CDSP firmware and Android's `qcom_q6v5_pas` driver are still on the device. The module (`enable_cdsp_own.ko`) sets the node back to `okay` and registers it, so the stock driver loads the firmware through TrustZone and starts the NPU. No partition is changed.

## Building
The releases ship the exact module and scripts that were tested on the device. GitHub Actions (`.github/workflows/build.yml`) rebuilds the module from the original source with clang 21.1.8 and checks that it is byte-identical to the shipped `npu/prebuilt/enable_cdsp_own.ko`, then packages both releases (`package.sh`) and checks every packaged file against the tested checksums. `npu/tools/extract_kmi.py` reads the kernel numbers the module needs (symbol CRCs, struct module layout, kCFI hash) from a device's own modules.

## Credits
- [yantalibal-null](https://github.com/yantalibal-null) – found that the Odin 3 NPU is only switched off by software, published the runtime method and **wrote the kernel module used here** ([Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750), Odin 3 Ultra). `npu/src/` is his code, unmodified.
- [Armada OS](https://github.com/armada-os) – enables the same CDSP on the Odin 3 / Odin 3 Portal under Linux ([armada](https://github.com/armada-os/armada)), which confirmed the hardware works.
- [topjohnwu](https://github.com/topjohnwu) – [Magisk](https://github.com/topjohnwu/Magisk), used for root (not included; download the official app).

## Licence
GPL-2.0 (see `LICENSE`) for this repo's own files. `npu/src/mod.c` and `npu/src/mod_meta.S` (and the module built from them) are yantalibal-null's work from Nexagon-sm8750, included unmodified with credit; his repo does not state a licence.
