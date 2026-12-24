# Odin 2 Portal NPU

**Running EV1.0.0.473?** Use the [separate temporary NPU profile](ev473/). The module and Magisk instructions below apply to V1.0.0.338.

The AYN Odin 2 Portal (QCS8550) ships with its Hexagon NPU (CDSP) switched off the same way as the Odin 3: the bootloader writes `status = "no"` into `/soc/remoteproc-cdsp@32300000`, while the CDSP firmware and Android's `qcom_q6v5_pas` driver are still on the device. `npu_enable.ko` sets the node back to `okay` and creates the device; `npu-on.sh` then starts the processor and the `cdsprpcd` service. Nothing is written to storage, and it lasts until the next restart (or every boot with the Magisk module `o2pnpu`).

Tested on firmware Odin2Portal_V1.0.0.338 (kernel `5.15.123-android13-8-g94ea6c79c823`) on 2026-12-13: NPU running, Hexagon V73, 4 HVX contexts, 8 MiB VTCM, signed and unsigned processes open. Other kernels are refused by the scripts.

| Path | What it is |
|---|---|
| `src/npu_enable.c` | the module source (GPL-2.0, ours; method idea from [yantalibal-null/Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750)) |
| `prebuilt/npu_enable.ko` | the tested module, built by `.github/workflows/build-npu-odin2.yml` against Android common kernel `android13-5.15-2023-11_r1` with the device's own config and symbol CRCs (`device.config`, `device_crcs.json`) |
| `magisk/` | Magisk module `o2pnpu`: starts the NPU about 10 s after each boot, switches itself off if a start never finished |
| `settings/` | `run-npu-on.sh` / `run-npu-check.sh` for AYN's *Handheld Settings > Advanced > Run script as Root* (no Magisk needed) |
| `TESTED.sha256` | checksums of the tested files (checked by CI) |

The O3P Tools app (v1.4.0 and later) uses these files on the Odin 2 Portal.
