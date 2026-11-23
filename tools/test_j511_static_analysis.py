"""Unit tests for the J511 static-analysis staging and import reporting tools."""
from __future__ import annotations

import importlib.util
import sqlite3
import tempfile
import unittest
from pathlib import Path


def load_tool(filename: str, module_name: str):
    path = Path(__file__).with_name(filename)
    spec = importlib.util.spec_from_file_location(module_name, path)
    module = importlib.util.module_from_spec(spec)
    assert spec and spec.loader
    spec.loader.exec_module(module)
    return module


STAGING = load_tool("run_j511_static_analysis.py", "j511_static_analysis")
IMPORTS = load_tool("report_j511_imports.py", "j511_imports")
PATCH_AUDIT = load_tool("audit_j511_lift_patches.py", "j511_patch_audit")
LIFT_INPUTS = load_tool("create_j511_lift_inputs.py", "j511_lift_inputs")
LIFT_RUNNER = load_tool("run_j511_lift.py", "j511_lift_runner")
HOST_AUDIT = load_tool("audit_j511_host_addresses.py", "j511_host_audit")


class J511StaticAnalysisTests(unittest.TestCase):
    def test_host_address_audit_classifies_j460_literals_against_j511(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source_dir = root / "upstream/scripts/recomp/host/src"
            source_dir.mkdir(parents=True)
            (source_dir / "host_fastpath.c").write_text(
                "void f(void) { (void)0x00401000; (void)0x00401110; (void)0x00f99999; }\\n",
                encoding="utf-8",
            )
            db = sqlite3.connect(":memory:")
            db.execute("CREATE TABLE insn (va INTEGER)")
            db.execute("INSERT INTO insn VALUES (?)", (0x00401000,))
            memimage = {
                "imageBase": 0x00400000,
                "sizeOfImage": 0x00100000,
                "placement": [
                    {"name": ".text", "rva": 0x1000, "bytes": 0x1000, "zeroTail": 0}
                ],
            }
            report = HOST_AUDIT.scan(
                root / "upstream",
                [{"start": 0x00401000, "end": 0x00401200, "name": "J511_Function"}],
                db,
                memimage,
            )
            db.close()

            by_address = {row["address"]: row for row in report["occurrences"]}
            self.assertEqual(by_address[0x00401000]["classification"], "exact-j511-instruction-start")
            self.assertEqual(by_address[0x00401110]["classification"], "inside-j511-function")
            self.assertEqual(by_address[0x00F99999]["classification"], "outside-j511-image-or-unmapped")
            self.assertTrue(all(row["manualReviewRequired"] for row in report["occurrences"]))

    def test_lift_runner_rejects_non_j511_executables(self):
        with tempfile.TemporaryDirectory() as temp:
            exe = Path(temp) / "not-j511.exe"
            exe.write_bytes(b"some unrelated executable bytes")
            with self.assertRaisesRegex(ValueError, "does not match either audited J511"):
                LIFT_RUNNER.identify_j511(exe)

    def test_unknown_executable_fingerprint_is_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            exe = Path(temp) / "unknown.exe"
            exe.write_bytes(b"not a supported executable")
            with self.assertRaisesRegex(ValueError, "does not match either audited J511"):
                STAGING.identify(exe)

    def test_workspace_adapts_only_copied_pe_readers(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            upstream = root / "upstream"
            workspace = root / "workspace"

            decomp = upstream / "scripts/decomp/tools"
            host = upstream / "scripts/recomp/host"
            decomp.mkdir(parents=True)
            host.mkdir(parents=True)

            (decomp / "pe.py").write_text(
                'import struct\n'
                'REPO_ROOT = Path(__file__).resolve().parents[3]\n'
                'PE_PATH = REPO_ROOT / "tools" / "isaac-ng.unpacked.exe"\n'
                'def __init__(self, path: Path = PE_PATH, verify_hash: bool = True):\n',
                encoding="utf-8",
            )
            (decomp / "build-pe-index.py").write_text("# fixture\n", encoding="utf-8")
            (host / "pe.py").write_text(
                'import struct\n'
                'REPO_ROOT = Path(__file__).resolve().parents[3]\n'
                'TARGET = REPO_ROOT / "tools" / "isaac-ng.unpacked.exe"\n'
                'OUT_DIR = REPO_ROOT / "output" / "recomp" / "host"\n'
                'CENSUS_DIR = REPO_ROOT / "output" / "recomp" / "census"\n',
                encoding="utf-8",
            )
            (host / "boot_tables.py").write_text("# fixture\n", encoding="utf-8")
            (host / "memimage.py").write_text("# fixture\n", encoding="utf-8")

            original_decomp = (decomp / "pe.py").read_text(encoding="utf-8")
            original_host = (host / "pe.py").read_text(encoding="utf-8")
            STAGING.prepare_workspace(upstream, workspace)

            staged_decomp = (workspace / "scripts/decomp/tools/pe.py").read_text(encoding="utf-8")
            staged_host = (workspace / "scripts/recomp/host/pe.py").read_text(encoding="utf-8")
            self.assertIn("ISAAC_PE_PATH", staged_decomp)
            self.assertIn("verify_hash: bool = False", staged_decomp)
            self.assertIn("ISAAC_PE_PATH", staged_host)
            self.assertIn("ISAAC_OUT_DIR", staged_host)
            self.assertIn("ISAAC_CENSUS_DIR", staged_host)
            self.assertEqual(original_decomp, (decomp / "pe.py").read_text(encoding="utf-8"))
            self.assertEqual(original_host, (host / "pe.py").read_text(encoding="utf-8"))

    def test_lift_metadata_keeps_every_unmeasured_import_unknown(self):
        report = {
            "imports": [
                {
                    "iatSlotVa": "0x00402000", "dll": "kernel32.dll",
                    "symbol": "CreateFileA", "observedCallSites": 4,
                },
                {
                    "iatSlotVa": "0x00402004", "dll": "user32.dll",
                    "symbol": "MessageBoxA", "observedCallSites": 0,
                },
            ]
        }
        imports, shims = LIFT_INPUTS.generate(report, 0x33000000)

        self.assertEqual(len(imports["symbols"]), 2)
        self.assertEqual(shims["imports"][0]["symbol"], "CreateFileA")
        self.assertEqual(shims["imports"][0]["shimVa"], 0x33000000)
        self.assertEqual(shims["imports"][0]["argBytes"], 0xFFFF)
        self.assertEqual(shims["imports"][0]["verdict"], "UNIMPLEMENTED")
        self.assertEqual(shims["imports"][1]["shimVa"], 0x33000010)
        self.assertTrue(all(row["convention"] == "unknown" for row in shims["imports"]))

        with tempfile.TemporaryDirectory() as temp:
            generated = LIFT_INPUTS.emit_stub_sources(shims, Path(temp))
            self.assertEqual(len(generated), 3)
            table_source = (Path(temp) / "generated" / "shim_table.c").read_text()
            weak_source = (Path(temp) / "generated" / "shim_weak.c").read_text()
            self.assertIn("ISAAC_V_UNIMPLEMENTED", table_source)
            self.assertIn("isaac_trap(self, cpu);", weak_source)

    def test_j460_patch_anchors_are_audited_but_never_approved_automatically(self):
        source = """
PATCHES = {0x00401000: ("function patch", "replacement")}
BLOCK_PATCHES = [("0x00401010", "old", "new")]
WRAP_PATCHES = {0x00401020: "wrapper"}
"""
        db = sqlite3.connect(":memory:")
        db.execute("CREATE TABLE insn (va INTEGER)")
        db.executemany("INSERT INTO insn VALUES (?)", [
            (0x00401000,), (0x00401010,), (0x00401020,),
        ])
        functions = [{"start": 0x00401000, "end": 0x00401100, "name": "sample"}]
        report = PATCH_AUDIT.audit(source, functions, db)
        db.close()

        self.assertEqual(report["totalPatchAnchors"], 3)
        self.assertFalse(report["globalApplyAllowed"])
        self.assertEqual(report["patchesApplied"], 0)
        self.assertTrue(all(not row["applyAllowed"] for row in report["anchors"]))
        self.assertTrue(all(row["instructionExistsInJ511"] for row in report["anchors"]))

    def test_import_report_counts_direct_and_thunk_calls_without_guessing_abi(self):
        db = sqlite3.connect(":memory:")
        db.executescript(
            "CREATE TABLE imp (va INTEGER, name TEXT);"
            "CREATE TABLE xref (src INTEGER, dst INTEGER, kind TEXT);"
            "CREATE TABLE insn (va INTEGER, size INTEGER, mn TEXT, ops TEXT);"
        )
        db.executemany("INSERT INTO imp VALUES (?,?)", [
            (0x1000, "kernel32.dll!CreateFileA"),
            (0x1004, "user32.dll!MessageBoxA"),
        ])
        db.executemany("INSERT INTO xref VALUES (?,?,?)", [
            (0x2000, 0x1000, "call_mem"),
            (0x3000, 0x1000, "jmp_mem"),
            (0x4000, 0x3000, "call"),
            (0x5000, 0x3000, "call_slot"),
        ])
        db.executemany("INSERT INTO insn VALUES (?,?,?,?)", [
            (0x1ffe, 1, "push", "eax"),
            (0x1fff, 1, "push", "ebx"),
            (0x2000, 5, "call", "dword ptr [0x00001000]"),
            (0x2005, 3, "add", "esp, 8"),
            (0x6000, 2, "mov", "eax, dword ptr [0x00001004]"),
        ])
        report = IMPORTS.build_report(db)
        db.close()

        create_file = next(row for row in report["imports"] if row["symbol"] == "CreateFileA")
        message_box = next(row for row in report["imports"] if row["symbol"] == "MessageBoxA")
        self.assertEqual(create_file["directCallSites"], 1)
        self.assertEqual(create_file["thunkEntries"], 1)
        self.assertEqual(create_file["callsViaThunks"], 2)
        self.assertEqual(create_file["observedCallSites"], 3)
        self.assertEqual(create_file["stackEvidence"][0]["pushCount"], 2)
        self.assertEqual(create_file["stackEvidence"][0]["addEspBytes"], 8)
        self.assertEqual(create_file["callingConvention"], "UNCLASSIFIED")
        self.assertIsNone(create_file["purgeBytes"])
        self.assertEqual(message_box["observedCallSites"], 0)
        self.assertEqual(message_box["registerHeldLoads"], 1)
        self.assertEqual(message_box["status"], "REGISTER_HELD_LOAD_EVIDENCE")


if __name__ == "__main__":
    unittest.main()
