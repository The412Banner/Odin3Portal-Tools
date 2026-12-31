A growing set of tools for the AYN Odin 3 Portal, built and tested on the device itself. It has a root kit that roots the Odin with Magisk without a PC, a tool that turns on the Hexagon NPU that ships switched off, and the O3P Tools app that does all of it from one place. New tools will be added here as they are made.

<p align="center"><img src="assets/odin3-portal-tools.png" alt="Odin 3 Portal Tools" width="256"></p>

> **Disclaimer:** Use these tools at your own risk. They change how your device starts and runs; a mistake can stop it from booting or cause data loss. The authors are not liable for any damage, data loss or other problems caused by using or misusing these methods. Rooting and changing system behaviour can void your AYN warranty. This project is not made, supported or endorsed by AYN and is not affiliated with AYN in any way.

## Odin 3 Portal spec sheet

Everything a read-only root scan of the Odin 3 Portal found: chip, CPU, GPU, memory, storage, screen, battery, controls, audio, wireless, software and temperature limits, on one page you can open and share in any browser.

**[Open the spec sheet](https://the412banner.github.io/Odin3Portal-Tools/spec-sheet.html)**

## Tools

| Tool | Release | What it does | Needs |
|---|---|---|---|
| [Root kit](root/) | [`rootkit-v1.1.0`](https://github.com/The412Banner/Odin3Portal-Tools/releases/tag/rootkit-v1.1.0) | Roots the Odin with Magisk using AYN's built-in *Run script as Root*: backs up the boot partitions, flashes a Magisk-patched init_boot to the active slot after checks, restores stock. | Nothing but the device and the official Magisk app |
| [NPU](npu/) | [`npu-v1.0.1`](https://github.com/The412Banner/Odin3Portal-Tools/releases/tag/npu-v1.0.1) | Turns on the Hexagon NPU (CDSP) on the Odin 3 / Odin 3 Portal, and on the Odin 2 Portal with [`npu-odin2/`](npu-odin2/) (app 1.4.0+): Magisk module for every start, or a *Run script as Root* script until the next restart, plus a check script that writes NPU on/off to a file. | Root (Magisk) or *Run script as Root* |
| [O3P Tools app](#o3p-tools-app) | [`app-v1.4.0`](https://github.com/The412Banner/Odin3Portal-Tools/releases/tag/app-v1.4.0) | Android app for all of the above: root status, root kit steps, NPU on/off and checks, live temperatures and clocks with a game log, a spec sheet made on the device, and boot backups. | Nothing for the status pages; root for the rest (it can use AYN's built-in root, see below) |

Each release has step-by-step directions, and every zip contains a `README-FIRST.txt`. Release tags are `<tool>-v<version>`.

## O3P Tools app

O3P Tools puts the root kit, the NPU tool and some extra tools into one Android app. Install the APK from the [latest app release](https://github.com/The412Banner/Odin3Portal-Tools/releases/tag/app-v1.4.0); later versions show up in the app itself (Update available).

<p align="center"><img src="assets/o3p-tools.png" alt="O3P Tools" width="200"></p>

- **Home**: root state, NPU state, boot slot, boot state, kernel and SELinux at a glance.
- **Root kit**: the same steps as the scripts, run from the app. The last step allows the app in Magisk by itself (Magisk 31.1 has no root pop-up any more).
- **NPU**: turn the NPU on now or at every start (Magisk module), turn it off again without a restart, read its details, run the NPU checks. With root, a **Quick Settings tile** (NPU) switches it on and off; it works once you have turned the NPU on or off in the app. Turning off stops the NPU processor and leaves the module loaded but idle; turning on again restarts it without a second module load. Tested on the Odin 3 Portal on 2026-12-31: several off/on cycles, no NPU crash, same NPU details before and after.
- **Monitor**: live CPU and GPU clocks, temperatures with their limits, battery power, and a game log saved as a CSV file.
- **Spec sheet**: makes a spec sheet of your own device as a web page, without serial numbers or addresses.
- **Boot backup**: saves the boot partitions to a folder you pick and puts init_boot back from such a backup after checks.
- **Logs**: live kernel and Android logs.

**Root without Magisk.** AYN's root service (`pservice`, the one behind *Run script as Root*) answers any app and does not check who is asking. When Magisk has not allowed O3P Tools, the app uses that service for root, so it works on a stock Odin too. This also means any app on the device can get root this way; AYN may close it in a firmware update, and the app then falls back to Magisk.

The app keeps one compact layout size on every display size and font size setting; text size can be changed under About.

## Tested device

| | |
|---|---|
| Device | AYN Odin 3 Portal (`ro.product.model` = `Odin3 Portal`) |
| Chip | Qualcomm Dragonwing Q8, part **CQ8725S** (soc_id 706): Oryon CPU, Adreno 830, Hexagon V79 NPU |
| Kernel | **6.6.87-android15-8-maybe-dirty-4k** (GKI) |
| Firmware | Odin3Portal_V1.0.0.259_20261202 (Android 15) |
| Bootloader | reports unlocked (orange) from the factory |

**Also confirmed on the regular AYN Odin 3** (`ro.product.model` = `Odin3`, same chip and kernel, firmware Odin3_V1.0.0.187_20260616): root kit v1.1.0, the NPU module and the app's checks, reported by [ric20527](https://github.com/ric20527) in [#2](https://github.com/The412Banner/Odin3Portal-Tools/issues/2). The app recognises this model since v1.1.0. We do not own this device.

**Also tested on the AYN Odin 2 Portal** (`ro.product.model` = `Odin2 Portal`, chip QCS8550, kernel 5.15): the root kit and the firmware update help, end to end on 2026-12-12: an AYN update from Odin2Portal_V1.0.0.130_20250312 to Odin2Portal_V1.0.0.338_20260319, then rooted again with the app. The app recognises this model since v1.3.0. **The NPU works on the Odin 2 Portal too** (Hexagon V73, firmware V1.0.0.338): its own module in [`npu-odin2/`](npu-odin2/), turned on from the app like on the Odin 3.

**Known issue: float AI models give wrong results on the NPU.** With the NPU turned on by this tool, quantized (int8) models run correctly, but float models return NaN or garbage (found by ric20527 with Qualcomm's `qnn-net-run`, see #2; we see the same kind of wrong output on the Portal with llama.cpp's Hexagon backend). The same chip is reported to run float correctly under Linux, so this looks like a gap in how the NPU is brought up on Android, not a chip fault. The cause is not found yet.

The tools were tested on this firmware only. The NPU tool checks the chip and the exact kernel and does nothing anywhere else. After an AYN firmware update, check the release notes before using a tool again.

## Before an AYN firmware update

The root kit changes one file, init_boot of the active slot. AYN's updater most likely refuses to install while that file is changed (see [#3](https://github.com/The412Banner/Odin3Portal-Tools/issues/3)).

Since v1.2.0 the app does this for you: *Root kit > Firmware update* has **Prepare** (step 1 below), **System update** (opens AYN's updater) and, once the firmware has changed, **Start over** (step 3). It also refuses to write a backup made on other firmware.

1. Put the stock file back: in O3P Tools *Root kit > Undo > Restore stock*, or *Run script as Root* > `Download/run-4-restore-init-boot.sh`. This uses the backup from step 2 of the root kit, made on the firmware you are on now.
2. Restart (root is gone now) and install the AYN update.
3. To root again, first move the old files aside: the folder `Download/RetroidRoot/boot-backup` and the old `Download/magisk_patched-*.img` (step 2 never replaces an existing backup, and step 4 stops if the partition does not match it). Then start from step 1. Never flash a patched file from older firmware.

The NPU module checks the kernel at every start and does not load on a new firmware.

Tested end to end on an Odin 2 Portal (V1.0.0.130 to V1.0.0.338, 2026-12-12). While rooted, AYN's updater stopped with "Upgrade failed. code = 20": AYN's updates are patch updates, and Android's update engine checks that boot, init_boot and vendor_boot are exactly AYN's files first. With the original files back it installed, and the app's Start over and steps 1 to 6 rooted the new firmware. If you changed anything else (for example rooted by patching boot instead of init_boot), those files need AYN's originals back too.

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
| `app/` | the O3P Tools Android app (Kotlin, Jetpack Compose); `.github/workflows/build-app.yml` builds it |
| `root/` | root kit: `run-1` … `run-6` launchers, `RetroidRoot/tools/`, directions |
| `npu/` | NPU tool: module source, tested prebuilt files, Magisk module, Settings script, test tools |
| `npu-odin2/` | NPU tool for the Odin 2 Portal: own module source + build config, tested module, Magisk module `o2pnpu`, Settings scripts ([details](npu-odin2/README.md)) |
| `npu-nova/` | NPU test for the Retroid Pocket Nova (same QCS8550, firmware RPN_V1.0.0.436): module built for its kernel, manual RAM-only `npu-on.sh` (no Magisk, nothing at boot), read-only adb dump script, workflow `build-npu-nova.yml`; tested on the Nova 2026-12-18 ([details](npu-nova/README.md)) |
| `docs/` | the spec sheet web page (GitHub Pages) |
| `package.sh` | builds every release zip; files that were tested on the device are checked against their recorded checksums (`npu/TESTED.sha256`) |
| `.github/workflows/build.yml` | GitHub Actions: runs `package.sh` (and rebuilds the NPU module from source with clang 21.1.8 to check it is byte-identical), uploads the zips |

## Credits
- [topjohnwu](https://github.com/topjohnwu) – [Magisk](https://github.com/topjohnwu/Magisk), used by the root kit and the NPU Magisk module (not included; download the official app).
- [yantalibal-null](https://github.com/yantalibal-null) – found that the Odin 3 NPU is only switched off by software, published the method and wrote the kernel module used by the NPU tool ([Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750)). `npu/src/` is their code, unmodified.
- [ric20527](https://github.com/ric20527) – tested the root kit, the NPU module and the app on the regular Odin 3 and found the float-model problem ([#2](https://github.com/The412Banner/Odin3Portal-Tools/issues/2)).
- [Armada OS](https://github.com/armada-os) – enables the same CDSP on the Odin 3 / Odin 3 Portal under Linux ([armada](https://github.com/armada-os/armada)), which confirmed the hardware works.

## Licence
GPL-2.0 (see `LICENSE`) for this repo's own files. `npu/src/mod.c` and `npu/src/mod_meta.S` (and the module built from them) are yantalibal-null's work from [Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750), included unmodified with credit; that repo is GPL-2.0 too (since 2026-12-10, see [#1](https://github.com/The412Banner/Odin3Portal-Tools/issues/1)).
