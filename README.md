<p align="center"><img src="assets/odin3-portal-tools.png" alt="Odin 3 Portal Tools" width="256"></p>

A growing set of tools for the AYN Odin 3 Portal, built and tested on the device itself. Right now it has a root kit that roots the Odin with Magisk without a PC, and a tool that turns on the Hexagon NPU that ships switched off. New tools will be added here as they are made.

> **Disclaimer:** Use these tools at your own risk. They change how your device starts and runs; a mistake can stop it from booting or cause data loss. The authors are not liable for any damage, data loss or other problems caused by using or misusing these methods. Rooting and changing system behaviour can void your AYN warranty. This project is not made, supported or endorsed by AYN and is not affiliated with AYN in any way.

## Odin 3 Portal spec sheet

Everything a read-only root scan of the Odin 3 Portal found: chip, CPU, GPU, memory, storage, screen, battery, controls, audio, wireless, software and temperature limits, on one page you can open and share in any browser.

**[Open the spec sheet](https://the412banner.github.io/Odin3Portal-Tools/spec-sheet.html)**

## Tools

| Tool | Release | What it does | Needs |
|---|---|---|---|
| [Root kit](root/) | [`rootkit-v1.0.0`](https://github.com/The412Banner/Odin3Portal-Tools/releases/tag/rootkit-v1.0.0) | Roots the Odin with Magisk using AYN's built-in *Run script as Root*: backs up the boot partitions, flashes a Magisk-patched init_boot to the active slot after checks, restores stock. | Nothing but the device and the official Magisk app |
| [NPU](npu/) | [`npu-v1.0.1`](https://github.com/The412Banner/Odin3Portal-Tools/releases/tag/npu-v1.0.1) | Turns on the Hexagon NPU (CDSP): Magisk module for every start, or a *Run script as Root* script until the next restart, plus a check script that writes NPU on/off to a file. | Root (Magisk) or *Run script as Root* |

Each release has step-by-step directions, and every zip contains a `README-FIRST.txt`. Release tags are `<tool>-v<version>`.

## Tested device

| | |
|---|---|
| Device | AYN Odin 3 Portal (`ro.product.model` = `Odin3 Portal`) |
| Chip | Qualcomm Dragonwing Q8, part **CQ8725S** (soc_id 706): Oryon CPU, Adreno 830, Hexagon V79 NPU |
| Kernel | **6.6.87-android15-8-maybe-dirty-4k** (GKI) |
| Firmware | Odin3Portal_V1.0.0.259_20261202 (Android 15) |
| Bootloader | reports unlocked (orange) from the factory |

The tools were tested on this firmware only. The NPU tool checks the chip and the exact kernel and does nothing anywhere else. After an AYN firmware update, check the release notes before using a tool again.

## How the tools work

**Root kit.** AYN's settings app has *Handheld Settings > Advanced > Run script as Root*, which hands each line of a picked file to a root service (`pservice`) and cuts lines at 256 characters. Each `run-*.sh` launcher is one short line that starts a full script in `RetroidRoot/tools/` (the same service exists on Retroid handhelds, where the scripts come from). Because the Odin 3 Portal's bootloader already reports unlocked, a Magisk-patched init_boot starts. Only init_boot of the active slot is written, and only after the backup and partition checks pass.

**NPU.** At boot, Qualcomm's bootloader applies a "partial goods" mask (`0x9040` on CQ8725S) and writes `status = "no"` into the CDSP node `/soc/remoteproc-cdsp@32300000`. The firmware and Android's own `qcom_q6v5_pas` driver are still on the device. The module (`enable_cdsp_own.ko`) sets the node back to `okay` and registers it, so the stock driver starts the NPU through TrustZone. No partition is changed.

## NPU test results

Tested on 2026-12-08 on the AYN Odin 3 Portal above, with the NPU turned on by the `npu-v1.0.0` Magisk module, and compared with a KONKR Pocket FIT Elite (Snapdragon 8 Elite, SM8750P) whose NPU is on from the factory. The values are what the running NPU itself reports over FastRPC (`remote_handle_control`, `DSPRPC_GET_DSP_INFO`, CDSP domain).

| | Odin 3 Portal (NPU turned on by this tool) | Pocket FIT Elite (NPU on from the factory) |
|---|---|---|
| Hexagon version (`ARCH_VER`) | `0x8c79` = V79 | `0x8c79` = V79 |
| HVX vector units, 128-byte | 6 | 6 |
| VTCM (fast on-chip memory) | 8 MiB × 1 | 8 MiB × 1 |
| Unsigned processes supported (what apps use) | yes | yes |
| HMX matrix unit report (depth / spatial) | 0 / 0 | 0 / 0 |
| Open a stock code module, signed process | OK | OK |
| Open a stock code module, unsigned process | OK | – (not run) |

- The NPU starts by itself after a cold restart with the Magisk module (`insmod rc=0, NPU state: running`), and no CDSP errors or crashes were seen during or after the tests.
- The HMX values read 0 on both devices, so this is how the firmware reports them, not a missing unit. With the NPU on, the Odin also registers the same NPU thermal controls as the Elite (`cdsp_sw_hvx`, `cdsp_sw_hmx`).
- Not measured yet: AI speed with a real workload (QNN HTP, llama.cpp Hexagon backend).
- Repeat the test as root: `npu/tools/npu_check.c`, `npu/tools/npu_check_unsigned.c` and `npu_ping` (build with any Android aarch64 clang; run with `ADSP_LIBRARY_PATH="/vendor/dsp/cdsp;/vendor/lib/rfsa/adsp;/vendor/dsp"`).

## Repository layout

| Folder | |
|---|---|
| `root/` | root kit: `run-1` … `run-5` launchers, `RetroidRoot/tools/`, directions |
| `npu/` | NPU tool: module source, tested prebuilt files, Magisk module, Settings script, test tools |
| `docs/` | the spec sheet web page (GitHub Pages) |
| `package.sh` | builds every release zip; files that were tested on the device are checked against their recorded checksums (`npu/TESTED.sha256`) |
| `.github/workflows/build.yml` | GitHub Actions: runs `package.sh` (and rebuilds the NPU module from source with clang 21.1.8 to check it is byte-identical), uploads the zips |

## Credits
- [topjohnwu](https://github.com/topjohnwu) – [Magisk](https://github.com/topjohnwu/Magisk), used by the root kit and the NPU Magisk module (not included; download the official app).
- [yantalibal-null](https://github.com/yantalibal-null) – found that the Odin 3 NPU is only switched off by software, published the method and wrote the kernel module used by the NPU tool ([Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750)). `npu/src/` is his code, unmodified.
- [Armada OS](https://github.com/armada-os) – enables the same CDSP on the Odin 3 / Odin 3 Portal under Linux ([armada](https://github.com/armada-os/armada)), which confirmed the hardware works.

## Licence
GPL-2.0 (see `LICENSE`) for this repo's own files. `npu/src/mod.c` and `npu/src/mod_meta.S` (and the module built from them) are yantalibal-null's work from Nexagon-sm8750, included unmodified with credit; his repo does not state a licence.
