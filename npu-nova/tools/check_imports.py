#!/usr/bin/env python3
"""Check that every symbol a module imports exists on the device with the same CRC.

Usage: check_imports.py <module.ko> <device_crcs.json>
Reads the module's __versions table and undefined symbols directly from the ELF file (no
llvm tools needed) and also prints its vermagic. Exit 0 only when everything matches.
"""
import json, struct, sys

def sections(b):
    shoff = struct.unpack_from("<Q", b, 0x28)[0]
    shentsize, shnum, shstrndx = struct.unpack_from("<HHH", b, 0x3A)
    sh = [struct.unpack_from("<IIQQQQIIQQ", b, shoff + i * shentsize) for i in range(shnum)]
    st = sh[shstrndx]
    names = [b[st[4] + s[0]:].split(b"\0", 1)[0].decode() for s in sh]
    return sh, dict(zip(names, sh))

def imports(path):
    b = open(path, "rb").read()
    if b[:4] != b"\x7fELF" or b[4] != 2:
        raise SystemExit(f"{path}: not a 64-bit ELF file")
    sh, sec = sections(b)
    versions = {}
    if "__versions" in sec:
        s = sec["__versions"]
        for i in range(0, s[5], 64):
            crc = struct.unpack_from("<Q", b, s[4] + i)[0]
            versions[b[s[4] + i + 8:s[4] + i + 64].split(b"\0", 1)[0].decode()] = crc
    undefined = set()
    symtab = sec[".symtab"]; strs = sh[symtab[6]]
    for i in range(24, symtab[5], 24):
        nm, info, other, shn, val, size = struct.unpack_from("<IBBHQQ", b, symtab[4] + i)
        name = b[strs[4] + nm:].split(b"\0", 1)[0].decode()
        if shn == 0 and name:
            undefined.add(name)
    vermagic = ""
    if ".modinfo" in sec:
        s = sec[".modinfo"]
        for x in b[s[4]:s[4] + s[5]].split(b"\0"):
            if x.startswith(b"vermagic="):
                vermagic = x.decode()[9:]
    return versions, undefined, vermagic

def main(ko, crc_file):
    crcs = {k: int(v, 16) for k, v in json.load(open(crc_file)).items()}
    versions, undefined, vermagic = imports(ko)
    print("vermagic:", vermagic)
    bad = 0
    for name, crc in sorted(versions.items()):
        want = crcs.get(name)
        ok = want == crc
        bad += not ok
        print(("OK  " if ok else "BAD ") + f"{name} 0x{crc:08x} device " + (f"0x{want:08x}" if want is not None else "missing"))
    missing = sorted(s for s in undefined if s not in crcs)
    unversioned = sorted(s for s in undefined if s not in versions)
    if missing:
        print("not known on the device:", missing); bad += 1
    if unversioned:
        print("imported without a CRC:", unversioned); bad += 1
    if not versions:
        print("no __versions table (module built without MODVERSIONS?)"); bad += 1
    print("RESULT:", "all imports match the device" if not bad else "MISMATCH")
    return 1 if bad else 0

if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit(__doc__)
    raise SystemExit(main(sys.argv[1], sys.argv[2]))
