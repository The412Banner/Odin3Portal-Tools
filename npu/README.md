Odin NPU turns on the Hexagon NPU (CDSP) of the AYN Odin 3 Portal, which ships switched off. It uses a tiny kernel module and needs root (Magisk) or AYN's built-in "Run script as Root".

> **Disclaimer:** Use at your own risk. The authors are not liable for any damage, data loss or problems from using or misusing this. It can void your AYN warranty. Not made, supported or endorsed by AYN; not affiliated with AYN.

Only for: Odin 3 Portal, chip CQ8725S, kernel `6.6.87-android15-8-maybe-dirty-4k`.

| Path | |
|---|---|
| `src/odin_npu.c` | the module (enables `/soc/remoteproc-cdsp@32300000`, registers it; refuses a second device; restores the old status if it fails; cannot be unloaded) |
| `src/kmi_odin3portal.S` | kernel ABI numbers for this kernel (read from the device's own modules) |
| `build.sh` | build + checks (clang, ld.lld, llvm-objcopy, llvm-objdump) |
| `magisk/` | Magisk module `odinnpu`: waits for boot, loads the module, crash guard (a boot attempt that never finished disables the module) |
| `settings/` | `npu-on.sh` + one-line launcher `run-npu-on.sh` for Run script as Root (AYN's runner cuts lines at 256 characters) |
| `tools/npu_ping.c` | test: asks the NPU to load a stock code module over FastRPC (`0` = it ran) |
| `tools/extract_kmi.py` | reads symbol CRCs / module layout / kCFI hash from a device's modules |

After the NPU is on, `npu-on.sh` also opens `/dev/fastrpc-cdsp` to apps (mode 0666) and starts Qualcomm's `vendor.cdsprpcd` helper.

If TrustZone ever refused the NPU firmware (for example after an AYN update), the stock driver would restart the device. The scripts refuse other kernels, and the Magisk module switches itself off after a start-up that did not finish.
