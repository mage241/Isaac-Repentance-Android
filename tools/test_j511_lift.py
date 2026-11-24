#!/usr/bin/env python3
"""Tests for J511 lift-start generation without requiring the proprietary EXE."""
from __future__ import annotations

import importlib.util
import json
import sys
import tempfile
import unittest
from pathlib import Path


REPO = Path(__file__).resolve().parent.parent
SCRIPT = REPO / "tools" / "run_j511_lift.py"


class J511StartListTests(unittest.TestCase):
    def test_unions_ghidra_entries_and_relocation_code_pointers(self):
        spec = importlib.util.spec_from_file_location("run_j511_lift_under_test", SCRIPT)
        module = importlib.util.module_from_spec(spec)
        assert spec and spec.loader
        spec.loader.exec_module(module)

        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            upstream = root / "upstream"
            lift = upstream / "scripts" / "recomp" / "lift"
            lift.mkdir(parents=True)
            (lift / "pe.py").write_text(
                "class PE32:\n"
                "    def __init__(self, path): self.path = path\n",
                encoding="utf-8",
            )
            (lift / "codeptrs.py").write_text(
                "def code_pointers(pe):\n"
                "    return {'.rdata': [(0x00402000, 0x00401000), "
                "(0x00402004, 0x00403000)]}\n",
                encoding="utf-8",
            )
            exe = root / "isaac-ng.exe"
            exe.write_bytes(b"test executable fingerprint bytes")
            functions = root / "functions.jsonl"
            functions.write_text(
                json.dumps({"va": "0x00401000", "inText": True}) + "\n"
                + json.dumps({"va": "0x00405000", "inText": True}) + "\n"
                + json.dumps({"va": "0x00406000", "inText": True, "external": True}) + "\n"
                + json.dumps({"va": "0x00407000", "inText": False}) + "\n",
                encoding="utf-8",
            )
            output = root / ".j511-function-starts.txt"
            count, pointer_count = module.make_start_file(functions, output, upstream, exe)

            self.assertEqual(count, 3)
            self.assertEqual(pointer_count, 2)
            self.assertEqual(
                output.read_text(encoding="utf-8").splitlines(),
                ["0x00401000", "0x00403000", "0x00405000"],
            )
            provenance = json.loads(output.with_suffix(".json").read_text(encoding="utf-8"))
            self.assertEqual(provenance["ghidraUniqueStarts"], 2)
            self.assertEqual(provenance["dataCodePointerTargets"], 2)
            self.assertEqual(provenance["overlap"], 1)
            self.assertEqual(provenance["unionStarts"], 3)

    def test_validates_import_slots_against_conservative_shim_tokens(self):
        spec = importlib.util.spec_from_file_location("run_j511_lift_under_test", SCRIPT)
        module = importlib.util.module_from_spec(spec)
        assert spec and spec.loader
        spec.loader.exec_module(module)

        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            imports = root / "imports.json"
            shims = root / "shim-table.json"
            imports.write_text(json.dumps({
                "symbols": [
                    {"dll": "kernel32.dll", "symbol": "Sleep", "iatVa": "0x00405000"},
                    {"dll": "user32.dll", "symbol": "MessageBoxA", "iatVa": "0x00405004"},
                ]
            }), encoding="utf-8")
            shims.write_text(json.dumps({
                "shimBase": "0x1b000000",
                "imports": [
                    {"index": 0, "dll": "kernel32.dll", "symbol": "Sleep",
                     "iatSlotVa": 0x00405000, "shimVa": 0x1b000000,
                     "cident": "imp_kernel32__Sleep", "argBytes": 0xffff,
                     "verdict": "UNIMPLEMENTED"},
                    {"index": 1, "dll": "user32.dll", "symbol": "MessageBoxA",
                     "iatSlotVa": 0x00405004, "shimVa": 0x1b000010,
                     "cident": "imp_user32__MessageBoxA", "argBytes": 0xffff,
                     "verdict": "UNIMPLEMENTED"},
                ],
            }), encoding="utf-8")

            self.assertEqual(module.validate_import_metadata(imports, shims), 2)

            bad = json.loads(shims.read_text(encoding="utf-8"))
            bad["imports"][1]["iatSlotVa"] = 0x00406000
            shims.write_text(json.dumps(bad), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "No J511 shim exists"):
                module.validate_import_metadata(imports, shims)

    def test_rejects_guessed_j511_import_purge_values(self):
        spec = importlib.util.spec_from_file_location("run_j511_lift_under_test", SCRIPT)
        module = importlib.util.module_from_spec(spec)
        assert spec and spec.loader
        spec.loader.exec_module(module)

        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            imports = root / "imports.json"
            shims = root / "shim-table.json"
            imports.write_text(json.dumps({
                "symbols": [{"dll": "kernel32.dll", "symbol": "Sleep",
                             "iatVa": "0x00405000"}]
            }), encoding="utf-8")
            shims.write_text(json.dumps({
                "shimBase": "0x1b000000",
                "imports": [{
                    "index": 0, "dll": "kernel32.dll", "symbol": "Sleep",
                    "iatSlotVa": 0x00405000, "shimVa": 0x1b000000,
                    "cident": "imp_kernel32__Sleep", "argBytes": 4,
                    "verdict": "REAL",
                }],
            }), encoding="utf-8")
            with self.assertRaisesRegex(ValueError, "UNKNOWN-PURGE"):
                module.validate_import_metadata(imports, shims)


if __name__ == "__main__":
    unittest.main()
