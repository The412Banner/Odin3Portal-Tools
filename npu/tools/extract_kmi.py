#!/usr/bin/env python3
"""Read kernel ABI numbers from a device's own kernel modules (.ko files).

Prints the symbol CRCs that odin_npu.ko imports, the vermagic string, the struct module
size and init/exit offsets, and the kCFI hashes of init_module/cleanup_module, as voted by
all modules found. Use it to rebuild src/kmi_odin3portal.S for another kernel.

Usage: copy /vendor_dlkm/lib/modules and /system_dlkm/lib/modules off the device (root),
then: python3 extract_kmi.py <folder> [<folder> ...]
"""
import collections, glob, os, struct, sys

WANT = ["module_layout", "_printk", "of_find_node_opts_by_path", "of_find_property", "of_platform_device_create"]

def load(path):
    b = open(path, "rb").read()
    if b[:4] != b"\x7fELF":
        return None
    shoff = struct.unpack_from("<Q", b, 0x28)[0]
    shentsize, shnum, shstrndx = struct.unpack_from("<HHH", b, 0x3A)
    sh = [struct.unpack_from("<IIQQQQIIQQ", b, shoff + i * shentsize) for i in range(shnum)]
    st = sh[shstrndx]
    names = [b[st[4] + s[0]:].split(b"\0", 1)[0].decode() for s in sh]
    return b, sh, names

def main(dirs):
    crc = collections.defaultdict(collections.Counter)
    vermagic, layout, cfi = collections.Counter(), collections.Counter(), collections.Counter()
    files = [p for d in dirs for p in glob.glob(os.path.join(d, "**", "*.ko"), recursive=True)]
    for p in files:
        r = load(p)
        if not r:
            continue
        b, sh, names = r
        sec = dict(zip(names, sh))
        if "__versions" in sec:
            s = sec["__versions"]
            for i in range(0, s[5], 64):
                name = b[s[4] + i + 8:s[4] + i + 64].split(b"\0", 1)[0].decode()
                if name in WANT:
                    crc[name][struct.unpack_from("<Q", b, s[4] + i)[0]] += 1
        if ".modinfo" in sec:
            s = sec[".modinfo"]
            for x in b[s[4]:s[4] + s[5]].split(b"\0"):
                if x.startswith(b"vermagic="):
                    vermagic[x.decode()[9:]] += 1
        if ".symtab" not in sec or ".gnu.linkonce.this_module" not in sec:
            continue
        symtab = sec[".symtab"]; strs = sh[symtab[6]]
        syms = []
        for i in range(0, symtab[5], 24):
            nm, info, other, shn, val, size = struct.unpack_from("<IBBHQQ", b, symtab[4] + i)
            syms.append((b[strs[4] + nm:].split(b"\0", 1)[0].decode(), shn, val))
        rel = sec.get(".rela.gnu.linkonce.this_module")
        offs = {}
        if rel:
            for i in range(0, rel[5], 24):
                off, info, add = struct.unpack_from("<QQq", b, rel[4] + i)
                offs[syms[info >> 32][0]] = off
        layout[(hex(sec[".gnu.linkonce.this_module"][5]), hex(offs.get("init_module", -1)), hex(offs.get("cleanup_module", -1)))] += 1
        for name, shn, val in syms:
            if name in ("init_module", "cleanup_module") and 0 < shn < len(sh) and val >= 4:
                cfi[(name, hex(struct.unpack_from("<I", b, sh[shn][4] + val - 4)[0]))] += 1
    print(f"modules read: {len(files)}")
    print("vermagic:", vermagic.most_common(2))
    for name in WANT:
        print(f"crc {name}:", [(hex(c), n) for c, n in crc[name].most_common(3)] or "not imported by any module")
    print("struct module (size, init offset, exit offset):", layout.most_common(3))
    print("kCFI hashes:", cfi.most_common(4))

if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main(sys.argv[1:])
