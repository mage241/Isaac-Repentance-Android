#!/usr/bin/env python3
"""Tests for J511 boot-layout derivation and overlap rejection."""
from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "generate_j511_boot_config.py"
SPEC = importlib.util.spec_from_file_location("j511_boot_config", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(MODULE)


def fixture(image_size=0x00924000):
    image_base = 0x00400000
    end = image_base + image_size
    return (
        {
            "imageBase": image_base, "sizeOfImage": image_size, "entryVa": 0x00B10000,
            "stackReserve": 0x00100000,
            "startup": {"mainVa": 0x00800000, "initTermTables": [
                {"runOrder": 1, "startVa": 0x00A00000, "endVa": 0x00A00010},
                {"runOrder": 2, "startVa": 0x00A00100, "endVa": 0x00A00200},
            ]},
            "tls": {"present": True, "rawDataStartVa": 0x00A10000,
                    "rawDataBytes": 17, "indexAddrVa": 0x00A10100,
                    "callbacksAddrVa": 0x00A10200, "callbacks": [0x00402000]},
            "iat": {"symbolSlots": 2, "slots": [
                {"slotVa": 0x00A20000, "terminator": False},
                {"slotVa": 0x00A20004, "terminator": False},
                {"slotVa": 0x00A20008, "terminator": True},
            ]},
        },
        {"imageBase": image_base, "sizeOfImage": image_size},
        {"symbols": [{"symbol": "one"}, {"symbol": "two"}]},
    )


class J511BootConfigTests(unittest.TestCase):
    def test_larger_j511_image_moves_heap_past_image(self):
        boot, mem, imports = fixture()
        config = MODULE.derive(boot, mem, imports)
        self.assertEqual(config["heap_va"], 0x00E00000)
        self.assertGreaterEqual(config["heap_va"], config["image_end"])
        self.assertEqual(config["main_va"], 0x00800000)
        self.assertEqual(config["iat_slots"], 2)
        self.assertEqual(config["tls_template_size"], 17)

    def test_rejects_old_j460_heap_overlap_regression(self):
        boot, mem, imports = fixture(image_size=0x008FE000)
        config = MODULE.derive(boot, mem, imports)
        self.assertEqual(config["heap_va"], 0x00D00000)
        self.assertGreaterEqual(config["heap_va"], config["image_end"])

    def test_rejects_tls_template_larger_than_host_tls_block(self):
        boot, mem, imports = fixture()
        boot["tls"]["rawDataBytes"] = 0x401
        with self.assertRaisesRegex(ValueError, "exceeds the host TLS block"):
            MODULE.derive(boot, mem, imports)

    def test_rejects_import_count_mismatch(self):
        boot, mem, imports = fixture()
        imports["symbols"].pop()
        with self.assertRaisesRegex(ValueError, "import metadata"):
            MODULE.derive(boot, mem, imports)

    def test_rejects_crt_table_outside_image(self):
        boot, mem, imports = fixture()
        boot["startup"]["initTermTables"][0]["startVa"] = 0x02000000
        with self.assertRaisesRegex(ValueError, "outside J511 image"):
            MODULE.derive(boot, mem, imports)

    def test_header_contains_derived_layout(self):
        boot, mem, imports = fixture()
        config = MODULE.derive(boot, mem, imports)
        import tempfile
        with tempfile.TemporaryDirectory() as td:
            output = Path(td) / "j511_boot_config.h"
            MODULE.emit_header(config, output)
            content = output.read_text(encoding="utf-8")
            self.assertIn("#define ISAAC_HEAP_VA 0x00e00000u", content)
            self.assertIn("#define ISAAC_ENTRY_VA 0x00b10000u", content)
            self.assertIn("#define ISAAC_IAT_SLOTS 0x00000002u", content)


if __name__ == "__main__":
    unittest.main()
