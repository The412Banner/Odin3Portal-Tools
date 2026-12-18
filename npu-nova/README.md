# Retroid Pocket Nova NPU (manual, until the next restart)

The Retroid Pocket Nova uses the same Qualcomm QCS8550 as the AYN Odin 2 Portal, whose Hexagon NPU (CDSP, Hexagon V73) is turned on by [`npu-odin2/`](../npu-odin2/). This folder brings the same method to the Nova, **manual and RAM-only**: `npu_enable.ko` sets the CDSP device-tree node back to `okay` and creates the device, and `npu-on.sh` then starts the processor and the `cdsprpcd` service.

**Nothing is persistent.** There is no Magisk module, no `service.d` hook and no boot script. The module lives in RAM, the `/dev` permissions are on tmpfs and the properties set are not `persist.*`. A restart brings back the stock state. The Nova's own root is enough: *Settings > Handheld Settings > Advanced > Run script as Root*, or a pserver root shell.

## Tested

On a Retroid Pocket Nova, firmware `RPN_V1.0.0.436_20260722` (kernel `5.15.123-android13-8-g697b78910a71-dirty`), on 2026-12-18, through *Settings > Handheld Settings > Advanced > Run script as Root*, with *Force SELinux off* at its default (SELinux permissive):

- `run-npu-preflight.sh`: `pre-flight OK`, firmware `cdsp.mdt`, nothing loaded.
- `run-npu-on.sh`: `insmod rc=0`, `NPU state: running`, `/dev/adsprpc-smd` `crw-rw-rw-`, `cdsprpcd` running. The kernel accepted the module, so the CRCs below match the Nova kernel.
- `/sys/class/remoteproc`: `32300000.remoteproc-cdsp running`. Kernel log: `remote processor 32300000.remoteproc-cdsp is now up`, then the CDSP's `ipc_lite` rpmsg link probed.
- After `adb reboot`: no CDSP remoteproc, `npu_enable` not loaded, `/dev/adsprpc-smd` back to `crw-rw-r--` (stock).
- Off and on again without a restart (launchers in `Documents/`, from a fresh boot): `run-npu-off.sh` → `offline`, `NPU OFF`, `/dev/adsprpc-smd` back to `crw-rw-r--`; then `run-npu-on.sh` → `running` within a second, no second `insmod`.

`TESTED.sha256` lists the tested files. Not tested yet: running code on the NPU from an app (`npu/prebuilt/npu_ping`), and SELinux enforcing.

Harmless messages: `npu-check.sh` shows the device-tree status as `oka`, because the kernel keeps that file at the old value's size (`no` + NUL, 3 bytes) while the kernel itself uses the full `okay`. The kernel log shows `Direct firmware load for cdsp.bNN failed with error -2` and `Falling back to sysfs fallback`: the direct loader does not search `/vendor/firmware_mnt/image`, and Android's firmware helper supplies the segments.

## What the Nova dump showed

Firmware `RPN_V1.0.0.436_20260722`, device `kalama`, kernel `5.15.123-android13-8-g697b78910a71-dirty`:

| | Nova | Odin 2 Portal |
|---|---|---|
| kernel | 5.15.123-android13-8 (own build `g697b78910a71-dirty`) | 5.15.123-android13-8 (`g94ea6c79c823`) |
| `/proc/config.gz` | **byte-identical** to `npu-odin2/device.config` | |
| CDSP node | `/soc/remoteproc-cdsp@32300000`, status `no` | same |
| CDSP firmware | `/vendor/firmware_mnt/image/cdsp.mdt` + `cdsp.b00`…`b15` (split image, no `cdsp.mbn`) | |
| `/dev/fastrpc*` | none (NPU off) | |
| stock drivers loaded | `qcom_q6v5_pas`, `cdsp_loader`, `frpc_adsprpc` | same method |
| symbols the module imports | all 8 present and exported in kallsyms | |

`device.config` is in this folder; the dump's `kallsyms.txt` (25 MB) is not kept.

## The module and its CRCs

`prebuilt/npu_enable.ko` (sha256 `8e201d74…25dfd`) is built by `tools/build_module.sh` / `.github/workflows/build-npu-nova.yml` against Android common kernel `android13-5.15-2023-11_r1` (`ack-tag.txt`, SUBLEVEL 123) with the Nova's `device.config`, clang 14. Its machine code and its `__versions` import table are **identical** to the device-tested `npu-odin2/prebuilt/npu_enable.ko`; only the description string differs. It loads on the Nova (see Tested).

`device_crcs.json` is the Odin 2 Portal's table. The Nova dump could not give its own: its `kallsyms` has no `__crc_` entries (addresses hidden by kptr_restrict), and its vendor modules load from the vendor_boot ramdisk, so no stock `.ko` was on the filesystem. Using the Odin 2 table is sound because the config is identical and both kernels are the same frozen android13-5.15 GKI generation (KMI symbol CRCs do not change within it). The Nova kernel accepted the module (`insmod rc=0`), so the CRCs of its 8 imports match. Had one differed, the kernel would have refused the module (`disagrees about version of symbol` in dmesg) and loaded nothing.

## Run it (until the next restart)

