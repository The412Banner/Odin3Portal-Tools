# Odin 2 Portal EV1.0.0.473

This profile enables the CDSP **until reboot** on one exact build. Save your progress first. A kernel module can hang or restart the device.

| Check | Tested value |
|---|---|
| Model and SoC | `Odin2 Portal` / `QCS8550` |
| Build | `Odin2Portal_EV1.0.0.473_20261022_115810_user` |
| Kernel | `5.15.123-android13-8-ge2422800e10a-dirty` |

### Use

In an app built from this tree, open **NPU** and choose temporary activation via root or AYN Settings. Leave automatic startup off. The .338 Magisk package is for a different kernel.

For manual use, verify the files with `(cd npu-odin2 && sha256sum -c TESTED.sha256)`. Copy these four files to internal storage, keeping the names exactly as shown. Save any existing launchers first.

| From this directory | Destination |
|---|---|
| `settings/run-npu-on.sh` | `Download/run-npu-on.sh` |
| `settings/run-npu-check.sh` | `Download/run-npu-check.sh` |
| `settings/npu-on.sh` | `Download/Odin2NPU473/npu-on.sh` |
| `prebuilt/npu_enable.ko` | `Download/Odin2NPU473/npu_enable.ko` |

In **Handheld Settings → Advanced → Run script as Root**, select `run-npu-on.sh`. Read `Download/Odin2NPU473/npu-on-result.txt`. Run `run-npu-check.sh` to check CDSP and service state in `Download/Odin2NPU473-check.txt`. On failure, check the logs and reboot before retrying. Never force-load the module. Reboot to undo activation.

### Implementation and test scope

The module checks the node, its compatible string, the absence of an existing device and the three-byte status `no\0`. It swaps the value pointer to a same-length `ok\0` and registers the platform device. If registration fails, it attempts to restore the original pointer. OF readers may retain the published value, so that allocation lives until reboot even after rollback. There is no unload path.

One physical Portal ran this exact prebuilt via AYN's root script facility. CDSP went from offline to running, `vendor.cdsprpcd` ran, and unprivileged FastRPC calls opened and closed an unsigned CDSP session. The probe reported V73, four HVX128 contexts and 8 MiB VTCM. SELinux was already permissive. The scripts do not change SELinux, RPC device permissions or boot images. The packaged app and final launchers still need on-device testing. No game, inference benchmark, persistent activation or root kit was tested on this firmware.

### Verify or rebuild

Run from the repository root on Linux. For a rebuild use a clean, unpacked Android common kernel source archive at `android13-5.15-2023-11_r1` (5.15.123), LLVM/LLD 14 and the usual kernel build dependencies. The prebuilt used Debian Clang 14.0.6. The device config differs from the .338 config by one line. The CRC file includes only the 14 required symbol versions extracted from the .473 device's modules.

```sh
sh npu-odin2/ev473/test-on.sh
python3 npu-nova/tools/check_imports.py npu-odin2/ev473/prebuilt/npu_enable.ko npu-odin2/ev473/device_crcs.json

# Optional rebuild in a scratch directory
dev=$(mktemp -d)
sed '/^# CONFIG_QCOM_FASTRPC is not set$/a CONFIG_NTSYNC=y' npu-odin2/device.config > "$dev/device.config"
cp npu-odin2/ev473/device_crcs.json "$dev/"
cp -R npu-odin2/ev473/src "$dev/src"
sh npu-nova/tools/build_module.sh /path/to/clean-ack "$dev" "$dev/src"
```

The build helper checks imported symbols. Paths and toolchain differences can change the binary hash. Only the shipped prebuilt has been tested on hardware and pinned in both the app and script.
