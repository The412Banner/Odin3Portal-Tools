Odin NPU turns on the Hexagon NPU (CDSP) of the AYN Odin 3 Portal, which ships switched off. It loads a tiny kernel module after boot and needs root (Magisk) or AYN's built-in "Run script as Root".

> **Disclaimer:** Use at your own risk. The authors are not liable for any damage, data loss or problems from using or misusing this. It can void your AYN warranty. Not made, supported or endorsed by AYN; not affiliated with AYN.

Only for: Odin 3 Portal, chip CQ8725S, kernel `6.6.87-android15-8-maybe-dirty-4k`.

| Path | |
|---|---|
| `src/mod.c`, `src/mod_meta.S` | the module source by [yantalibal-null](https://github.com/yantalibal-null), unmodified from [Nexagon-sm8750](https://github.com/yantalibal-null/Nexagon-sm8750) (`src/mod.c` and the guide's `mod_meta.S`). It finds `/soc/remoteproc-cdsp@32300000`, sets its status to `okay` and registers the device. |
| `prebuilt/enable_cdsp_own.ko` | the shipped module, sha256 `a06279d1…5c1c`, device-tested; `build.sh` rebuilds it byte-for-byte with clang/lld 21.1.8 |
| `magisk/` | Magisk module `odinnpu` v1.0.0: waits for boot, loads the module, crash guard (a start-up that never finished switches the module off) |
| `settings/` | for Run script as Root, which sends every line on its own and cuts lines at 256 characters: launcher `run-npu-on.sh` (finds `OdinNPU/npu-on.sh` in Download or up to two folders below, else writes `Download/OdinNPU-launcher-error.txt`), `npu-on.sh` (stops with that error file if picked directly), `run-npu-check.sh` (writes `Download/OdinNPU-check.txt`, changes nothing) |
| `prebuilt/npu_ping`, `tools/npu_ping.c` | test: asks the NPU to load a stock code module over FastRPC (`0` = it ran) |
| `tools/npu_check.c`, `tools/npu_check_unsigned.c` | test: asks the running NPU for its capabilities (Hexagon version, HVX, VTCM, unsigned processes) and opens a stock module in a signed and an unsigned process; results in the main README |
| `tools/extract_kmi.py` | reads symbol CRCs / module layout / kCFI hash from a device's own modules (to adapt `mod_meta.S` to another kernel) |

`npu-on.sh` checks the chip, the exact kernel and the module's checksum before loading it. After the NPU is on, it opens `/dev/fastrpc-cdsp` to apps (mode 0666) and starts Qualcomm's `vendor.cdsprpcd` helper.

If TrustZone ever refused the NPU firmware (for example after an AYN update), the stock driver would restart the device. The scripts refuse other kernels, and the Magisk module switches itself off after a start-up that did not finish. The module cannot be loaded twice safely: the scripts check that the NPU is not already running.
