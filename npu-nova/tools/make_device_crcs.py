#!/usr/bin/env python3
"""Build device_crcs.json (exported kernel symbol -> modversions CRC) from a device dump.

Usage: make_device_crcs.py <out.json> <dir with stock .ko files> [<dir> ...] [--kallsyms <file>]

Every stock module carries a __versions table: the CRC of each kernel symbol it imports, as
the running kernel exports it. The union over all of the device's modules gives the CRCs the
build needs (Module.symvers). If /proc/kallsyms lists __crc_<symbol> entries (absolute
symbols whose value is the CRC), those are used as well and win over the module tables.
Conflicting values between modules are reported; the majority value is kept.
"""
import collections, glob, json, os, sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from check_imports import imports  # noqa: E402

def from_modules(dirs):
    votes = collections.defaultdict(collections.Counter)
    files = sorted(p for d in dirs for p in glob.glob(os.path.join(d, "**", "*.ko"), recursive=True))
    read = 0
    for p in files:
        try:
            versions, _, _ = imports(p)
        except (SystemExit, KeyError, IndexError, UnicodeDecodeError) as e:
            print(f"skipped {p}: {e}", file=sys.stderr)
            continue
        read += 1
        for name, crc in versions.items():
            votes[name][crc] += 1
    return votes, read

def from_kallsyms(path):
    crcs = {}
    for line in open(path, errors="replace"):
        parts = line.split()
        if len(parts) >= 3 and parts[2].startswith("__crc_"):
            value = int(parts[0], 16)
            if value:  # all zeros = address hidden (kptr_restrict), unusable
                crcs[parts[2][6:]] = value & 0xFFFFFFFF
    return crcs

def main(argv):
    kallsyms = None
    if "--kallsyms" in argv:
        i = argv.index("--kallsyms"); kallsyms = argv[i + 1]; argv = argv[:i] + argv[i + 2:]
    if len(argv) < 2:
        raise SystemExit(__doc__)
    out, dirs = argv[0], argv[1:]
    votes, read = from_modules(dirs)
    crcs = {}
    conflicts = 0
    for name, c in votes.items():
        if len(c) > 1:
            conflicts += 1
            print(f"conflict {name}: " + ", ".join(f"0x{v:08x} x{n}" for v, n in c.most_common()), file=sys.stderr)
        crcs[name] = c.most_common(1)[0][0]
    ks = from_kallsyms(kallsyms) if kallsyms else {}
    disagree = [n for n in ks if n in crcs and crcs[n] != ks[n]]
    for n in disagree:
        print(f"kallsyms overrides {n}: 0x{crcs[n]:08x} -> 0x{ks[n]:08x}", file=sys.stderr)
    crcs.update(ks)
    if not crcs:
        raise SystemExit("no CRCs found: no stock .ko files with __versions and no __crc_ entries in kallsyms")
    with open(out, "w") as f:
        f.write("{\n" + ",\n".join(f'"{k}": "0x{v:08x}"' for k, v in sorted(crcs.items())) + "\n}\n")
    print(f"modules read: {read}, symbols: {len(crcs)} ({len(ks)} from kallsyms), conflicts: {conflicts}")
    return 0

if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