**Settings > Handheld Settings > Advanced > Run script as Root:** copy `scripts/run-npu-preflight.sh`, `scripts/run-npu-on.sh`, `scripts/run-npu-off.sh` and `scripts/run-npu-check.sh` to `Documents/`, and `scripts/npu-on.sh`, `scripts/npu-off.sh`, `scripts/npu-check.sh` and `prebuilt/npu_enable.ko` to `Documents/NovaNPU/`. First pick `run-npu-preflight.sh`: it runs every check and loads nothing (`pre-flight OK` or a STOP line in `Documents/NovaNPU/npu-on-result.txt`). Then pick `run-npu-on.sh`, then read `Documents/NovaNPU/npu-on-result.txt`. Pick `run-npu-check.sh` for `Documents/NovaNPU-check.txt` (changes nothing).

**adb, from a root shell (pserver):**

```sh
adb push npu-nova/prebuilt/npu_enable.ko npu-nova/scripts/npu-on.sh npu-nova/scripts/npu-off.sh npu-nova/scripts/npu-check.sh /data/local/tmp/npu-nova/
# then, in a root shell on the Nova:
sh /data/local/tmp/npu-nova/npu-on.sh --check   # pre-flight only, loads nothing
sh /data/local/tmp/npu-nova/npu-on.sh           # load and start
sh /data/local/tmp/npu-nova/npu-check.sh        # NPU: ON / OFF and details
sh /data/local/tmp/npu-nova/npu-off.sh          # NPU off again (module stays loaded, idle)
```

Before `insmod`, `npu-on.sh` stops unless every check passes: root; chip `QCS8550`; exactly kernel `5.15.123-android13-8-g697b78910a71-dirty`; the node `/soc/remoteproc-cdsp@32300000` exists; **CDSP firmware present** (a non-empty `cdsp.mbn`, or `cdsp.mdt` with `cdsp.b00`, in `/vendor/firmware_mnt/image`, `/vendor/firmware`, `/odm/firmware`); and the module's sha256 matches. Started from Documents, it loads a checksum-verified copy from `/data/local/tmp/npu-nova/`, because insmod from the sdcard is refused. **Off again:** pick `run-npu-off.sh` (or `sh /data/local/tmp/npu-nova/npu-off.sh` in a root shell), then read `Documents/NovaNPU/npu-off-result.txt`. It stops `cdsprpcd`, then the CDSP processor, and puts `/dev/adsprpc-smd` back to its stock mode `crw-rw-r--`. `npu_enable.ko` stays loaded but idle until the next restart: the device tree points at its `okay` string, so unloading it could crash the kernel. `run-npu-on.sh` starts the NPU again. It always starts the CDSP through its remoteproc `state`, never through `/sys/kernel/boot_cdsp/boot`: Qualcomm's `cdsp_loader` only creates that file after the first start, and then ignores further boot requests (seen on the Nova: a second start through it never happened). A restart also turns it off, and is the full reset.

## Another firmware or a new dump

`tools/extract_nova_info.sh` collects everything above over adb, read-only (root via `su -c`, `su 0 sh -c`, `sudo sh -c` or `ROOT_CMD`), including every stock `.ko` it can reach as root. `tools/import_nova_dump.sh <dump>` turns that folder into `device.config`, `device_crcs.json`, `ack-tag.txt` and `KERNEL=` in `npu-on.sh`. Then rebuild (workflow or `build_module.sh`) and set `KO_SHA`.

```sh
git clone --depth 1 --branch "$(cat npu-nova/ack-tag.txt)" https://android.googlesource.com/kernel/common ksrc
sh npu-nova/tools/build_module.sh ksrc npu-nova npu-nova/src     # clang/lld/llvm 14 on PATH
```

`build_module.sh` is the Odin 2 Portal build as a script. Fed the `npu-odin2/` inputs at CI's paths, it rebuilds `npu-odin2/prebuilt/npu_enable.ko` byte for byte (`8b7525e3…`).

## Files

| Path | What it is |
|---|---|
| `src/npu_enable.c` | the module, same code as `npu-odin2/src/npu_enable.c` (GPL-2.0; method idea from [yantalibal-null/Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750)) |
| `prebuilt/npu_enable.ko` | the build described above, tested on the Nova |
| `TESTED.sha256` | checksums of the device-tested files |
| `device.config`, `device_crcs.json`, `ack-tag.txt` | build inputs |
| `scripts/npu-on.sh`, `scripts/npu-check.sh` | manual RAM-only start with pre-flight checks (`--check` loads nothing); read-only status |
| `scripts/npu-off.sh` | stops the NPU without a restart (module stays loaded, idle) |
| `scripts/run-npu-preflight.sh`, `scripts/run-npu-on.sh`, `scripts/run-npu-off.sh`, `scripts/run-npu-check.sh` | launchers for *Run script as Root* (pre-flight only / start / stop / status) |
| `tools/` | `extract_nova_info.sh` (read-only adb dump), `import_nova_dump.sh`, `make_device_crcs.py`, `check_imports.py`, `find_ack_tag.py`, `build_module.sh` |
| `tests/` | `test_npu_on.sh` (fake device root, sh and mksh), `test_extract_nova_info.sh` (fake Nova in docker over a fake adb, also checks nothing is written to it), `test_tools.py` |

```sh
sh npu-nova/tests/test_npu_on.sh
python3 -m unittest discover -s npu-nova/tests -p 'test_*.py'
bash npu-nova/tests/test_extract_nova_info.sh    # needs docker
```

## Known limits

- The O3P Tools app does not use this folder. It picks the Odin 2 Portal profile on any QCS8550, and its exact-kernel check refuses the Nova kernel, so it does nothing on a Nova.
- The Nova serves the CDSP through `/dev/adsprpc-smd` (Qualcomm's `frpc_adsprpc` driver), like the Odin 2 Portal; there is no `/dev/fastrpc-cdsp`.
