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
At boot, Qualcomm's bootloader applies a "partial goods" mask (`0x9040` on CQ8725S) and writes `status = "no"` into the CDSP node `/soc/remoteproc-cdsp@32300000`. The CDSP firmware and Android's `qcom_q6v5_pas` driver are still on the device. `odin_npu.ko` sets the node back to `okay` and registers it, so the stock driver loads the firmware through TrustZone and starts the NPU. No partition is changed.

## Building
GitHub Actions (`.github/workflows/build.yml`) builds the module without a kernel tree (`npu/build.sh`: clang + ld.lld, then checks the CFI hash, imports, register use and module layout) and packages both releases (`package.sh`). `npu/tools/extract_kmi.py` reads the needed kernel numbers (symbol CRCs, struct module layout, kCFI hash) from a device's own modules, for rebuilding on another kernel.

## Credits
- [yantalibal-null](https://github.com/yantalibal-null) – found that the Odin 3 NPU is only switched off by software and published the runtime method ([Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750), Odin 3 Ultra). The module here is an independent implementation of that method.
- [Armada OS](https://github.com/armada-os) – enables the same CDSP on the Odin 3 / Odin 3 Portal under Linux ([armada](https://github.com/armada-os/armada)), which confirmed the hardware works.
- [topjohnwu](https://github.com/topjohnwu) – [Magisk](https://github.com/topjohnwu/Magisk), used for root (not included; download the official app).

## Licence
GPL-2.0 (see `LICENSE`).
