#!/usr/bin/env python3
"""Unit tests for npu-nova/tools: tag search, CRC table, import check.
   python3 -m unittest discover -s npu-nova/tests -p 'test_*.py'
Offline: tag lookups use an in-memory SUBLEVEL table; modules are the tested Odin 2 Portal build."""
import json, os, shutil, struct, sys, tempfile, unittest

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "tools"))
import check_imports, find_ack_tag, make_device_crcs  # noqa: E402

ODIN2_KO = os.path.join(HERE, "..", "..", "npu-odin2", "prebuilt", "npu_enable.ko")
ODIN2_CRCS = os.path.join(HERE, "..", "..", "npu-odin2", "device_crcs.json")


class FindAckTagTest(unittest.TestCase):
    def test_pick_tags_sublevelInMiddle_returnsOnlyEqualRun(self):
        # Arrange
        levels = {"a_r1": 110, "a_r2": 123, "a_r3": 123, "a_r4": 131}
        # Act
        found = find_ack_tag.pick_tags(list(levels), 123, levels.__getitem__)
        # Assert
        self.assertEqual(found, ["a_r2", "a_r3"])

    def test_pick_tags_sublevelNeverReleased_returnsEmpty(self):
        levels = {"a_r1": 110, "a_r2": 131}
        found = find_ack_tag.pick_tags(list(levels), 123, levels.__getitem__)
        self.assertEqual(found, [])

    def test_pick_tags_lastTagMatches_returnsIt(self):
        levels = {"a_r1": 100, "a_r2": 110, "a_r3": 123}
        found = find_ack_tag.pick_tags(list(levels), 123, levels.__getitem__)
        self.assertEqual(found, ["a_r3"])

    def test_sort_tags_releaseNumbers_sortNumericallyAndFilterBranch(self):
        names = ["android13-5.15-2023-11_r10", "android13-5.15-2023-11_r9", "android13-5.15-2023-10_r1",
                 "android14-5.15-2023-11_r1", "android13-5.15-lts", "android13-5.15-2023-11_r2^{}"]
        tags = find_ack_tag.sort_tags(names, "android13-5.15")
        self.assertEqual(tags, ["android13-5.15-2023-10_r1", "android13-5.15-2023-11_r9", "android13-5.15-2023-11_r10"])

    def test_parse_release_gkiRelease_returnsBranchAndSublevel(self):
        self.assertEqual(find_ack_tag.parse_release("5.15.123-android13-8-g94ea6c79c823"), ("android13-5.15", 123))

    def test_parse_release_nonGki_exits(self):
        with self.assertRaises(SystemExit):
            find_ack_tag.parse_release("5.15.123-perf")

    def test_fetch_sublevel_alwaysFailing_retriesThenExitsWithoutRealWait(self):
        # Arrange: every request fails; sleep is injected and recorded
        slept = []
        orig = find_ack_tag.urllib.request.urlopen
        def fail(*a, **k): raise find_ack_tag.urllib.error.URLError("429")
        find_ack_tag.urllib.request.urlopen = fail
        try:
            # Act / Assert
            with self.assertRaises(SystemExit):
                find_ack_tag.fetch_sublevel("t", sleep=slept.append)
        finally:
            find_ack_tag.urllib.request.urlopen = orig
        self.assertEqual(slept, [5, 10, 20])


class CheckImportsTest(unittest.TestCase):
    def test_main_odin2BuildAgainstOdin2Crcs_matches(self):
        self.assertEqual(check_imports.main(ODIN2_KO, ODIN2_CRCS), 0)

    def test_main_oneCrcDiffers_reportsMismatch(self):
        # Arrange
        crcs = json.load(open(ODIN2_CRCS))
        crcs["_printk"] = "0x00000001"
        with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as f:
            json.dump(crcs, f)
        # Act
        rc = check_imports.main(ODIN2_KO, f.name)
        os.unlink(f.name)
        # Assert
        self.assertEqual(rc, 1)

    def test_main_symbolMissingOnDevice_reportsMismatch(self):
        crcs = json.load(open(ODIN2_CRCS))
        del crcs["of_platform_device_create"]
        with tempfile.NamedTemporaryFile("w", suffix=".json", delete=False) as f:
            json.dump(crcs, f)
        rc = check_imports.main(ODIN2_KO, f.name)
        os.unlink(f.name)
        self.assertEqual(rc, 1)


class MakeDeviceCrcsTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.mkdtemp()
        self.mods = os.path.join(self.tmp, "modules", "vendor", "lib", "modules")
        os.makedirs(self.mods)
        shutil.copy(ODIN2_KO, os.path.join(self.mods, "a.ko"))
        self.out = os.path.join(self.tmp, "crcs.json")

    def tearDown(self):
        shutil.rmtree(self.tmp)

    def _versions(self):
        v, _, _ = check_imports.imports(ODIN2_KO)
        return v

    def test_main_stockModule_writesItsImportCrcs(self):
        make_device_crcs.main([self.out, os.path.join(self.tmp, "modules")])
        got = {k: int(v, 16) for k, v in json.load(open(self.out)).items()}
        self.assertEqual(got, self._versions())

    def test_main_kallsymsCrc_overridesModuleTable(self):
        ks = os.path.join(self.tmp, "kallsyms")
        with open(ks, "w") as f:
            f.write("00000000deadbeef A __crc__printk\n0000000000000000 A __crc_msleep\nffffffc0 T _text\n")
        make_device_crcs.main([self.out, os.path.join(self.tmp, "modules"), "--kallsyms", ks])
        got = json.load(open(self.out))
        self.assertEqual(got["_printk"], "0xdeadbeef")
        self.assertEqual(int(got["msleep"], 16), self._versions()["msleep"])  # hidden (zero) address ignored

    def test_main_conflictingModules_keepsMajority(self):
        # Arrange: two more copies, one with _printk's CRC patched
        b = bytearray(open(ODIN2_KO, "rb").read())
        _, sec = check_imports.sections(bytes(b))
        off, size = sec["__versions"][4], sec["__versions"][5]
        idx = b.index(b"\0_printk\0"[1:], off, off + size) - 8  # entry: 8-byte CRC, then the name
        struct.pack_into("<Q", b, idx, 0x11111111)
        shutil.copy(ODIN2_KO, os.path.join(self.mods, "b.ko"))
        open(os.path.join(self.mods, "c.ko"), "wb").write(bytes(b))
        # Act
        make_device_crcs.main([self.out, os.path.join(self.tmp, "modules")])
        # Assert
        self.assertEqual(int(json.load(open(self.out))["_printk"], 16), self._versions()["_printk"])

    def test_main_noModulesNoKallsyms_exits(self):
        with self.assertRaises(SystemExit):
            make_device_crcs.main([self.out, os.path.join(self.tmp, "empty")])


if __name__ == "__main__":
    unittest.main()
